package com.example.shuttlebus;

import android.content.Intent;
import android.os.Bundle;


/**
 * ▶ 화면 없이 "어느 화면을 열지"만 정해주는 안내자 Activity.
 *
 *   - 로그인 직후(아무 값 없이 열림)        → 홈 화면(HomeActivity)
 *   - 하단바 "홈" 탭 (EXTRA_OPEN = home)   → 홈 화면
 *   - 하단바 "셔틀버스" 탭 (EXTRA_OPEN = map) → 홈 화면을 밑에 깔고, 그 위에 셔틀버스 지도 화면
 *     (그래서 지도 화면에서 뒤로가기를 누르면 홈 화면으로 돌아간다)
 *
 *   다른 탭 화면은 NavRouter.goHome / goShuttle 로 이 Activity를 CLEAR_TOP|SINGLE_TOP 으로 다시 부른다.
 *   홈 화면에서 뒤로가기를 누르면 이 화면이 보이지 않고 바로 앱이 종료된다.
 */
public class MainActivity extends PhoneSizedActivity {

    /** 어느 화면을 열지 알려주는 Intent extra 키와 값 */
    public static final String EXTRA_OPEN = "open";
    public static final String OPEN_HOME = "home";
    public static final String OPEN_MAP = "map";

    /** 지도 화면에서 마지막으로 고른 정류장 탭 (true = 한양여대, false = 왕십리역). WangsimniActivity가 갱신한다. */
    public static boolean lastStopIsSchool = false;

    private boolean showRequested = true; // 다음 화면을 열어야 하는지
    private boolean routed = false;       // 이미 다음 화면으로 보냈는지
    private String target = OPEN_HOME;    // 열 화면

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            // 시스템이 앱을 복원하는 경우: 이미 다음 화면이 스택에 있으므로 다시 열지 않는다.
            showRequested = false;
            routed = true;
        } else {
            target = readTarget(getIntent());
        }
    }

    // 다른 탭의 "홈"/"셔틀버스" 버튼(CLEAR_TOP|SINGLE_TOP)으로 돌아오는 경우
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        target = readTarget(intent);
        showRequested = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (showRequested) {
            showRequested = false;
            routed = true;

            Intent home = new Intent(this, HomeActivity.class);
            home.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);

            if (OPEN_MAP.equals(target)) {
                Intent map = new Intent(this, WangsimniActivity.class);
                map.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivities(new Intent[]{home, map});
            } else {
                startActivity(home);
            }
        } else if (routed) {
            // 홈 화면에서 뒤로가기로 돌아온 경우 → 빈 화면을 보여주지 않고 앱 종료
            finish();
        }
    }

    private static String readTarget(Intent intent) {
        String value = intent != null ? intent.getStringExtra(EXTRA_OPEN) : null;
        return OPEN_MAP.equals(value) ? OPEN_MAP : OPEN_HOME;
    }
}
