package com.example.driver;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

/*
 * 앱 시작 화면.
 *
 * 1) 로고 화면을 2초 보여준다 (자동으로 다음 화면으로 넘어감)
 * 2) 이 폰이 이미 호차에 등록돼 있으면 바로 운행 화면(DriveActivity)으로 간다.
 * 3) 등록 안 된 폰이면 호차 선택 화면을 보여준다. 호차를 누르면 관리자 비밀번호를 묻고,
 *    맞으면 "이 폰 = 그 호차"로 등록한 뒤 운행 화면으로 간다. (처음 한 번만)
 *    비밀번호를 받는 이유: 팀원 폰이 실수로 같은 호차로 등록돼 데이터가 섞이는 것을 막기 위해.
 *
 * 로고 또는 호차 선택 화면의 제목을 길게 누르면 관리자 모드 비밀번호 창이 뜬다.
 * 운행 종료 후 돌아올 때는 EXTRA_SKIP_SPLASH 로 로고 화면 없이 바로 호차 선택 화면을 보여준다.
 */
public class HomeActivity extends AppCompatActivity {

    public static final String PREFS_NAME = "driver_prefs";
    public static final String KEY_BUS_ID = "busId";
    public static final String KEY_LINE_ID = "lineId";
    public static final String KEY_DIRECTION = "direction";

    // true 이면 로고 화면(2초)을 건너뛰고 바로 호차 선택 화면을 보여준다
    public static final String EXTRA_SKIP_SPLASH = "skipSplash";

    private static final long SPLASH_MILLIS = 2000L;

    // DriveActivity.BUS_* 배열에서 왕십리 1호차 / 2호차의 인덱스
    private static final int IDX_WANGSIMNI_1 = 0;
    private static final int IDX_WANGSIMNI_2 = 1;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View splashLayout;
    private View selectLayout;
    private boolean selectShown = false;

    private final Runnable showSelectRunnable = this::afterSplash;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        splashLayout = findViewById(R.id.splashLayout);
        selectLayout = findViewById(R.id.selectLayout);

        // 관리자 모드 진입: 로고 / 선택 화면 제목을 길게 누르기
        View.OnLongClickListener adminLongClick = v -> {
            AdminAuth.promptLogin(HomeActivity.this);
            return true;
        };
        findViewById(R.id.ivLogo).setOnLongClickListener(adminLongClick);
        findViewById(R.id.tvSelectTitle).setOnLongClickListener(adminLongClick);

        findViewById(R.id.btnBus1).setOnClickListener(v -> startDrive(IDX_WANGSIMNI_1));
        findViewById(R.id.btnBus2).setOnClickListener(v -> startDrive(IDX_WANGSIMNI_2));

        if (getIntent().getBooleanExtra(EXTRA_SKIP_SPLASH, false)) {
            afterSplash();
        } else {
            splashLayout.setVisibility(View.VISIBLE);
            selectLayout.setVisibility(View.GONE);
            handler.postDelayed(showSelectRunnable, SPLASH_MILLIS);
        }
    }

    // 로고 다음: 등록된 폰이면 바로 운행 화면, 아니면 호차 선택(=등록) 화면
    private void afterSplash() {
        if (DeviceRegistry.isRegistered(this)) {
            goDrive();
        } else {
            showSelect();
        }
    }

    // 로고 화면 -> 호차 선택 화면
    private void showSelect() {
        selectShown = true;
        splashLayout.setVisibility(View.GONE);
        selectLayout.setVisibility(View.VISIBLE);
    }

    // 호차를 누름: 관리자 비밀번호 → 이 폰을 그 호차로 등록 → 운행 화면
    private void startDrive(int idx) {
        AdminAuth.promptPassword(this, DriveActivity.BUS_LABELS[idx] + "로 이 폰 등록",
                () -> RegistrationFlow.start(this, idx, this::goDrive));
    }

    private void goDrive() {
        Intent intent = new Intent(this, DriveActivity.class);
        intent.putExtra(DriveActivity.EXTRA_FROM_SELECT, true);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(showSelectRunnable);
        super.onDestroy();
    }
}
