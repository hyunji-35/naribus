package com.example.shuttlebus.data;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.TextView;

import com.example.shuttlebus.R;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ▶ 정류장 "줄" 혼잡도 투표 (버스 안이 아니라 정류장에 선 줄 기준).
 *
 *   Firestore 구조
 *     queue_votes / station / votes / {내 uid}   → 왕십리역 정류장 줄
 *     queue_votes / school  / votes / {내 uid}   → 한양여대 정문 정류장 줄
 *       level : 0 = 여유, 1 = 보통, 2 = 혼잡
 *       at    : 투표한 서버 시각
 *
 *   규칙
 *     - 문서 이름이 내 uid 라서 한 사람은 정류장마다 1표만 (다시 누르면 바뀜)
 *     - 최근 10분 안의 투표만 계산 (버스가 오면 줄이 비워지니까)
 *     - 투표한 사람이 2명 미만이면 결과를 정하지 않음 ("투표가 적어요")
 *     - 결과 = 투표 값의 평균 → FREE_BELOW(0.67) 미만 여유 / NORMAL_BELOW(1.34) 미만 보통 / 그 이상 혼잡
 *     - ★ 기준을 바꾸려면 아래 WINDOW_MS / MIN_VOTES / FREE_BELOW / NORMAL_BELOW 네 값만 바꾸면 된다
 */
public final class QueueRepository {

    private static final String TAG = "QueueRepository";

    public static final String STATION = "station";
    public static final String SCHOOL = "school";

    public static final int LEVEL_FREE = 0, LEVEL_NORMAL = 1, LEVEL_BUSY = 2;

    /** 이 시간 안의 투표만 계산 */
    public static final long WINDOW_MS = 10 * 60 * 1000L;
    /** 결과를 보여주는 최소 인원 */
    public static final int MIN_VOTES = 2;
    /** 평균 점수(여유 0 · 보통 1 · 혼잡 2)가 이 값 미만이면 "여유" */
    public static final double FREE_BELOW = 0.67;
    /** 평균 점수가 이 값 미만이면 "보통", 이상이면 "혼잡" */
    public static final double NORMAL_BELOW = 1.34;
    /** 오래된 투표가 빠지도록 다시 계산하는 주기 */
    private static final long RECOUNT_MS = 30 * 1000L;

    // 단계별 문구 / 색 (앱 테마: 연파랑 → 연보라 → 로즈핑크)
    private static final String[] LABELS = {"여유", "보통", "혼잡"};
    private static final String[] DESCRIPTIONS = {"줄이 거의 없어요", "줄이 조금 있어요", "줄이 길어요"};
    private static final String[] HINTS = {"이번 버스 바로 탈 수 있어요", "조금 기다릴 수 있어요", "이번 버스는 못 탈 수도 있어요"};
    private static final int[] SOFT = {Color.parseColor("#E6F1FB"), Color.parseColor("#EEEDFE"), Color.parseColor("#FBEAF0")};
    private static final int[] STRONG = {Color.parseColor("#4A90E2"), Color.parseColor("#7D4FE3"), Color.parseColor("#D4537E")};
    private static final int[] TEXT = {Color.parseColor("#185FA5"), Color.parseColor("#534AB7"), Color.parseColor("#B23A66")};
    private static final int GRAY_SOFT = Color.parseColor("#F1EFF6");
    private static final int GRAY_TEXT = Color.parseColor("#8A86A8");

    private QueueRepository() {}

    // ───────────────────────── 결과 ─────────────────────────

    /** 한 정류장의 최근 10분 집계 */
    public static final class Summary {
        public final int[] counts = new int[3]; // 여유 / 보통 / 혼잡 인원
        public int total;
        /** 결과 단계 (투표가 MIN_VOTES 명보다 적으면 null) */
        public Integer level;
        /** 내가 고른 단계 (최근 10분 안에 투표 안 했으면 null) */
        public Integer myLevel;
    }

    public interface Listener {
        void onChanged(Summary summary);
    }

    /** 구독 해제용 손잡이 (화면이 꺼질 때 stop() 호출) */
    public static final class Handle {
        private ListenerRegistration registration;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private Runnable recount;

        public void stop() {
            if (registration != null) registration.remove();
            registration = null;
            if (recount != null) handler.removeCallbacks(recount);
        }
    }

