package com.example.driver;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import androidx.appcompat.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/*
 * "운행 대기 중 / 운행 중" 메인 화면 (기사님 화면)
 *
 * 호차는 이 폰에 등록된 호차로 고정이다(DeviceRegistry). 등록 안 된 폰이면 호차 선택(등록) 화면으로 돌려보낸다.
 *
 * 화면을 열면 대기 서비스(LocationTrackingService)를 띄운다. 서비스는 Firebase의
 * control/{busId}/desired 값을 지켜보다가 "on"이면 측정을 켜고 "off"면 끈다.
 * [운행 시작]·[운행 종료] 버튼도 이 값을 바꾸는 방식이고, 관리자 모드에서 원격으로 바꿔도
 * 서비스가 알려 주므로(onTrackingStateChanged) 이 화면이 저절로 바뀐다.
 */

public class DriveActivity extends AppCompatActivity implements LocationHelper.LocationUpdateListener {

    private static final int REQUEST_PERMISSIONS = 1001;

    // HomeActivity의 호차 선택 화면을 거쳐 들어왔는지 (참고용)
    public static final String EXTRA_FROM_SELECT = "fromSelect";

    private static final int COLOR_START_GREEN = Color.parseColor("#2ECC71");
    private static final int COLOR_END_RED = Color.parseColor("#E15B5B");
    private static final int COLOR_END_GRAY = Color.parseColor("#C9CCD1");
    private static final int COLOR_GPS_CONNECTED = Color.parseColor("#1A73E8");
    private static final int COLOR_GPS_DISCONNECTED = Color.parseColor("#9AA0A6");

    // 호차 4개 + 각 호차에 대응하는 busId/lineId/direction (HomeActivity와 동일한 목록)
    static final String[] BUS_LABELS =  {"왕십리역 1호차",   "왕십리역 2호차",   "한양대역 1호차",  "한양대역 2호차"};
    static final String[] BUS_IDS =     {"wangsimni_bus_1", "wangsimni_bus_2", "hanyang_bus_1", "hanyang_bus_2"};
    static final String[] LINE_IDS =    {"wangsimni_line",  "wangsimni_line",  "hanyang_line",  "hanyang_line"};
    static final String[] DIRECTIONS =  {"왕십리역 방면",    "왕십리역 방면",    "한양대역 방면",   "한양대역 방면"};

    private TextView tvStatus;
    private ImageView ivGps;
    private Button btnStart;
    private Button btnEnd;
    private Spinner spinnerBus;

    // 현재 연결된 위치 추적 서비스 객체
    private LocationTrackingService boundService;
    private boolean isServiceBound = false;
    private boolean isBindRequested = false;
    private boolean isDriving = false;

    // 권한 승인 후 자동으로 운행 시작을 재시도하기 위한 플래그
    private boolean pendingStartAfterPermission = false;

    // Activity와 LocationTrackingService를 연결하는 객체
    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            LocationTrackingService.LocalBinder binder = (LocationTrackingService.LocalBinder) service;
            boundService = binder.getService();
            isServiceBound = true;
            boundService.setListener(DriveActivity.this);
            updateGpsIcon(boundService.isGpsEnabled());

            // 화면이 재생성됐는데 이미 운행 중이었으면, 스피너도 그 버스로 맞춰주고 상태 갱신
            // 화면을 꺼 둔 사이에 원격으로 켜지거나 꺼졌을 수 있으니 서비스 상태에 맞춘다
            if (boundService.isTracking() != isDriving) {
                isDriving = boundService.isTracking();
                updateStatusUi();
            }
            if (boundService.isTracking()) {
                showDriveState(boundService.getLastData());
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            boundService = null;
            isServiceBound = false;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_drive);

        // 등록 안 된 폰은 측정할 수 없다: 호차 선택(등록) 화면으로
        if (!DeviceRegistry.isRegistered(this)) {
            Intent home = new Intent(this, HomeActivity.class);
            home.putExtra(HomeActivity.EXTRA_SKIP_SPLASH, true);
            startActivity(home);
            finish();
            return;
        }

