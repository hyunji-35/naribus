package com.example.driver;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.ValueEventListener;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/*
 * 관리자 모드 화면.
 *
 * ■ 원격 운행 시작 / 종료
 *   Firebase의 control/{busId}/desired 값만 "on" / "off"로 바꾼다. 이 폰은 측정하지 않는다.
 *   셔틀폰의 대기 서비스가 이 값을 보고 측정을 켜거나 끈다(셔틀폰 화면도 저절로 바뀐다).
 *   그래서 팀원 폰에서 눌러도 팀원 폰 위치가 기록에 섞이지 않는다.
 *   원격 종료는 학생 앱에 남은 위치(bus_locations)도 같이 지운다. 셔틀폰이 꺼져 있어도 화면이 정리된다.
 *
 * ■ 상태 확인
 *   - 등록된 폰: bus_registry/{busId}
 *   - 원격 명령: control/{busId}
 *   - 셔틀폰 상태: status/{busId} (셔틀폰이 1분마다 씀). 마지막 신호가 3분 넘게 없으면 "신호 없음"으로 표시
 *
 * ■ 폰 등록
 *   - 이 폰을 이 호차로 등록: 셔틀폰을 처음 설치할 때, 또는 고장 난 폰을 바꿀 때
 *   - 이 폰 등록 해제: 이 폰을 측정용에서 뺄 때
 */
public class AdminActivity extends AppCompatActivity {

    private static final long STALE_MILLIS = 3 * 60_000L;
    private static final long REFRESH_MILLIS = 10_000L;

    private Spinner spinnerBus;
    private TextView tvRegistry;
    private TextView tvControl;
    private TextView tvDevice;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private DatabaseReference registryRef, controlRef, statusRef;
    private ValueEventListener registryListener, controlListener, statusListener;

    // 마지막으로 받은 값 (10초마다 "몇 분 전" 표시를 다시 그리기 위해 보관)
    private DataSnapshot lastStatus;

