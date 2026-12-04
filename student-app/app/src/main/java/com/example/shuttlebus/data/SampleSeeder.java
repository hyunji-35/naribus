package com.example.shuttlebus.data;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import com.example.shuttlebus.R;
import com.example.shuttlebus.lostitem.LostItem;
import com.example.shuttlebus.lostitem.PhotoCodec;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.WriteBatch;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * ▶ 원래 앱에 들어 있던 예시 글(커뮤니티 3개 + 분실물 6개)을 Firestore에 한 번만 넣어 주는 기능.
 *
 *   예전에는 예시 글이 휴대폰 메모리에서 매번 새로 만들어졌지만, 지금은 Firestore에 저장되는 구조라
 *   처음 한 번은 직접 넣어 줘야 한다. 관리자 계정으로 앱을 켜면 자동으로 실행되고,
 *   다 넣으면 config/seed 에 "완료" 표시를 남겨서 다시는 넣지 않는다.
 *   (관리자가 나중에 예시 글을 지워도 다시 생기지 않음)
 *
 *   ※ 보안 규칙상 글은 "쓴 사람 = 로그인한 사람"이어야 해서, 예시 글의 작성자 uid는 관리자 계정으로 저장되고
 *     화면에 보이는 작성자 이름은 "익명"으로 둔다.
 */
public final class SampleSeeder {

    private static final String TAG = "SampleSeeder";
    private static boolean running = false;

    private SampleSeeder() {}

