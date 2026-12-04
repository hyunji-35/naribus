package com.example.shuttlebus.data;

import com.google.firebase.firestore.FieldValue;

import java.util.HashMap;
import java.util.Map;

/**
 * ▶ 관리 기록: 관리자가 무엇을 바꿨는지 adminLogs 컬렉션에 남긴다.
 *   adminLogs/{auto} : { adminUid, adminName, action, target, createdAt }
 */
public final class AdminLog {

    private AdminLog() {}

    /**
     * @param action 무엇을 했는지 (예: "공지 등록", "글 숨김")
     * @param target 대상 (예: 공지 제목, 글 제목)
     */
    public static void write(String action, String target) {
        Map<String, Object> log = new HashMap<>();
        log.put("adminUid", Session.uid());
        log.put("adminName", Session.displayName());
        log.put("action", action);
        log.put("target", target != null ? target : "");
        log.put("createdAt", FieldValue.serverTimestamp());
        Session.db().collection("adminLogs").add(log);
    }
}
