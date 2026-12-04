package com.example.driver;

import android.app.Application;
import android.util.Log;

import com.google.firebase.database.FirebaseDatabase;

/*
 * 앱이 켜질 때 가장 먼저 한 번 실행된다.
 *
 * Realtime Database의 "오프라인 저장"을 켠다. 인터넷이 끊긴 동안의 쓰기를 폰에 쌓아 두었다가
 * 연결되면 보내 주므로, 터널이나 지하에서도 운행 기록이 빠지지 않는다.
 * 이 설정은 DB를 처음 쓰기 전에 해야 해서 여기에 둔다.
 */
public class DriverApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            FirebaseDatabase.getInstance().setPersistenceEnabled(true);
        } catch (Exception e) {
            Log.w("DriverApplication", "오프라인 저장을 켜지 못했다: " + e.getMessage());
        }
    }
}