    /** 정류장 줄 투표를 실시간으로 지켜보기 (바뀔 때마다, 그리고 30초마다 다시 계산해서 알려줌) */
    public static Handle listen(String stopId, Listener listener) {
        Handle handle = new Handle();
        final List<DocumentSnapshot> latest = new ArrayList<>();

        handle.recount = new Runnable() {
            @Override
            public void run() {
                listener.onChanged(summarize(latest));
                handle.handler.postDelayed(this, RECOUNT_MS);
            }
        };

        // 정류장마다 "사람 1명 = 문서 1개"라서 문서 수가 사용자 수를 넘지 않음 → 전부 받아서 10분 필터는 앱에서 계산
        //  (방금 누른 내 표도 서버 시각이 정해지기 전부터 바로 화면에 반영됨)
        handle.registration = Session.db()
                .collection("queue_votes").document(stopId).collection("votes")
                .addSnapshotListener((QuerySnapshot snap, com.google.firebase.firestore.FirebaseFirestoreException e) -> {
                    if (e != null) {
                        Log.e(TAG, stopId + " 줄 투표 구독 실패", e);
                        return;
                    }
                    latest.clear();
                    if (snap != null) latest.addAll(snap.getDocuments());
                    listener.onChanged(summarize(latest));
                });

        handle.handler.postDelayed(handle.recount, RECOUNT_MS);
        return handle;
    }

    private static Summary summarize(List<DocumentSnapshot> docs) {
        Summary s = new Summary();
        long now = System.currentTimeMillis();
        String me = Session.uid();
        int sum = 0;
        for (DocumentSnapshot doc : docs) {
            long level = Session.num(doc, "level");
            if (level < 0 || level > 2) continue;
            if (now - Session.date(doc, "at").getTime() > WINDOW_MS) continue;
            s.counts[(int) level]++;
            s.total++;
            sum += level;
            if (doc.getId().equals(me)) s.myLevel = (int) level;
        }
        if (s.total >= MIN_VOTES) {
            double avg = (double) sum / s.total;
            s.level = avg < FREE_BELOW ? LEVEL_FREE : avg < NORMAL_BELOW ? LEVEL_NORMAL : LEVEL_BUSY;
        }
        return s;
    }

    // ───────────────────────── 투표 ─────────────────────────

    public interface DoneCallback {
        void onDone(boolean success);
    }

    /** 내 표 저장 (이미 투표했으면 덮어씀) */
    public static void vote(String stopId, int level, DoneCallback callback) {
        String uid = Session.uid();
        if (uid == null) {
            callback.onDone(false);
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("level", level);
        data.put("at", FieldValue.serverTimestamp());
        Session.db().collection("queue_votes").document(stopId).collection("votes").document(uid)
                .set(data)
                .addOnSuccessListener(v -> callback.onDone(true))
                .addOnFailureListener(e -> {
                    Log.e(TAG, "투표 저장 실패", e);
                    callback.onDone(false);
                });
    }

    // ───────────────────────── 화면 표시 도우미 ─────────────────────────

    public static String label(int level) { return LABELS[level]; }
    public static String description(int level) { return DESCRIPTIONS[level]; }
    public static String hint(int level) { return HINTS[level]; }
    public static int softColor(int level) { return SOFT[level]; }
    public static int strongColor(int level) { return STRONG[level]; }
    public static int textColor(int level) { return TEXT[level]; }
    public static int graySoft() { return GRAY_SOFT; }
    public static int grayText() { return GRAY_TEXT; }

    public static int icon(int level) {
        return level == LEVEL_FREE ? R.drawable.ic_queue_person
                : level == LEVEL_NORMAL ? R.drawable.ic_queue_people : R.drawable.ic_queue_crowd;
    }

    /**
     * 작은 칩 하나 채우기 (지도 시트 ETA 옆 등)
     *   결과 있음  → "혼잡 · 6명" (단계 색)
     *   1명 투표   → "투표 1명" (회색)
     *   0명       → 숨김
     */
    public static void bindChip(TextView chip, Summary s) {
        if (chip == null) return;
        if (s == null || s.total == 0) {
            chip.setVisibility(android.view.View.GONE);
            return;
        }
        chip.setVisibility(android.view.View.VISIBLE);
        if (s.level == null) {
            chip.setText("줄 정보 부족 · " + s.total + "명");
            chip.setTextColor(GRAY_TEXT);
            chip.setBackgroundTintList(ColorStateList.valueOf(GRAY_SOFT));
            chip.setCompoundDrawablesRelative(null, null, null, null);
            return;
        }
        int lv = s.level;
        chip.setText("줄 " + LABELS[lv] + " · " + s.total + "명");
        chip.setTextColor(TEXT[lv]);
        chip.setBackgroundTintList(ColorStateList.valueOf(SOFT[lv]));
        android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(chip.getContext(), icon(lv));
        if (d != null) {
            d = d.mutate();
            int size = Math.round(14 * chip.getResources().getDisplayMetrics().density);
            d.setBounds(0, 0, size, size);
            d.setTint(TEXT[lv]);
        }
        chip.setCompoundDrawablesRelative(d, null, null, null);
    }
}
