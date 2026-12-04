package com.example.shuttlebus.data;

import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * ▶ 로그인한 사용자 정보 + Firestore + 날짜 표시를 여러 화면에서 같이 쓰기 위한 작은 유틸 모음.
 */
public final class Session {

    private Session() {}

    public static FirebaseFirestore db() {
        return FirebaseFirestore.getInstance();
    }

    /** 로그인한 사용자 uid (로그인 안 됐으면 null) */
    public static String uid() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user != null ? user.getUid() : null;
    }

    /** 화면에 보여줄 내 이름 (없으면 "익명") */
    public static String displayName() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return "익명";
        String name = user.getDisplayName();
        return name != null && !name.isEmpty() ? name : "익명";
    }

    /** 내 학번 (로그인 이메일에서 @shuttlebus.app 을 뗀 부분) */
    public static String studentId() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || user.getEmail() == null) return "";
        return user.getEmail().replace("@shuttlebus.app", "");
    }

    // ───────────────────────── Firestore 값 안전하게 읽기 ─────────────────────────

    public static String str(DocumentSnapshot doc, String field) {
        String v = doc.getString(field);
        return v != null ? v : "";
    }

    public static long num(DocumentSnapshot doc, String field) {
        Object v = doc.get(field);
        return v instanceof Number ? ((Number) v).longValue() : 0L;
    }

    public static boolean bool(DocumentSnapshot doc, String field) {
        Boolean v = doc.getBoolean(field);
        return v != null && v;
    }

    /** 서버 시각 필드 → Date (아직 서버에 기록 전이면 지금 시각) */
    public static Date date(DocumentSnapshot doc, String field) {
        Object v = doc.get(field);
        if (v instanceof Timestamp) return ((Timestamp) v).toDate();
        if (v instanceof Date) return (Date) v;
        return new Date();
    }

    // ───────────────────────── 날짜 표시 ─────────────────────────

    /** "방금 전" / "5분 전" / "3시간 전" / "2일 전" / "2026.07.21" */
    public static String timeAgo(Date date) {
        long diff = System.currentTimeMillis() - date.getTime();
        long min = diff / 60000L;
        if (min < 1) return "방금 전";
        if (min < 60) return min + "분 전";
        long hour = min / 60;
        if (hour < 24) return hour + "시간 전";
        long day = hour / 24;
        if (day < 7) return day + "일 전";
        return new SimpleDateFormat("yyyy.MM.dd", Locale.KOREA).format(date);
    }

    /** "2026.11.10 14:20" */
    public static String dateTime(Date date) {
        return new SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(date);
    }
}
