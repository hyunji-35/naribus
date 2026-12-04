package com.example.shuttlebus;

import android.app.Application;

import com.kakao.vectormap.KakaoMapSdk;

/*
 * 앱 전체에서 카카오맵 SDK를 한 번만 초기화하기 위한 Application 클래스.
 * AndroidManifest.xml의 <application android:name=".ShuttlebusApplication"> 에서 연결됨.
 * 네이티브 앱 키는 소스에 두지 않고 local.properties(KAKAO_NATIVE_APP_KEY)에서 읽어
 * BuildConfig와 AndroidManifest.xml의 com.kakao.sdk.AppKey meta-data에 같은 값으로 넣는다.
 */
public class ShuttlebusApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        KakaoMapSdk.init(this, BuildConfig.KAKAO_NATIVE_APP_KEY);
    }
}
