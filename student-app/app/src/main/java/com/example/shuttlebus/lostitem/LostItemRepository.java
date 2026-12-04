package com.example.shuttlebus.lostitem;

import android.util.Log;

import com.example.shuttlebus.data.AdminLog;
import com.example.shuttlebus.data.Session;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * ▶ 분실물을 Firestore에서 읽고 쓰는 곳.
 *   (변경) 예전 메모리 리스트 + 샘플 데이터 대신, 모든 학생이 같은 분실물 목록을 본다.
 *   상세 팝업은 사진이 커서 화면 간에 직접 넘기지 않고, 여기 캐시(byId)에서 id로 찾아 쓴다.
 */
public final class LostItemRepository {

    public interface ItemsListener {
        void onItems(List<LostItem> items);
    }

    private static final String TAG = "LostItemRepository";
    private static final Map<String, LostItem> byId = new HashMap<>();

    private LostItemRepository() {}

    private static com.google.firebase.firestore.CollectionReference items() {
        return Session.db().collection("lostItems");
    }

    /** 상세 팝업용: 최근에 불러온 분실물을 id로 찾기 */
    public static LostItem get(String id) {
        return byId.get(id);
    }

    private static List<LostItem> remember(List<DocumentSnapshot> docs) {
        List<LostItem> list = new ArrayList<>();
        for (DocumentSnapshot doc : docs) {
            LostItem item = LostItem.from(doc);
            byId.put(item.getId(), item);
            list.add(item);
        }
        return list;
    }

    /** 전체 분실물을 최신순으로 실시간 구독 (숨긴 글 포함 — 학생 화면은 visibleOnly()로 거름) */
    public static ListenerRegistration listenAll(ItemsListener listener) {
        return items().orderBy("createdAt", Query.Direction.DESCENDING)
                .addSnapshotListener((snap, e) -> {
                    if (e != null || snap == null) {
                        Log.w(TAG, "분실물 불러오기 실패", e);
                        listener.onItems(new ArrayList<>());
                        return;
                    }
                    listener.onItems(remember(snap.getDocuments()));
                });
    }

    public static List<LostItem> visibleOnly(List<LostItem> all) {
        List<LostItem> out = new ArrayList<>();
        for (LostItem item : all) if (!item.isHidden()) out.add(item);
        return out;
    }

    /** 내가 등록한 분실물 (최신순) */
    public static void loadMine(ItemsListener listener) {
        String uid = Session.uid();
        if (uid == null) {
            listener.onItems(new ArrayList<>());
            return;
        }
        items().whereEqualTo("authorUid", uid).get()
                .addOnSuccessListener(snap -> {
                    List<LostItem> list = remember(snap.getDocuments());
                    Collections.sort(list, (a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt()));
                    listener.onItems(list);
                })
                .addOnFailureListener(e -> listener.onItems(new ArrayList<>()));
    }

    public static Task<DocumentReference> add(String title, String shuttleBus, String dateTime, String location,
                                              String description, String photoBase64) {
        Map<String, Object> data = new HashMap<>();
        data.put("title", title);
        data.put("shuttleBus", shuttleBus);
        data.put("dateTime", dateTime);
        data.put("location", location);
        data.put("description", description);
        data.put("photo", photoBase64 != null ? photoBase64 : "");
        data.put("postedDate", new SimpleDateFormat("yyyy.MM.dd", Locale.KOREA).format(new Date()));
        data.put("status", LostItem.STATUS_KEEPING);
        data.put("hidden", false);
        data.put("authorUid", Session.uid());
        data.put("authorName", Session.displayName());
        data.put("createdAt", FieldValue.serverTimestamp());
        return items().add(data);
    }

    // ───────────────────────── 관리자 전용 ─────────────────────────

    public static Task<Void> setStatus(LostItem item, String status) {
        AdminLog.write("분실물 상태 → " + status, item.getTitle());
        return items().document(item.getId()).update("status", status);
    }

    public static Task<Void> setLocation(LostItem item, String location) {
        AdminLog.write("분실물 보관 위치 → " + location, item.getTitle());
        return items().document(item.getId()).update("location", location);
    }

    public static Task<Void> setHidden(LostItem item, boolean hidden) {
        AdminLog.write(hidden ? "분실물 숨김" : "분실물 숨김 해제", item.getTitle());
        return items().document(item.getId()).update("hidden", hidden);
    }

    public static Task<Void> delete(LostItem item) {
        AdminLog.write("분실물 삭제", item.getTitle());
        byId.remove(item.getId());
        return items().document(item.getId()).delete();
    }

    /** 등록한 지 days일 지난 분실물을 한 번에 숨기기 (정리). 숨긴 개수를 돌려준다 */
    public static int hideOlderThan(List<LostItem> all, int days) {
        long cutoff = System.currentTimeMillis() - days * 24L * 60 * 60 * 1000;
        WriteBatch batch = Session.db().batch();
        int count = 0;
        for (LostItem item : all) {
            if (!item.isHidden() && item.getCreatedAt().getTime() < cutoff) {
                batch.update(items().document(item.getId()), "hidden", true);
                count++;
                if (count >= 450) break; // 한 번에 500개까지만 가능
            }
        }
        if (count > 0) {
            batch.commit();
            AdminLog.write("오래된 분실물 정리", days + "일 지난 글 " + count + "건 숨김");
        }
        return count;
    }
}
