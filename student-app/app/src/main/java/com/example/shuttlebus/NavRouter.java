package com.example.shuttlebus;

import android.app.Activity;
import android.content.Intent;

/**
 * ▶ 하단바(셔틀 · 커뮤니티 · 홈 · 분실물 · 마이) 화면 이동을 한 곳에서 처리하는 헬퍼.
 *
 *   (변경) 예전에는 탭을 누를 때마다 새 화면이 계속 위로 쌓였다.
 *   이제는 항상 "홈 화면 위에 지금 탭 화면 하나만" 있도록 정리한다.
 *     - 홈 탭: 위에 쌓인 화면을 모두 닫고 기존 홈 화면으로 돌아감
 *     - 다른 탭: 위에 쌓인 화면을 닫고, 홈 화면 바로 위에 그 탭 화면을 연다
 *   그래서 어느 탭에서든 뒤로가기를 누르면 홈 화면으로 돌아오고, 홈에서 뒤로가기를 누르면 앱이 종료된다.
 *   화면이 바뀔 때는 옆으로 밀려 들어오는 기본 효과 대신 짧게 페이드인(0.18초)되도록 했다.
 */
public final class NavRouter {

    private NavRouter() {}

    /** 하단바 "홈" 탭 */
    public static void goHome(Activity current) {
        goTab(current, HomeActivity.class);
    }

    /** 하단바 "셔틀버스" 탭 (지도 화면) */
    public static void goShuttle(Activity current) {
        goTab(current, WangsimniActivity.class);
    }

    /** 하단바의 아무 탭으로 이동 (커뮤니티 / 분실물 / 마이페이지 등) */
    public static void goTab(Activity current, Class<?> target) {
        if (current.getClass() == target) return; // 이미 그 화면

        Intent targetIntent = new Intent(current, target);
        if (target == HomeActivity.class) {
            // 홈 위에 쌓인 화면을 모두 닫고 기존 홈 화면 재사용
            targetIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            current.startActivity(targetIntent);
        } else if (current instanceof HomeActivity) {
            // 홈 → 다른 탭: 홈 위에 바로 열기
            current.startActivity(targetIntent);
        } else {
            // 다른 탭 → 다른 탭: 홈 위에 쌓인 화면을 정리한 뒤 홈 위에 새 탭 화면 열기
            Intent home = new Intent(current, HomeActivity.class);
            home.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            current.startActivities(new Intent[]{home, targetIntent});
        }
        current.overridePendingTransition(R.anim.tab_fade_in, R.anim.tab_hold);
    }
}
