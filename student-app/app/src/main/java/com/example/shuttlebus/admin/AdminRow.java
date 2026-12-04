package com.example.shuttlebus.admin;

/**
 * ▶ 관리자 목록 화면의 한 줄 (제목 / 설명 / 작은 정보 / 상태 배지 / 눌렀을 때 할 일).
 */
public class AdminRow {

    /** 배지 색 */
    public static final int BADGE_NONE = 0;
    public static final int BADGE_ACCENT = 1;  // 보라: 표시 중, 고정, 관리자
    public static final int BADGE_DANGER = 2;  // 빨강: 신고, 제한, 중단
    public static final int BADGE_WARN = 3;    // 주황: 숨김, 보관 중
    public static final int BADGE_OK = 4;      // 초록: 주인 찾음, 처리 완료
    public static final int BADGE_NEUTRAL = 5; // 회색: 종료, 폐기

    public final String title;
    public final String subtitle;
    public final String meta;
    public final String badge;
    public final int badgeStyle;
    public final Runnable onClick;

    public AdminRow(String title, String subtitle, String meta, String badge, int badgeStyle, Runnable onClick) {
        this.title = title;
        this.subtitle = subtitle;
        this.meta = meta;
        this.badge = badge;
        this.badgeStyle = badgeStyle;
        this.onClick = onClick;
    }
}
