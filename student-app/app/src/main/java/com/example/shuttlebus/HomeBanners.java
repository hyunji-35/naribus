package com.example.shuttlebus;

import java.util.Arrays;
import java.util.List;

/**
 * ▶ 홈 화면 맨 아래 배너 목록.
 *
 *   배너를 바꾸거나 추가하려면 여기 BANNERS 목록만 고치면 된다.
 *   - imageRes : 배너 이미지 (res/drawable-nodpi 에 넣은 그림, 예: R.drawable.banner_festival)
 *                0 이면 기본 연보라 배경 + title / subtitle 글자로 보여줌
 *   - title, subtitle : 기본 배경일 때 보이는 글자 (이미지가 있으면 화면 낭독용 설명으로 씀)
 *   - link : 누르면 열 주소 (학교 홈페이지 공지 주소 등). "timetable" 이면 앱의 시간표 화면을 연다. null 이면 아무 동작 없음
 *
 *   배너 이미지 권장 크기: 가로 1080 × 세로 336 px (약 3.2 : 1), PNG 또는 WebP
 *   여러 장이면 4초마다 자동으로 넘어간다.
 */
public final class HomeBanners {

    public static final class Banner {
        public final int imageRes;
        public final String title;
        public final String subtitle;
        public final String link;

        public Banner(int imageRes, String title, String subtitle, String link) {
            this.imageRes = imageRes;
            this.title = title;
            this.subtitle = subtitle;
            this.link = link;
        }
    }

    /** "timetable" 링크 = 앱 안의 시간표 화면 */
    public static final String LINK_TIMETABLE = "timetable";

    private HomeBanners() {}

    // ▼ 학교 홈페이지 배너 이미지를 받으면 0 대신 R.drawable.배너이름 을 넣고, link 에 해당 공지 주소를 넣으세요.
    public static final List<Banner> BANNERS = Arrays.asList(
            new Banner(0,
                    "2학기 셔틀버스 시간표",
                    "운행 기간 · 첫차 · 막차를 한눈에 확인하세요",
                    LINK_TIMETABLE),
            new Banner(0,
                    "한양여자대학교 소식",
                    "학사 일정과 학교 공지는 홈페이지에서",
                    "https://www.hywoman.ac.kr")
    );
}
