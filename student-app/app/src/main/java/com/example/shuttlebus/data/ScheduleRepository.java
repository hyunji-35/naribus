package com.example.shuttlebus.data;

import android.util.Log;

import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;

/**
 * ▶ 시간표 · 운휴일 설정(config/schedule)을 앱 전체에서 실시간으로 공유하는 저장소.
 *   관리자가 설정을 바꾸면 학생 앱의 "운행 중/운행 종료", 시간표 화면, 도착 시간 계산에 바로 반영된다.
 */
public final class ScheduleRepository {

    public interface Listener {
        void onScheduleChanged(ScheduleConfig config);
    }

    private static ListenerRegistration registration;
    private static ScheduleConfig current = new ScheduleConfig(); // 불러오기 전에는 기본값
    private static final List<Listener> listeners = new ArrayList<>();

    private ScheduleRepository() {}

    /** 로그인 후 호출 (여러 번 불러도 한 번만 연결) */
    public static void start() {
        if (registration != null || Session.uid() == null) return;
        registration = Session.db().collection("config").document("schedule")
                .addSnapshotListener((doc, e) -> {
                    if (e != null) {
                        Log.w("ScheduleRepository", "시간표 설정 불러오기 실패", e);
                        if (registration != null) registration.remove();
                        registration = null;
                        return;
                    }
                    current = ScheduleConfig.from(doc);
                    for (Listener l : new ArrayList<>(listeners)) l.onScheduleChanged(current);
                });
    }

    public static ScheduleConfig current() {
        return current;
    }

    public static void addListener(Listener listener) {
        listeners.add(listener);
        listener.onScheduleChanged(current);
    }

    public static void removeListener(Listener listener) {
        listeners.remove(listener);
    }
}
