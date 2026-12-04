package com.example.shuttlebus.data;

import android.util.Log;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.List;

/**
 * ▶ 운행 공지를 앱 전체에서 실시간으로 공유하는 저장소.
 *   start()를 한 번 부르면 notices 컬렉션을 계속 듣고 있다가, 바뀔 때마다 등록된 화면들에 알려준다.
 */
public final class NoticeRepository {

    public interface Listener {
        void onNoticesChanged(List<Notice> all);
    }

    private static ListenerRegistration registration;
    private static List<Notice> notices = new ArrayList<>();
    private static final List<Listener> listeners = new ArrayList<>();

    private NoticeRepository() {}

    /** 로그인 후 호출 (여러 번 불러도 한 번만 연결) */
    public static void start() {
        if (registration != null || Session.uid() == null) return;
        registration = Session.db().collection("notices")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .addSnapshotListener((snap, e) -> {
                    if (e != null || snap == null) {
                        Log.w("NoticeRepository", "공지 불러오기 실패", e);
                        if (registration != null) registration.remove();
                        registration = null; // 다음 start()에서 다시 시도
                        return;
                    }
                    List<Notice> list = new ArrayList<>();
                    for (DocumentSnapshot doc : snap.getDocuments()) list.add(Notice.from(doc));
                    notices = list;
                    for (Listener l : new ArrayList<>(listeners)) l.onNoticesChanged(notices);
                });
    }

    public static void addListener(Listener listener) {
        listeners.add(listener);
        listener.onNoticesChanged(notices);
    }

    public static void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    /** 지금 보여야 하는 공지 중 가장 최근 것 (없으면 null) */
    public static Notice latestShowing(List<Notice> all) {
        for (Notice n : all) {
            if (n.isShowingNow()) return n;
        }
        return null;
    }
}