        tvStatus = findViewById(R.id.tvStatus);
        ivGps = findViewById(R.id.ivGps);
        btnStart = findViewById(R.id.btnStart);
        btnEnd = findViewById(R.id.btnEnd);
        spinnerBus = findViewById(R.id.spinnerBus);

        setupBusSpinner(); // 스피너 채우기 + 홈 화면에서 고른 값으로 기본 선택
        updateStatusUi();

        // 상단 제목("한양여대 셔틀버스")을 길게 누르면 관리자 모드 비밀번호 창이 뜬다 (관리자 화면으로 돌아가기용)
        View.OnLongClickListener adminLongClick = v -> {
            AdminAuth.promptLogin(DriveActivity.this);
            return true;
        };
        findViewById(R.id.tvTitle).setOnLongClickListener(adminLongClick);

        btnStart.setOnClickListener(v -> onStartClicked());
        btnEnd.setOnClickListener(v -> confirmEnd());
    }

    // 스피너에는 이 폰에 등록된 호차 하나만 보여주고, 바꿀 수 없게 한다
    private void setupBusSpinner() {
        int idx = DeviceRegistry.registeredIndex(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item,
                Arrays.asList(idx >= 0 ? BUS_LABELS[idx] : "등록 안 됨"));
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerBus.setAdapter(adapter);
        spinnerBus.setEnabled(false);
    }

    // 화면이 보일 때: 대기 서비스를 띄우고(권한이 있으면) 연결
    @Override
    protected void onStart() {
        super.onStart();
        if (!DeviceRegistry.isRegistered(this)) return;
        if (missingPermissions().isEmpty()) {
            LocationTrackingService.startStandby(this);
        }
        Intent intent = new Intent(this, LocationTrackingService.class);
        bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);
        isBindRequested = true;
    }

    // 화면이 사라질 때 서비스와의 연결만 해제
    @Override
    protected void onStop() {
        super.onStop();
        if (isServiceBound && boundService != null) {
            boundService.setListener(null);
        }
        if (isBindRequested) {
            unbindService(serviceConnection);
            isBindRequested = false;
        }
        isServiceBound = false;
        boundService = null;
    }

    // 운행 시작 버튼을 눌렀을 때 실행
    private void onStartClicked() {
        if (isDriving) return;
        if (!DeviceRegistry.isRegistered(this)) {
            // 그 사이 다른 폰이 이 호차로 등록돼 이 폰의 등록이 풀린 경우
            Toast.makeText(this, "이 폰은 더 이상 등록된 측정용 폰이 아닙니다.", Toast.LENGTH_LONG).show();
            Intent home = new Intent(this, HomeActivity.class);
            home.putExtra(HomeActivity.EXTRA_SKIP_SPLASH, true);
            startActivity(home);
            finish();
            return;
        }

        List<String> missing = missingPermissions();
        if (!missing.isEmpty()) {
            pendingStartAfterPermission = true;
            ActivityCompat.requestPermissions(this, missing.toArray(new String[0]), REQUEST_PERMISSIONS);
            return;
        }

        // desired 를 "on"으로 바꾸라고 서비스에 전한다. 실제로 측정이 켜지면
        // 서비스가 onTrackingStateChanged(true)로 알려 주고, 그때 화면이 "운행 중"으로 바뀐다.
        Intent intent = new Intent(this, LocationTrackingService.class);
        intent.setAction(LocationTrackingService.ACTION_START);
        ContextCompat.startForegroundService(this, intent);
    }

    // 운행 종료 버튼을 눌렀을 때: 확인 다이얼로그를 먼저 띄운다
    private void confirmEnd() {
        if (!isDriving) return;
        int idx = Math.max(0, DeviceRegistry.registeredIndex(this));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("운행을 종료할까요?")
                .setMessage(BUS_LABELS[idx])
                .setPositiveButton("종료하기", (d, w) -> onEndClicked())
                .setNegativeButton("계속 운행", null)
                .show();
        // 종료하기는 빨강, 계속 운행은 회색 + 큰 글씨
        Button yes = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        yes.setTextColor(COLOR_END_RED);
        yes.setTextSize(18);
        Button no = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        no.setTextColor(Color.parseColor("#6B7076"));
        no.setTextSize(18);
        TextView msg = dialog.findViewById(android.R.id.message);
        if (msg != null) msg.setTextSize(20);
    }

    // "예"를 눌렀을 때 실제로 운행을 종료
    private void onEndClicked() {
        if (!isDriving) return;

        // desired 를 "off"로 바꾸라고 서비스에 전한다. 서비스는 대기 모드로 남아 다음 명령을 기다린다.
        Intent stopIntent = new Intent(this, LocationTrackingService.class);
        stopIntent.setAction(LocationTrackingService.ACTION_STOP);
        startService(stopIntent);
    }

    // 현재 운행 상태에 맞게 화면을 변경
    private void updateStatusUi() {
        if (isDriving) {
            tvStatus.setText("운행 중");
            btnStart.setText("운행 중");
            btnStart.setBackground(roundedRect(COLOR_START_GREEN, 20));

            btnEnd.setEnabled(true);
            btnEnd.setBackground(roundedRect(COLOR_END_RED, 10));
        } else {
            tvStatus.setText("대기 중");
            btnStart.setText("운행 시작");
            btnStart.setBackground(roundedRect(COLOR_START_GREEN, 20));

            btnEnd.setEnabled(false);
            btnEnd.setBackground(roundedRect(COLOR_END_GRAY, 10));
        }
        // 호차는 이 폰에 고정이라 늘 바꿀 수 없다
        spinnerBus.setEnabled(false);
    }

    private GradientDrawable roundedRect(int color, float cornerRadiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(color);
        float radiusPx = cornerRadiusDp * getResources().getDisplayMetrics().density;
        drawable.setCornerRadius(radiusPx);
        return drawable;
    }

    private void updateGpsIcon(boolean isGpsEnabled) {
        ivGps.setColorFilter(isGpsEnabled ? COLOR_GPS_CONNECTED : COLOR_GPS_DISCONNECTED);
    }

    private List<String> missingPermissions() {
        List<String> missing = new ArrayList<>();

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS);
        }

        return missing;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_PERMISSIONS) {
            boolean allGranted = grantResults.length > 0;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    break;
                }
            }

            if (allGranted && pendingStartAfterPermission) {
                pendingStartAfterPermission = false;
                onStartClicked();
            } else {
                pendingStartAfterPermission = false;
                Toast.makeText(this, "위치(및 알림) 권한이 있어야 운행을 시작할 수 있습니다.", Toast.LENGTH_SHORT).show();
            }
        }
    }

    // ===== LocationHelper.LocationUpdateListener (서비스로부터 콜백을 전달받음) =====

    @Override
    public void onLocationUpdated(BusLocationData data) {
        showDriveState(data);
    }

    // 상태 칸에 "대기 / 가는 중 / 복귀 중 / 운행 아님 / 노선 이탈 / 도착"을 보여준다.
    // 시험 주행 때 상태가 제대로 바뀌는지 눈으로 확인할 수 있다.
    private void showDriveState(BusLocationData data) {
        if (!isDriving || data == null || data.stateText == null) return;
        tvStatus.setText(data.stateText);
    }

    // 종료 버튼을 잊어서 자동 종료된 경우
    @Override
    public void onAutoStopRequested() {
        isDriving = false;
        updateStatusUi();
        Toast.makeText(this, "운행 시간이 지나 자동으로 종료했습니다.", Toast.LENGTH_LONG).show();
    }

    @Override
    public void onGpsAvailabilityChanged(boolean isGpsEnabled) {
        updateGpsIcon(isGpsEnabled);
    }

    // 측정이 켜지거나 꺼짐 (기사님 버튼, 관리자 원격 명령, 자동 종료 모두 여기로 온다)
    @Override
    public void onTrackingStateChanged(boolean tracking) {
        if (tvStatus == null) return;
        isDriving = tracking;
        updateStatusUi();
    }
}