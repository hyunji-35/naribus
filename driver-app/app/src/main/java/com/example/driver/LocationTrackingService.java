package com.example.driver;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.BatteryManager;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;

import java.util.HashMap;
import java.util.Map;

/*
 * 셔틀폰에서 항상 살아 있는 포그라운드 서비스.
 *
 * 두 가지 모드가 있다.
 *   대기 : GPS는 끈 채 Firebase의 control/{busId}/desired 값만 지켜본다. 상단 알림 "대기 중".
 *   측정 : desired 가 "on"이면 GPS를 켜고 위치 측정·기록을 한다(LocationHelper). 상단 알림 "운행 중".
 *
 * 그래서 관리자는 control/{busId}/desired 값만 바꾸면 되고, 셔틀폰 화면에 손대지 않아도 측정이 켜지고 꺼진다.
 * 기사님 화면의 [운행 시작]·[운행 종료] 버튼도 같은 값을 바꾸는 방식이라 둘이 엇갈리지 않는다.
 *
 * 이 서비스가 돌려면 이 폰이 호차에 등록돼 있어야 한다(DeviceRegistry). 등록 안 된 폰에서는 바로 멈춘다.
 * 다른 폰이 같은 호차로 등록되면(bus_registry 값이 바뀌면) 측정을 멈추고 서비스도 끈다.
 *
 * 1분마다 status/{busId} 에 살아 있다는 신호(모드, 배터리, 충전 여부, 버스 상태)를 쓴다.
 * 시스템이 서비스를 죽이면 다시 살리고(START_STICKY), 다시 살아나면 desired 값을 다시 읽어 그대로 맞춘다.
 */
public class LocationTrackingService extends Service implements LocationHelper.LocationUpdateListener {

    private static final String TAG = "TrackingService";
    private static final String CHANNEL_ID = "shuttle_driving_channel";
    private static final int NOTIFICATION_ID = 1;
    private static final long HEARTBEAT_MILLIS = 60_000L;

    /** 대기 모드로 띄우기 (앱 화면을 열 때, 폰이 켜질 때) */
    public static final String ACTION_STANDBY = "com.example.driver.action.STANDBY";
    /** 기사님 [운행 시작]: desired 를 "on"으로 바꾼다 */
    public static final String ACTION_START = "com.example.driver.action.START_TRACKING";
    /** 기사님 [운행 종료]: desired 를 "off"로 바꾼다 */
    public static final String ACTION_STOP = "com.example.driver.action.STOP_TRACKING";
    /** 등록 해제 등으로 서비스 자체를 끈다 */
    public static final String ACTION_SHUTDOWN = "com.example.driver.action.SHUTDOWN";

    private final IBinder binder = new LocalBinder();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private LocationHelper locationHelper;
    private LocationHelper.LocationUpdateListener boundListener;

    private int busIndex = -1;
    private String currentBusId = "";
    private String currentLineId = "";
    private String currentDirection = "";

    private boolean standbyActive = false;
    private boolean measuring = false;
    private String lastDesired = null;
    private BusLocationData lastData;
    private String lastNotificationText = null;

    private DatabaseReference controlRef;
    private DatabaseReference registryRef;
    private ValueEventListener controlListener;
    private ValueEventListener registryListener;

    private final Runnable heartbeat = new Runnable() {
        @Override
        public void run() {
            writeStatus();
            handler.postDelayed(this, HEARTBEAT_MILLIS);
        }
    };

    public class LocalBinder extends Binder {
        LocationTrackingService getService() {
            return LocationTrackingService.this;
        }
    }

    // ===== 화면이 쓰는 값 =====

    /** 지금 측정 중인지 */
    public boolean isTracking() { return measuring; }

    public String getCurrentBusId() { return currentBusId; }

    public BusLocationData getLastData() { return lastData; }

    public boolean isGpsEnabled() { return locationHelper.isGpsEnabled(); }

    public void setListener(LocationHelper.LocationUpdateListener listener) {
        this.boundListener = listener;
    }

    // ===== 생명주기 =====

