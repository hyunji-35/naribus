package com.example.driver;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import androidx.core.content.ContextCompat;

/*
 * 폰이 켜졌을 때(재부팅), 앱이 업데이트됐을 때 대기 서비스를 저절로 다시 띄운다.
 * 그래야 사람이 앱을 열지 않아도 관리자 모드의 원격 시작을 받을 수 있다.
 *
 * 측정은 여기서 켜지 않는다. 대기 서비스가 control/{busId}/desired 를 읽어서,
 * "on"이면 그때 측정을 켠다.
 *
 * 조건: 이 폰이 호차에 등록돼 있고, 위치 권한이 "항상 허용"일 것.
 * ("앱 사용 중에만 허용"이면 안드로이드가 뒤에서 위치 서비스를 띄우는 걸 막는다)
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent != null ? intent.getAction() : null;
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                && !"android.intent.action.QUICKBOOT_POWERON".equals(action)) {
            return;
        }
        if (!DeviceRegistry.isRegistered(context)) return;

        boolean fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean background = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        if (!fine || !background) {
            Log.w("BootReceiver", "위치 권한이 '항상 허용'이 아니라 자동으로 띄우지 않음");
            return;
        }
        try {
            LocationTrackingService.startStandby(context);
        } catch (Exception e) {
            Log.e("BootReceiver", "대기 서비스를 띄우지 못함: " + e.getMessage(), e);
        }
    }
}