    /** 관리자일 때만 호출 (HomeActivity) */
    public static void seedIfNeeded(Context context) {
        if (running || Session.uid() == null) return;
        running = true;
        Context app = context.getApplicationContext();
        Session.db().collection("config").document("seed").get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists() && Session.bool(doc, "done")) {
                        running = false;
                        return;
                    }
                    // 사진 줄이기는 시간이 조금 걸려서 화면이 멈추지 않게 따로 처리
                    new Thread(() -> writeSamples(app), "sample-seeder").start();
                })
                .addOnFailureListener(e -> running = false);
    }

    private static void writeSamples(Context context) {
        String uid = Session.uid();
        long now = System.currentTimeMillis();
        WriteBatch batch = Session.db().batch();

        // ───────── 커뮤니티 예시 글 3개 (원래 PostRepository 샘플과 같은 내용) ─────────
        addPost(batch, "sample_post_1", uid, "운영", "오늘 6시 이후에 셔틀 운행 하나요?",
                "오늘 저녁 6시 이후로 왕십리역 가는 셔틀버스 정상 운행하는지 궁금합니다.",
                new Date(now - 60 * 1000L), 129, 1);
        addPost(batch, "sample_post_2", uid, "자유", "왕십리역에서 저랑 택시 같이 타실 분 구해요",
                "지금 왕십리역 5번 출구 앞인데 학교까지 택시 같이 타실 분 계신가요?",
                new Date(now - 10 * 60 * 1000L), 10, 2);
        addPost(batch, "sample_post_3", uid, "정보", "왕십리 셔틀에 지갑두고 내리신 분 제가 분실물에 사진 올려놨어요",
                "아까 1시 셔틀버스 맨 뒷좌석에서 검은색 지갑 발견해서 본관 분실물 센터에 맡겼습니다. 주인분 찾아가세요!",
                new Date(now - 60 * 60 * 1000L), 90, 5);

        // ───────── 분실물 예시 6개 (원래 LostItemRepository 샘플과 같은 내용 + 사진) ─────────
        addLost(context, batch, "sample_lost_1", uid, "에어팟 프로", "왕십리 셔틀버스 5호차", "2026.07.21 15:00",
                "도서관 분실물 센터", "3시쯤 왕십리 셔틀버스 맨 뒷자석에 에어팟이 있었는데 도서관 분실물 센터에 맡겼습니다.",
                R.drawable.photo1, "2026.07.21");
        addLost(context, batch, "sample_lost_2", uid, "학생증", "한양대 셔틀버스 3호차", "2026.07.19 10:30",
                "소유 중", "정문 셔틀버스 정류장에서 학생증을 주웠습니다.",
                R.drawable.photo2, "2026.07.19");
        addLost(context, batch, "sample_lost_3", uid, "지갑", "한양대 셔틀버스 1호차", "2026.07.18 12:30",
                "도서관 분실물 센터", "검정색 반지갑이며 신용카드와 학생증이 들어있습니다. 셔틀버스 좌석 밑에 떨어져 있었습니다.",
                R.drawable.photo3, "2026.07.18");
        addLost(context, batch, "sample_lost_4", uid, "인형", "왕십리 셔틀버스 2호차", "2026.07.16 17:00",
                "소유 중", "셔틀버스 통로 쪽에서 발견했습니다.",
                R.drawable.photo4, "2026.07.16");
        addLost(context, batch, "sample_lost_5", uid, "카드", "왕십리 셔틀버스 1호차", "2026.07.15 14:30",
                "도서관 분실물 센터", "체크카드로 보이며 셔틀버스 뒷좌석 틈에서 발견했습니다.",
                R.drawable.photo5, "2026.07.15");
        addLost(context, batch, "sample_lost_6", uid, "필통", "한양대 셔틀버스 5호차", "2026.07.13 18:30",
                "소유 중", "갈색 필통이며 안에 펜 여러 자루가 들어있습니다. 셔틀버스 좌석 위에 놓여 있었습니다.",
                R.drawable.photo6, "2026.07.13");

        // ───────── 완료 표시 ─────────
        Map<String, Object> done = new HashMap<>();
        done.put("done", true);
        done.put("seededAt", FieldValue.serverTimestamp());
        done.put("seededBy", uid);
        batch.set(Session.db().collection("config").document("seed"), done);

        batch.commit()
                .addOnSuccessListener(x -> {
                    Log.i(TAG, "예시 글을 넣었어요");
                    AdminLog.write("예시 글 등록", "커뮤니티 3개 · 분실물 6개");
                    running = false;
                })
                .addOnFailureListener(e -> {
                    Log.w(TAG, "예시 글 넣기 실패 (다음에 다시 시도)", e);
                    running = false;
                });
    }

    private static void addPost(WriteBatch batch, String id, String uid, String category, String title,
                                String content, Date createdAt, long views, long likes) {
        Map<String, Object> data = new HashMap<>();
        data.put("category", category);
        data.put("title", title);
        data.put("content", content);
        data.put("authorUid", uid);
        data.put("authorName", "익명");
        data.put("createdAt", new Timestamp(createdAt));
        data.put("viewCount", views);
        data.put("likeCount", likes);
        data.put("likedBy", new ArrayList<String>());
        data.put("commentCount", 0);
        data.put("reportCount", 0);
        data.put("pinned", false);
        data.put("hidden", false);
        batch.set(Session.db().collection("posts").document(id), data);
    }

    private static void addLost(Context context, WriteBatch batch, String id, String uid, String title, String bus,
                                String dateTime, String location, String description, int photoRes, String postedDate) {
        Uri photoUri = Uri.parse("android.resource://" + context.getPackageName() + "/" + photoRes);
        String photo = PhotoCodec.encode(context, photoUri);

        Map<String, Object> data = new HashMap<>();
        data.put("title", title);
        data.put("shuttleBus", bus);
        data.put("dateTime", dateTime);
        data.put("location", location);
        data.put("description", description);
        data.put("photo", photo != null ? photo : "");
        data.put("postedDate", postedDate);
        data.put("status", LostItem.STATUS_KEEPING);
        data.put("hidden", false);
        data.put("authorUid", uid);
        data.put("authorName", "익명");
        data.put("createdAt", new Timestamp(parse(dateTime)));
        batch.set(Session.db().collection("lostItems").document(id), data);
    }

    private static Date parse(String dateTime) {
        try {
            Date d = new SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).parse(dateTime);
            return d != null ? d : new Date();
        } catch (ParseException e) {
            return new Date();
        }
    }
}
