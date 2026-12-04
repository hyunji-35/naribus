package com.example.shuttlebus;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.animation.DecelerateInterpolator;


import com.google.firebase.auth.FirebaseAuth;

/**
 * ▶ 시작 화면 (나리버스)
 *
 *   1) 버스 그림이 살짝 아래에서 올라오며 나타나고, 이어서 "나리버스" 글자가 나타남
 *   2) 하단 동그라미 진행 바가 왼쪽부터 하나씩 보라색으로 채워짐
 *   3) 4개가 다 채워지면 다음 화면으로 부드럽게(페이드) 넘어감
 *
 *   다음 화면: 지금까지와 같이 로그인 화면 (로그인하면 홈 화면으로 이동)
 */
public class SplashActivity extends PhoneSizedActivity {

    /** 진행 바가 채워지기 시작하기 전 대기 (그림·글자가 나타나는 시간) */
    private static final long FILL_DELAY_MS = 450;
    /** 첫 동그라미 → 마지막 동그라미까지 채워지는 시간 */
    private static final long FILL_DURATION_MS = 1500;

    private SplashProgressView progress;
    private boolean moved = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        getWindow().setStatusBarColor(Color.WHITE);

        // 등장 애니메이션
        View bus = findViewById(R.id.ivSplashBus);
        View title = findViewById(R.id.tvSplashTitle);
        View sub = findViewById(R.id.tvSplashSub);
        float rise = 18 * getResources().getDisplayMetrics().density;
        appear(bus, rise, 0);
        appear(title, rise / 2, 150);
        appear(sub, rise / 2, 220);

        // 진행 바가 다 채워지면 다음 화면으로
        progress = findViewById(R.id.splashProgress);
        progress.start(FILL_DELAY_MS, FILL_DURATION_MS, this::goNext);
    }

    private void appear(View v, float fromY, long delay) {
        v.setAlpha(0f);
        v.setTranslationY(fromY);
        v.animate().alpha(1f).translationY(0f)
                .setStartDelay(delay).setDuration(420)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    private void goNext() {
        if (moved || isFinishing()) return;
        moved = true;
        // 앱을 새로 켤 때마다 이전 로그인 기록을 지우고, 항상 로그인 화면으로 보냄 (기존과 동일)
        FirebaseAuth.getInstance().signOut();
        startActivity(new Intent(this, LoginActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (progress != null) progress.cancel();
    }
}