    @Override
    public void onCreate() {
        super.onCreate();
        locationHelper = new LocationHelper(this, this);
        createNotificationChannel();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // intent 가 null 이면 시스템이 죽였다가 다시 살린 경우다. 대기 모드로 돌아가 desired 를 다시 읽는다.
        String action = intent != null && intent.getAction() != null ? intent.getAction() : ACTION_STANDBY;

        if (ACTION_SHUTDOWN.equals(action)) {
            shutdown();
            return START_NOT_STICKY;
        }

        if (!ensureStandby()) {
            // startForegroundService()로 불렸으면 반드시 한 번은 포그라운드로 올렸다가 내려야 앱이 죽지 않는다
            briefForegroundThenStop();
            return START_NOT_STICKY;
        }

        if (ACTION_START.equals(action)) {
            DeviceRegistry.setDesired(currentBusId, true, "driver");
        } else if (ACTION_STOP.equals(action)) {
            DeviceRegistry.setDesired(currentBusId, false, "driver");
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        detachListeners();
        handler.removeCallbacks(heartbeat);
        if (measuring) {
            locationHelper.stopTracking();
            measuring = false;
        }
        if (standbyActive && !currentBusId.isEmpty()) {
            writeStatusMode("stopped");
        }
        standbyActive = false;
        super.onDestroy();
    }

    // ===== 대기 모드 =====

    /** 등록된 폰이면 포그라운드로 올리고 Firebase 지켜보기를 시작한다. 이미 대기 중이면 그대로. */
    private boolean ensureStandby() {
        int idx = DeviceRegistry.registeredIndex(this);
        if (idx < 0) {
            Log.w(TAG, "등록되지 않은 폰이라 시작하지 않음");
            return false;
        }
        if (standbyActive && idx == busIndex) {
            return true;
        }
        if (standbyActive) {
            // 등록 호차가 바뀐 경우: 정리하고 새로 시작
            stopMeasuring();
            detachListeners();
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "위치 권한이 없어 시작하지 않음");
            return false;
        }

        busIndex = idx;
        currentBusId = DriveActivity.BUS_IDS[idx];
        currentLineId = DriveActivity.LINE_IDS[idx];
        currentDirection = DriveActivity.DIRECTIONS[idx];

        try {
            Notification n = buildNotification(standbyText());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, n,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
        } catch (Exception e) {
            // 앱이 뒤에 있는데 위치 권한이 "항상 허용"이 아니면 안드로이드가 막는다
            Log.e(TAG, "포그라운드 시작 실패: " + e.getMessage(), e);
            return false;
        }

        standbyActive = true;
        lastNotificationText = null;
        attachListeners();
        handler.removeCallbacks(heartbeat);
        handler.post(heartbeat);
        return true;
    }

