package com.example.driver;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.ValueEventListener;

/*
 * "이 폰을 N호차로 등록" 하는 과정 (호차 선택 화면과 관리자 화면이 같이 쓴다).
 *
 * 1) 이미 다른 폰이 그 호차에 등록돼 있으면, 옮길지 한 번 더 묻는다.
 *    옮기면 원래 폰은 bus_registry가 바뀐 것을 보고 스스로 측정을 멈춘다.
 * 2) 등록한다 (폰 안 + Firebase).
 * 3) 위치 권한이 "항상 허용"이 아니면 설정 화면으로 안내한다.
 *    "항상 허용"이어야 폰이 재부팅된 뒤에도 대기 서비스가 저절로 다시 켜진다.
 *
 * 비밀번호 확인은 부르는 쪽에서 먼저 한다.
 */
public final class RegistrationFlow {

    private RegistrationFlow() {}

    public static void start(final Activity activity, final int idx, final Runnable onDone) {
        final String label = DriveActivity.BUS_LABELS[idx];
        final String me = DeviceRegistry.deviceId(activity);

        DeviceRegistry.registryRef(DriveActivity.BUS_IDS[idx])
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String owner = snapshot.child("deviceId").getValue(String.class);
                        String device = snapshot.child("device").getValue(String.class);
                        if (owner == null || owner.equals(me)) {
                            doRegister(activity, idx, onDone);
                        } else {
                            new AlertDialog.Builder(activity)
                                    .setTitle(label + "에 이미 등록된 폰이 있어요")
                                    .setMessage("등록된 폰: " + (device != null ? device : "알 수 없음")
                                            + " (" + owner.substring(0, Math.min(8, owner.length())) + ")\n\n"
                                            + "이 폰으로 옮기면 원래 폰은 측정을 멈춥니다. 옮길까요?")
                                    .setPositiveButton("이 폰으로 옮기기", (d, w) -> doRegister(activity, idx, onDone))
                                    .setNegativeButton("취소", null)
                                    .show();
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Toast.makeText(activity, "등록 정보를 확인하지 못했어요. 인터넷 연결을 확인해 주세요.",
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    private static void doRegister(Activity activity, int idx, Runnable onDone) {
        DeviceRegistry.register(activity, idx);
        Toast.makeText(activity, "이 폰을 " + DriveActivity.BUS_LABELS[idx] + "로 등록했어요.",
                Toast.LENGTH_SHORT).show();
        askBackgroundLocationIfNeeded(activity, onDone);
    }

    /** 위치 권한이 "항상 허용"인지. 안드로이드 9 이하는 따로 없으므로 true */
    public static boolean hasBackgroundLocation(Activity activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true;
        return ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static void askBackgroundLocationIfNeeded(final Activity activity, final Runnable onDone) {
        if (hasBackgroundLocation(activity)) {
            if (onDone != null) onDone.run();
            return;
        }
        new AlertDialog.Builder(activity)
                .setTitle("위치 권한을 '항상 허용'으로 바꿔 주세요")
                .setMessage("설정 → 권한 → 위치 → '항상 허용'\n\n"
                        + "이렇게 해야 폰이 재부팅돼도 앱이 저절로 대기 상태로 돌아와, "
                        + "관리자 모드의 원격 시작을 받을 수 있어요.")
                .setPositiveButton("설정 열기", (d, w) -> {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", activity.getPackageName(), null));
                    activity.startActivity(i);
                    if (onDone != null) onDone.run();
                })
                .setNegativeButton("나중에", (d, w) -> {
                    if (onDone != null) onDone.run();
                })
                .setCancelable(false)
                .show();
    }
}
