package com.example.driver;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.annotation.NonNull;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/*
 * 폰 등록과 원격 명령에 쓰는 값들을 한곳에 모은 클래스.
 *
 * ■ 폰 등록 (한 호차 = 한 폰)
 *   - 폰마다 처음 설치할 때 고유 번호(deviceId)를 하나 만들어 폰 안에 저장한다.
 *   - 관리자 비밀번호를 넣고 "이 폰 = N호차"로 등록하면, 폰 안과 Firebase 양쪽에 기록한다.
 *       Firebase: bus_registry/{busId} = { deviceId, device, registeredAt }
 *   - 등록된 폰만 측정할 수 있다. 등록되지 않은 폰은 [운행 시작]을 눌러도 측정하지 않는다.
 *   - 다른 폰을 같은 호차로 등록하면 bus_registry 값이 바뀌고, 원래 폰은 그걸 보고 스스로 측정을 멈춘다.
 *     그래서 같은 호차로 두 폰이 동시에 측정하는 일이 생기지 않는다.
 *
 * ■ 원격 명령 (필드값만 바꾸면 셔틀폰이 따라 한다)
 *   - control/{busId} = { desired: "on" | "off", desiredBy, desiredAt }
 *     관리자 모드든, 기사님의 [운행 시작]·[운행 종료] 버튼이든, 23:20 자동 종료든 모두 이 값만 바꾼다.
 *     셔틀폰은 이 값을 계속 보고 있다가 "on"이면 측정을 켜고 "off"면 끈다.
 *   - status/{busId} = { mode, lastSeen, battery, charging, stateText, ... }
 *     셔틀폰이 1분마다 써 준다. 관리자 화면은 이 값으로 셔틀폰이 살아 있는지 확인한다.
 */
public final class DeviceRegistry {

    public static final String DESIRED_ON = "on";
    public static final String DESIRED_OFF = "off";

    private static final String PREFS = "device_prefs";
    private static final String KEY_DEVICE_ID = "deviceId";
    private static final String KEY_BUS_INDEX = "busIndex";

    private DeviceRegistry() {}

    // ===== 이 폰의 고유 번호 =====

    /** 이 폰의 고유 번호. 처음 부를 때 만들어 저장한다. 앱을 지웠다 다시 깔면 새 번호가 된다. */
    public static synchronized String deviceId(Context context) {
        SharedPreferences p = prefs(context);
        String id = p.getString(KEY_DEVICE_ID, null);
        if (id == null) {
            id = UUID.randomUUID().toString().replace("-", "");
            p.edit().putString(KEY_DEVICE_ID, id).apply();
        }
        return id;
    }

    /** 기록에 붙이는 짧은 번호 (앞 8글자) */
    public static String shortId(Context context) {
        return deviceId(context).substring(0, 8);
    }

    public static String deviceModel() {
        return Build.MANUFACTURER + " " + Build.MODEL;
    }

    // ===== 이 폰의 등록 정보 (폰 안) =====

    /** 이 폰이 등록된 호차의 번호(DriveActivity.BUS_* 배열 위치). 등록 안 됐으면 -1 */
    public static int registeredIndex(Context context) {
        int idx = prefs(context).getInt(KEY_BUS_INDEX, -1);
        return (idx >= 0 && idx < DriveActivity.BUS_IDS.length) ? idx : -1;
    }

    public static boolean isRegistered(Context context) {
        return registeredIndex(context) >= 0;
    }

    /** 이 폰이 등록된 busId. 등록 안 됐으면 null */
    public static String registeredBusId(Context context) {
        int idx = registeredIndex(context);
        return idx < 0 ? null : DriveActivity.BUS_IDS[idx];
    }

    private static void saveLocal(Context context, int idx) {
        prefs(context).edit().putInt(KEY_BUS_INDEX, idx).apply();
        // 기존 화면 코드가 읽는 값도 같이 맞춰 둔다
        context.getSharedPreferences(HomeActivity.PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(HomeActivity.KEY_BUS_ID, DriveActivity.BUS_IDS[idx])
                .putString(HomeActivity.KEY_LINE_ID, DriveActivity.LINE_IDS[idx])
                .putString(HomeActivity.KEY_DIRECTION, DriveActivity.DIRECTIONS[idx])
                .apply();
    }

    public static void clearLocal(Context context) {
        prefs(context).edit().remove(KEY_BUS_INDEX).apply();
    }

    // ===== 등록 / 해제 =====

    /** 이 폰을 idx 호차로 등록한다. 다른 폰이 그 호차에 등록돼 있었다면 이 폰으로 옮겨진다. */
    public static void register(Context context, int idx) {
        int old = registeredIndex(context);
        if (old >= 0 && old != idx) {
            // 다른 호차에서 옮겨 오는 경우: 예전 호차 자리가 이 폰 것이면 비운다
            releaseIfMine(context, DriveActivity.BUS_IDS[old]);
        }
        saveLocal(context, idx);
        writeRegistry(context, idx);
    }

    /** Firebase에 "이 호차 = 이 폰"을 쓴다 */
    public static void writeRegistry(Context context, int idx) {
        Map<String, Object> v = new HashMap<>();
        v.put("deviceId", deviceId(context));
        v.put("device", deviceModel());
        v.put("registeredAt", ServerValue.TIMESTAMP);
        registryRef(DriveActivity.BUS_IDS[idx]).setValue(v);
    }

    /** 이 폰의 등록을 해제한다 (폰 안 + Firebase에서 이 폰 것일 때만) */
    public static void unregister(Context context) {
        String busId = registeredBusId(context);
        clearLocal(context);
        if (busId != null) {
            releaseIfMine(context, busId);
        }
    }

    private static void releaseIfMine(Context context, String busId) {
        final String me = deviceId(context);
        final DatabaseReference ref = registryRef(busId);
        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String owner = snapshot.child("deviceId").getValue(String.class);
                if (me.equals(owner)) {
                    ref.removeValue();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    // ===== 원격 명령 =====

    /**
     * 측정을 켜거나 끄라는 "원하는 상태"를 쓴다.
     * @param by 누가 바꿨는지: "admin", "driver", "auto_stop"
     */
    public static void setDesired(String busId, boolean on, String by) {
        if (busId == null) return;
        Map<String, Object> v = new HashMap<>();
        v.put("desired", on ? DESIRED_ON : DESIRED_OFF);
        v.put("desiredBy", by);
        v.put("desiredAt", ServerValue.TIMESTAMP);
        controlRef(busId).updateChildren(v);
    }

    // ===== Firebase 경로 =====

    public static DatabaseReference registryRef(String busId) {
        return FirebaseDatabase.getInstance().getReference("bus_registry").child(busId);
    }

    public static DatabaseReference controlRef(String busId) {
        return FirebaseDatabase.getInstance().getReference("control").child(busId);
    }

    public static DatabaseReference statusRef(String busId) {
        return FirebaseDatabase.getInstance().getReference("status").child(busId);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