    private final SimpleDateFormat timeFmt = new SimpleDateFormat("M/d HH:mm:ss", Locale.KOREA);

    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            renderStatus();
            handler.postDelayed(this, REFRESH_MILLIS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin);
        timeFmt.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));

        spinnerBus = findViewById(R.id.spinnerAdminBus);
        tvRegistry = findViewById(R.id.tvAdminRegistry);
        tvControl = findViewById(R.id.tvAdminDbStatus);
        tvDevice = findViewById(R.id.tvAdminDeviceStatus);

        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, Arrays.asList(DriveActivity.BUS_LABELS));
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerBus.setAdapter(adapter);

        // 이 폰이 등록된 호차, 없으면 마지막으로 쓰던 호차를 기본 선택
        int idx = DeviceRegistry.registeredIndex(this);
        if (idx < 0) {
            SharedPreferences prefs = getSharedPreferences(HomeActivity.PREFS_NAME, MODE_PRIVATE);
            String saved = prefs.getString(HomeActivity.KEY_BUS_ID, null);
            for (int i = 0; saved != null && i < DriveActivity.BUS_IDS.length; i++) {
                if (DriveActivity.BUS_IDS[i].equals(saved)) idx = i;
            }
        }
        if (idx >= 0) spinnerBus.setSelection(idx);

        spinnerBus.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                watchSelectedBus();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        findViewById(R.id.btnAdminStart).setOnClickListener(v -> confirmRemote(true));
        findViewById(R.id.btnAdminEnd).setOnClickListener(v -> confirmRemote(false));
        findViewById(R.id.btnAdminRegister).setOnClickListener(v -> confirmRegister());
        findViewById(R.id.btnAdminUnregister).setOnClickListener(v -> confirmUnregister());
        findViewById(R.id.btnAdminExit).setOnClickListener(v -> confirmExit());
    }

    @Override
    protected void onStart() {
        super.onStart();
        watchSelectedBus();
        handler.post(refresher);
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopWatching();
        handler.removeCallbacks(refresher);
    }

    // ===== Firebase 지켜보기 =====

    private void watchSelectedBus() {
        stopWatching();
        String busId = DriveActivity.BUS_IDS[selectedIndex()];
        final String me = DeviceRegistry.deviceId(this);
        lastStatus = null;

        registryRef = DeviceRegistry.registryRef(busId);
        registryListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot s) {
                String owner = s.child("deviceId").getValue(String.class);
                String device = s.child("device").getValue(String.class);
                if (owner == null) {
                    tvRegistry.setText("등록된 폰: 없음");
                } else {
                    tvRegistry.setText("등록된 폰: " + (device != null ? device : "?")
                            + " (" + shortOf(owner) + ")" + (owner.equals(me) ? " · 이 폰" : ""));
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError e) {
                tvRegistry.setText("등록된 폰: 확인 실패");
            }
        };
        registryRef.addValueEventListener(registryListener);

        controlRef = DeviceRegistry.controlRef(busId);
        controlListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot s) {
                String desired = s.child("desired").getValue(String.class);
                String by = s.child("desiredBy").getValue(String.class);
                Long at = s.child("desiredAt").getValue(Long.class);
                String what = DeviceRegistry.DESIRED_ON.equals(desired) ? "운행 시작"
                        : DeviceRegistry.DESIRED_OFF.equals(desired) ? "운행 종료" : "없음";
                StringBuilder sb = new StringBuilder("원격 명령: ").append(what);
                if (by != null) sb.append(" (").append(whoLabel(by));
                if (at != null) sb.append(by != null ? ", " : " (").append(timeFmt.format(new Date(at)));
                if (by != null || at != null) sb.append(")");
                tvControl.setText(sb.toString());
            }

            @Override
            public void onCancelled(@NonNull DatabaseError e) {
                tvControl.setText("원격 명령: 확인 실패");
            }
        };
        controlRef.addValueEventListener(controlListener);

        statusRef = DeviceRegistry.statusRef(busId);
        statusListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot s) {
                lastStatus = s;
                renderStatus();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError e) {
                tvDevice.setText("셔틀폰 상태: 확인 실패");
            }
        };
        statusRef.addValueEventListener(statusListener);
    }

    private void stopWatching() {
        if (registryRef != null && registryListener != null) registryRef.removeEventListener(registryListener);
        if (controlRef != null && controlListener != null) controlRef.removeEventListener(controlListener);
        if (statusRef != null && statusListener != null) statusRef.removeEventListener(statusListener);
        registryRef = controlRef = statusRef = null;
        registryListener = controlListener = statusListener = null;
    }

    /** 셔틀폰 상태 한 줄: "측정 중 · 가는 중 · 마지막 신호 1분 전 · 배터리 82% 충전 중" */
    private void renderStatus() {
        if (tvDevice == null) return;
        DataSnapshot s = lastStatus;
        if (s == null || !s.exists()) {
            tvDevice.setText("셔틀폰 상태: 기록 없음");
            return;
        }
        String mode = s.child("mode").getValue(String.class);
        String stateText = s.child("stateText").getValue(String.class);
        Long lastSeen = s.child("lastSeen").getValue(Long.class);
        Long battery = s.child("battery").getValue(Long.class);
        Boolean charging = s.child("charging").getValue(Boolean.class);

        StringBuilder sb = new StringBuilder("셔틀폰 상태: ");
        boolean stale = lastSeen == null || System.currentTimeMillis() - lastSeen > STALE_MILLIS;
        if ("stopped".equals(mode)) {
            sb.append("앱 꺼짐");
        } else if (stale) {
            sb.append("신호 없음 (폰이 꺼졌거나 앱이 죽었을 수 있음)");
        } else if ("measuring".equals(mode)) {
            sb.append("측정 중");
            if (stateText != null) sb.append(" · ").append(stateText);
        } else {
            sb.append("대기 중");
        }
        if (lastSeen != null) sb.append("\n마지막 신호: ").append(agoText(lastSeen));
        if (battery != null) {
            sb.append(" · 배터리 ").append(battery).append("%");
            if (charging != null) sb.append(charging ? " 충전 중" : " 충전 안 됨");
        }
        tvDevice.setText(sb.toString());
    }

    // ===== 원격 시작 / 종료 =====

    private void confirmRemote(final boolean on) {
        final int idx = selectedIndex();
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(on ? "원격으로 운행을 시작할까요?" : "원격으로 운행을 종료할까요?")
                .setMessage(DriveActivity.BUS_LABELS[idx] + (on
                        ? "에 등록된 셔틀폰이 측정을 시작합니다."
                        : "에 등록된 셔틀폰이 측정을 멈추고, 학생 앱의 위치 표시도 지웁니다."))
                .setPositiveButton(on ? "시작" : "종료", (d, w) -> sendRemote(idx, on))
                .setNegativeButton("취소", null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(Color.parseColor(on ? "#2ECC71" : "#E15B5B"));
    }

    private void sendRemote(int idx, boolean on) {
        String busId = DriveActivity.BUS_IDS[idx];
        DeviceRegistry.setDesired(busId, on, "admin");
        if (!on) {
            // 셔틀폰이 꺼져 있어도 학생 앱에 "운행 중"이 남지 않도록 직접 정리
            new LocationHelper(getApplicationContext(), null)
                    .markBusStopped(busId, DriveActivity.DIRECTIONS[idx]);
        }
        Toast.makeText(this, DriveActivity.BUS_LABELS[idx] + (on ? " 원격 시작" : " 원격 종료")
                + " 명령을 보냈어요. 셔틀폰 상태에서 적용됐는지 확인하세요.", Toast.LENGTH_LONG).show();
    }

    // ===== 폰 등록 =====

    private void confirmRegister() {
        final int idx = selectedIndex();
        int mine = DeviceRegistry.registeredIndex(this);
        String msg = mine >= 0 && mine != idx
                ? "이 폰은 지금 " + DriveActivity.BUS_LABELS[mine] + "로 등록돼 있어요. "
                + DriveActivity.BUS_LABELS[idx] + "로 바꿀까요?"
                : "이 폰을 " + DriveActivity.BUS_LABELS[idx] + "의 측정용 폰으로 등록할까요?\n"
                + "셔틀버스에 둘 폰에서만 하세요.";
        new AlertDialog.Builder(this)
                .setTitle("이 폰 등록")
                .setMessage(msg)
                .setPositiveButton("등록", (d, w) -> RegistrationFlow.start(this, idx, () -> {
                    // 등록 호차가 바뀌었을 수 있으니 서비스를 다시 띄운다
                    Intent stop = new Intent(this, LocationTrackingService.class);
                    stop.setAction(LocationTrackingService.ACTION_SHUTDOWN);
                    startService(stop);
                }))
                .setNegativeButton("취소", null)
                .show();
    }

    private void confirmUnregister() {
        final int mine = DeviceRegistry.registeredIndex(this);
        if (mine < 0) {
            Toast.makeText(this, "이 폰은 등록돼 있지 않아요.", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("이 폰 등록을 해제할까요?")
                .setMessage("이 폰은 " + DriveActivity.BUS_LABELS[mine]
                        + " 측정용에서 빠지고, 측정과 대기 서비스가 꺼집니다.")
                .setPositiveButton("해제", (d, w) -> {
                    DeviceRegistry.unregister(this);
                    Intent stop = new Intent(this, LocationTrackingService.class);
                    stop.setAction(LocationTrackingService.ACTION_SHUTDOWN);
                    startService(stop);
                    Toast.makeText(this, "등록을 해제했어요.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    // ===== 나가기 =====

    private void confirmExit() {
        new AlertDialog.Builder(this)
                .setTitle("관리자 모드에서 나갈까요?")
                .setMessage("이전 화면으로 돌아갑니다.")
                .setPositiveButton("나가기", (d, w) -> {
                    if (DeviceRegistry.isRegistered(this)) {
                        Intent drive = new Intent(this, DriveActivity.class);
                        drive.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                        startActivity(drive);
                    }
                    finish();
                })
                .setNegativeButton("취소", null)
                .show();
    }

    // ===== 유틸 =====

    private int selectedIndex() {
        int idx = spinnerBus.getSelectedItemPosition();
        return idx < 0 ? 0 : idx;
    }

    private static String shortOf(String id) {
        return id.substring(0, Math.min(8, id.length()));
    }

    private static String whoLabel(String by) {
        switch (by) {
            case "admin": return "관리자";
            case "driver": return "기사님 버튼";
            case "auto_stop": return "23:20 자동 종료";
            default: return by;
        }
    }

    private static String agoText(long millis) {
        long sec = Math.max(0, (System.currentTimeMillis() - millis) / 1000);
        if (sec < 60) return sec + "초 전";
        if (sec < 3600) return (sec / 60) + "분 전";
        if (sec < 86400) return (sec / 3600) + "시간 전";
        return (sec / 86400) + "일 전";
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
