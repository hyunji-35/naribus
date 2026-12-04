package com.example.shuttlebus;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.util.DisplayMetrics;

/**
 * ▶ 태블릿(갤럭시 탭 등)에서도 휴대폰과 같은 비율로 보이게 하는 계산.
 *
 *   화면의 짧은 쪽이 600dp 이상인 기기(태블릿)에서만,
 *   짧은 쪽 너비가 PHONE_WIDTH_DP(411dp)가 되도록 화면 밀도(dpi)를 바꾼 Context 를 만든다.
 *   모든 화면(PhoneSizedActivity)이 화면을 만들기 전에 이 Context 를 쓰기 때문에
 *   레이아웃·글자·이미지가 처음부터 휴대폰 기준으로 계산된다.
 *   휴대폰에서는 받은 Context 를 그대로 돌려준다.
 *
 *   (예전 방식: 화면이 만들어진 뒤 DisplayMetrics 값만 바꾸던 방식은
 *    시스템이 값을 다시 덮어쓰면 원래 크기로 돌아가는 문제가 있어서 바꿨다)
 */
public final class PhoneScale {

    /** 기준 휴대폰 너비 (dp). 갤럭시 S 시리즈 기본값 약 411dp */
    public static final float PHONE_WIDTH_DP = 411f;
    /** 이 값 이상이면 태블릿으로 보고 맞춘다 (dp) */
    public static final float TABLET_MIN_DP = 600f;

    private PhoneScale() {}

    public static Context wrap(Context base) {
        DisplayMetrics sys = Resources.getSystem().getDisplayMetrics();
        int shortPx = Math.min(sys.widthPixels, sys.heightPixels);
        int longPx = Math.max(sys.widthPixels, sys.heightPixels);
        if (shortPx / sys.density < TABLET_MIN_DP) return base;          // 휴대폰: 그대로

        int dpi = Math.round(shortPx / PHONE_WIDTH_DP * DisplayMetrics.DENSITY_DEFAULT);
        float density = dpi / (float) DisplayMetrics.DENSITY_DEFAULT;

        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        boolean portrait = cfg.orientation != Configuration.ORIENTATION_LANDSCAPE;
        cfg.densityDpi = dpi;
        cfg.smallestScreenWidthDp = Math.round(shortPx / density);
        cfg.screenWidthDp = Math.round((portrait ? shortPx : longPx) / density);
        cfg.screenHeightDp = Math.round((portrait ? longPx : shortPx) / density);
        return base.createConfigurationContext(cfg);
    }
}