    private void briefForegroundThenStop() {
        if (!standbyActive && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            try {
                Notification n = buildNotification("등록되지 않은 폰이라 측정하지 않습니다");
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFICATION_ID, n,
                            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
                } else {
                    startForeground(NOTIFICATION_ID, n);
                }
            } catch (Exception ignored) {
            }
            stopForeground(true);
        }
        if (!standbyActive) stopSelf();
    }

    private void attachListeners() {
        controlRef = DeviceRegistry.controlRef(currentBusId);
        controlListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String desired = snapshot.child("desired").getValue(String.class);
                lastDesired = desired;
                if (DeviceRegistry.DESIRED_ON.equals(desired)) {
                    startMeasuring();
                } else {
                    stopMeasuring();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "원격 명령을 읽지 못함: " + error.getMessage());
            }
        };
        controlRef.addValueEventListener(controlListener);

        registryRef = DeviceRegistry.registryRef(currentBusId);
        registryListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                onRegistryChanged(snapshot.child("deviceId").getValue(String.class));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        };
        registryRef.addValueEventListener(registryListener);
    }

    private void detachListeners() {
        if (controlRef != null && controlListener != null) controlRef.removeEventListener(controlListener);
        if (registryRef != null && registryListener != null) registryRef.removeEventListener(registryListener);
        controlRef = null;
        registryRef = null;
        controlListener = null;
        registryListener = null;
    }

    /** bus_registry 값이 바뀌었을 때: 다른 폰으로 옮겨졌으면 이 폰은 물러난다 */
    private void onRegistryChanged(String owner) {
        String me = DeviceRegistry.deviceId(this);
        if (!DeviceRegistry.isRegistered(this)) {
            // 이 폰에서 등록 해제함
            shutdown();
        } else if (owner == null) {
            // Firebase 쪽 기록이 비어 있음 (처음 등록이 오프라인이었거나 콘솔에서 지움): 다시 써 둔다
            DeviceRegistry.writeRegistry(this, busIndex);
        } else if (!owner.equals(me)) {
            Log.w(TAG, currentBusId + " 이(가) 다른 폰으로 등록돼 이 폰은 측정을 멈춘다");
            DeviceRegistry.clearLocal(this);
            shutdown();
        }
    }

    // ===== 측정 켜기 / 끄기 =====

    private void startMeasuring() {
        if (measuring || !standbyActive) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "위치 권한이 없어 측정을 시작하지 못함");
            return;
        }
        lastData = null;
        locationHelper.startTracking(currentBusId, currentLineId, currentDirection);
        measuring = true;
        updateNotification(currentDirection + " · 위치를 확인하는 중...");
        writeStatus();
        if (boundListener != null) boundListener.onTrackingStateChanged(true);
    }

    private void stopMeasuring() {
        if (!measuring) return;
        locationHelper.stopTracking();
        measuring = false;
        lastData = null;
        updateNotification(standbyText());
        writeStatus();
        if (boundListener != null) boundListener.onTrackingStateChanged(false);
    }

    /** 서비스를 완전히 끈다 (등록 해제, 다른 폰으로 옮겨짐) */
    private void shutdown() {
        stopMeasuring();
        detachListeners();
        handler.removeCallbacks(heartbeat);
        if (standbyActive && !currentBusId.isEmpty()) {
            writeStatusMode("stopped");
        }
        standbyActive = false;
        stopForeground(true);
        stopSelf();
        if (boundListener != null) boundListener.onTrackingStateChanged(false);
    }

    // ===== 살아 있다는 신호 =====

    private void writeStatus() {
        writeStatusMode(measuring ? "measuring" : "standby");
    }

    private void writeStatusMode(String mode) {
        if (currentBusId.isEmpty()) return;
        Map<String, Object> v = new HashMap<>();
        v.put("deviceId", DeviceRegistry.deviceId(this));
        v.put("device", DeviceRegistry.deviceModel());
        v.put("mode", mode);
        v.put("lastSeen", ServerValue.TIMESTAMP);
        v.put("appVersion", appVersion());
        if (lastData != null && lastData.stateText != null) {
            v.put("stateText", lastData.stateText);
        }
        Intent battery = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery != null) {
            int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            int plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            if (level >= 0 && scale > 0) v.put("battery", Math.round(level * 100f / scale));
            v.put("charging", plugged != 0);
        }
        DeviceRegistry.statusRef(currentBusId).setValue(v);
    }

    private String appVersion() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return String.valueOf(info.versionName);
        } catch (Exception e) {
            return "unknown";
        }
    }

    // ===== 알림 =====

    private String standbyText() {
        return "대기 중 · 원격 명령을 기다리는 중";
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "셔틀버스 운행 중 알림",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("앱을 닫아도 이 알림이 표시되며, 원격 명령 대기와 위치 측정이 계속됩니다.");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification(String statusText) {
        Intent tapIntent = new Intent(this, DriveActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, tapIntent, flags);

        String label = busLabelFor(currentBusId);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(measuring ? "한양여대 셔틀버스 운행 중" : "한양여대 셔틀버스 대기 중")
                .setContentText(label + " · " + statusText)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setOngoing(true)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    private String busLabelFor(String busId) {
        for (int i = 0; i < DriveActivity.BUS_IDS.length; i++) {
            if (DriveActivity.BUS_IDS[i].equals(busId)) return DriveActivity.BUS_LABELS[i];
        }
        return busId;
    }

    private void updateNotification(String statusText) {
        // 문구가 바뀌었을 때만 알림을 다시 그린다 (2초마다 다시 그리지 않도록)
        if (statusText != null && statusText.equals(lastNotificationText)) return;
        lastNotificationText = statusText;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification(statusText));
        }
    }

    // "가는 중 · 왕십리역까지 4분", "복귀 중 · 한양여대까지 6분" 처럼 상태와 ETA를 한 줄로 만든다
    static String statusTextFor(BusLocationData data) {
        if (data == null || data.stateText == null) return "";
        if (data.etaText != null && data.targetStop != null && !Boolean.TRUE.equals(data.arrived)) {
            return data.stateText + " · " + data.targetStop + "까지 " + data.etaText;
        }
        if (Boolean.TRUE.equals(data.arrived) && data.targetStop != null) {
            return data.targetStop + " 도착";
        }
        if (data.returnEtaText != null && data.returnTargetStop != null) {
            return data.stateText + " · " + data.returnTargetStop + "까지 " + data.returnEtaText;
        }
        return data.stateText;
    }

    // ===== LocationHelper.LocationUpdateListener =====

    @Override
    public void onLocationUpdated(BusLocationData data) {
        if (!measuring) return;
        this.lastData = data;
        updateNotification(statusTextFor(data));
        if (boundListener != null) {
            boundListener.onLocationUpdated(data);
        }
    }

    @Override
    public void onGpsAvailabilityChanged(boolean isGpsEnabled) {
        if (boundListener != null) {
            boundListener.onGpsAvailabilityChanged(isGpsEnabled);
        }
    }

    // 23:20 자동 종료: desired 를 "off"로 바꾸고 측정을 멈춘다. 서비스는 대기 모드로 남는다.
    // (desired 를 그대로 두면 다시 켜 버리므로 반드시 같이 바꾼다)
    @Override
    public void onAutoStopRequested() {
        DeviceRegistry.setDesired(currentBusId, false, "auto_stop");
        stopMeasuring();
        if (boundListener != null) {
            boundListener.onAutoStopRequested();
        }
    }

    @Override
    public void onTrackingStateChanged(boolean tracking) {
        // LocationHelper는 이 콜백을 부르지 않는다. 화면 쪽 인터페이스를 맞추기 위한 자리.
    }

    /** 다른 화면에서 서비스를 대기 모드로 띄울 때 쓴다 */
    public static void startStandby(Context context) {
        Intent i = new Intent(context, LocationTrackingService.class);
        i.setAction(ACTION_STANDBY);
        ContextCompat.startForegroundService(context, i);
    }
}
