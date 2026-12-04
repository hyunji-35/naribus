package com.example.driver;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;

import com.example.driver.eta.EtaConfig;
import com.example.driver.eta.EtaModel;
import com.example.driver.eta.Fix;
import com.example.driver.eta.RouteCatalog;
import com.example.driver.eta.RouteLeg;
import com.example.driver.eta.SegmentCatalog;
import com.example.driver.eta.TripRecord;
import com.example.driver.eta.TripTracker;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/*
 * 기사님 앱에서 GPS 위치를 받아 (1) 운행 상태를 판정하고 (2) ETA를 계산하고
 * (3) 실시간 위치를 내보내고 (4) 기록을 쌓고 (5) 끝난 운행의 토막 시간을 과거 기록으로 저장하는 곳.
 *
 * 계산 자체는 eta 패키지의 클래스들이 한다. 이 클래스는 안드로이드·Firebase와 그 사이를 잇는다.
 *   TripTracker      위치 → 운행 상태(대기/가는 중/복귀 중/운행 아님), 경로, 지금 토막, 도착, 끝난 이동의 토막 시간
 *   EtaModel         과거 기록 + 지금 토막 → 남은 시간 (토막 방식. 셔틀_ETA_전체 노트북의 최종 방법)
 *   EtaHistoryStore  과거 기록 읽기·저장 (앱에 든 기본 기록 + eta_history/...)
 *   TrackLogger      기록 저장 (logs/...)
 *
 * 측정 → 배움 → 다음 ETA
 *   운행이 끝나면 TripTracker가 토막마다 걸린 시간을 TripRecord로 내보낸다.
 *   그 기록을 바로 EtaModel에 넣고 DB에 저장한다. 다른 호차 폰도 DB에서 받아 간다.
 *   가는 길은 이전 날짜 기록만, 오는 길은 같은 날 먼저 끝난 기록까지 쓴다 (노트북에서 채택한 규칙).
 *
 * 기사님은 버튼을 하루에 두 번만 누른다(출근 때 시작, 퇴근 때 종료).
 * 그 사이에 버스가 학교를 떠나고 돌아오는 것은 위치로 자동 판정한다.
 *
 * 실시간 위치의 저장 경로는 그대로다: bus_locations/{direction}/{busLabel}
 *   예) bus_locations/왕십리역 방면/왕십리역 1호차
 */
public class LocationHelper {

    private static final String TAG = "LocationHelper";

    public interface LocationUpdateListener {
        void onLocationUpdated(BusLocationData data);
        void onGpsAvailabilityChanged(boolean isGpsEnabled);
        /** 종료 버튼을 잊은 채 자동 종료 시각이 됐을 때 */
        void onAutoStopRequested();
        /** 측정이 켜지거나 꺼졌을 때 (원격 명령 포함). 서비스가 화면에 알려 줄 때 쓴다 */
        void onTrackingStateChanged(boolean tracking);
    }

    // 위치를 받는 주기(ms)
    private static final long LOCATION_INTERVAL_MILLIS = 2000L;
    private static final long LOCATION_MIN_INTERVAL_MILLIS = 1000L;
    // 이 시간(ms) 안에 쓸 만한 위치를 못 받으면 "GPS 연결 끊김"으로 본다
    private static final long STALE_FIX_THRESHOLD_MILLIS = 15_000L;
    // GPS 연결 상태와 자동 종료 시각을 다시 확인하는 간격(ms)
    private static final long STALE_CHECK_INTERVAL_MILLIS = 5_000L;
    // 설정값을 읽어 오는 DB 경로
    private static final String CONFIG_PATH = "eta_config";
    // ETA 계산 방법 이름 (기록·실시간 위치에 남는다)
    static final String METHOD = "segment";

    private final Context appContext;
    private final FusedLocationProviderClient fusedLocationClient;
    private final LocationManager locationManager;
    private final LocationUpdateListener listener;
    private final DatabaseReference busLocationsRef;
    private final DatabaseReference logsRef;
    private final DatabaseReference configRef;
    private final DatabaseReference etaHistoryRef;
    private LocationCallback locationCallback;

    private String currentBusId = "";
    private String currentLineId = "";
    private String currentDirection = "";
    private boolean tracking = false;

    private EtaConfig config;
    private RouteCatalog.Line line;
    private RouteLeg leg;
    private TripTracker tracker;
    private EtaModel model;
    private EtaHistoryStore history;
    private TrackLogger logger;

    // 마지막으로 쓸 만한 위치를 받은 때 (부팅 뒤 흐른 시간 기준)
    private long lastUsedFixElapsedMillis = 0;
    // 마지막으로 ETA를 기록한 때 (가는 길 / 오는 길)
    private long lastEtaLogMonoMillis = 0;
    private long lastBackEtaLogMonoMillis = 0;
    // 자동 종료할 시각 (폰 시계 기준, UTC 밀리초)
    private long autoStopAtMillis = Long.MAX_VALUE;
    private long trackingStartedAtMillis = 0;

    private Handler staleCheckHandler;
    private Runnable staleCheckRunnable;

    private static final TimeZone KST = TimeZone.getTimeZone("Asia/Seoul");
    private final SimpleDateFormat updatedAtFormat =
            new SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.KOREA);

    public LocationHelper(Context context, LocationUpdateListener listener) {
        this.appContext = context.getApplicationContext();
        this.fusedLocationClient = LocationServices.getFusedLocationProviderClient(context);
        this.locationManager = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        this.listener = listener;
        FirebaseDatabase db = FirebaseDatabase.getInstance();
        this.busLocationsRef = db.getReference("bus_locations");
        this.logsRef = db.getReference("logs");
        this.configRef = db.getReference(CONFIG_PATH);
        this.etaHistoryRef = db.getReference(EtaHistoryStore.PATH);
        this.updatedAtFormat.setTimeZone(KST);
    }

    // GPS 연결 상태:
    // 1) GPS 자체가 꺼져 있으면 false
    // 2) 아직 위치를 한 번도 못 받았으면 켜져 있는지만 본다
    // 3) 받아 본 적이 있으면, 마지막으로 쓸 만한 위치를 받은 지 15초가 안 지났는지 본다
    public boolean isGpsEnabled() {
        if (locationManager == null || !locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            return false;
        }
        if (lastUsedFixElapsedMillis == 0) {
            return true;
        }
        return SystemClock.elapsedRealtime() - lastUsedFixElapsedMillis < STALE_FIX_THRESHOLD_MILLIS;
    }

    @SuppressLint("MissingPermission")
    public void startTracking(String busId, String lineId, String direction) {
        if (tracking) {
            stopTracking();
        }
        this.currentBusId = busId;
        this.currentLineId = lineId;
        this.currentDirection = direction;
        this.tracking = true;
        this.lastUsedFixElapsedMillis = 0;
        this.lastEtaLogMonoMillis = 0;
        this.lastBackEtaLogMonoMillis = 0;

        // 이 버스가 달리는 노선의 경로선 묶음. 아직 등록되지 않은 노선이면 null이고,
        // 그때는 위치 전송과 기록만 한다(좌표를 모으는 데는 쓸 수 있다).
        this.config = new EtaConfig();
        this.line = RouteCatalog.lineFor(lineId);
        this.leg = line == null ? null : line.defaultOutbound();
        this.tracker = new TripTracker(config, line, busId);
        this.logger = new TrackLogger(logsRef, busId, DeviceRegistry.shortId(appContext));

        // 과거 기록: 앱에 든 기본 기록 + DB의 최근 기록 (+ 운행할 때마다 쌓이는 기록)
        if (history != null) history.stop();
        this.model = new EtaModel(config, todayKey(System.currentTimeMillis()));
        this.history = new EtaHistoryStore(appContext, etaHistoryRef, model);
        if (line != null) history.start(config.historyDays);

        long now = System.currentTimeMillis();
        this.trackingStartedAtMillis = now;
        this.autoStopAtMillis = nextOccurrenceMillis(now, config.autoStopHHmm);
        logger.logSession(now, sessionInfo());
        loadConfigFromDb();

        LocationRequest request = new LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY, LOCATION_INTERVAL_MILLIS)
                .setMinUpdateIntervalMillis(LOCATION_MIN_INTERVAL_MILLIS)
                .setMinUpdateDistanceMeters(0f)
                .build();

        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(@NonNull LocationResult result) {
                // 한 번에 여러 점이 묶여 올 수 있으므로 시간 순서대로 모두 처리한다
                for (Location location : result.getLocations()) {
                    if (location != null) {
                        handleLocation(location);
                    }
                }
            }
        };

        fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper());

        // 위치가 아예 안 들어오는 상황도 알아채고, 자동 종료 시각도 확인한다
        staleCheckHandler = new Handler(Looper.getMainLooper());
        staleCheckRunnable = new Runnable() {
            @Override
            public void run() {
                if (!tracking) return;
                if (listener != null) {
                    listener.onGpsAvailabilityChanged(isGpsEnabled());
                }
                if (System.currentTimeMillis() >= autoStopAtMillis) {
                    Log.i(TAG, "자동 종료 시각이 되어 운행을 끝낸다");
                    if (logger != null) {
                        logger.logAppEvent("auto_stop", System.currentTimeMillis(), null);
                    }
                    if (listener != null) {
                        listener.onAutoStopRequested();
                    }
                    return;
                }
                staleCheckHandler.postDelayed(this, STALE_CHECK_INTERVAL_MILLIS);
            }
        };
        staleCheckHandler.postDelayed(staleCheckRunnable, STALE_CHECK_INTERVAL_MILLIS);
    }

    /** 위치 한 점 처리: 상태 판정 → 기록 → ETA → 실시간 위치 내보내기 */
    private void handleLocation(Location location) {
        if (!tracking) return;

        Fix fix = toFix(location);
        TripTracker.Snapshot snap = tracker.update(fix);

        // 기록에는 걸러진 점도 그대로 남긴다 (나중에 기준을 바꿔 다시 계산할 수 있도록)
        logger.addPoint(fix, snap, config.logFlushSec);
        boolean tripStarted = false;
        for (TripTracker.Event e : snap.events) {
            logger.logEvent(e);
            if ("trip_start".equals(e.type)) tripStarted = true;
        }
        if (snap.tripChanged != null) {
            logger.logTrip(snap.tripChanged);
        }

        // 끝난 이동의 토막 시간: 바로 계산에 넣고 DB에 저장한다 (다음 ETA부터 반영)
        for (TripRecord r : snap.learned) {
            if (model.add(r)) history.save(r);
        }

        if (!snap.used) {
            // 정확도가 나쁘거나 튄 점: 계산과 화면에는 쓰지 않는다
            if (listener != null) {
                listener.onGpsAvailabilityChanged(isGpsEnabled());
            }
            return;
        }
        lastUsedFixElapsedMillis = SystemClock.elapsedRealtime();
        if (tripStarted) {
            lastEtaLogMonoMillis = 0;
        }

        // 왕십리역 ETA: "가는 중"이고 노선 이탈이 아닐 때
        Integer etaSeconds = null;
        if (snap.state == TripTracker.State.OUTBOUND && !snap.offRoute && snap.segIndex >= 0) {
            etaSeconds = snap.arrived ? 0 : (int) Math.round(model.eta(snap.legId, true, snap.bus,
                    snap.startMin, snap.segIndex, snap.segElapsedSec, snap.standing));
            if (!snap.arrived
                    && fix.monoMillis - lastEtaLogMonoMillis >= config.etaLogSec * 1000) {
                lastEtaLogMonoMillis = fix.monoMillis;
                logger.addEta(fix.tMillis, snap.tripKey, true, snap.legId, snap.segIndex,
                        snap.segElapsedSec, snap.standing, snap.progressM, etaSeconds);
            }
        }

        // 학교 도착 ETA: 역을 떠나 학교에 도착할 때까지
        Integer backEtaSeconds = null;
        if (snap.backActive && snap.backSegIndex >= 0) {
            backEtaSeconds = (int) Math.round(model.eta(snap.backLegId, false, snap.bus,
                    snap.backStartMin, snap.backSegIndex, snap.backSegElapsedSec, snap.standing));
            if (fix.monoMillis - lastBackEtaLogMonoMillis >= config.etaLogSec * 1000) {
                lastBackEtaLogMonoMillis = fix.monoMillis;
                logger.addEta(fix.tMillis, snap.tripKey, false, snap.backLegId, snap.backSegIndex,
                        snap.backSegElapsedSec, snap.standing, snap.backProgressM, backEtaSeconds);
            }
        }

        BusLocationData data = buildData(fix, snap, etaSeconds, backEtaSeconds);

        if (listener != null) {
            listener.onLocationUpdated(data);
            listener.onGpsAvailabilityChanged(isGpsEnabled());
        }

        if (!currentBusId.isEmpty() && !currentDirection.isEmpty()) {
            final String busLabel = busLabelFor(currentBusId);
            busLocationsRef.child(currentDirection).child(busLabel).setValue(data)
                    .addOnFailureListener(e ->
                            Log.e(TAG, "Firebase 쓰기 실패 (" + currentDirection + "/" + busLabel + "): "
                                    + e.getMessage(), e));
        }
    }

    private Fix toFix(Location location) {
        double accuracy = location.hasAccuracy() ? location.getAccuracy() : Double.NaN;
        double speed = location.hasSpeed() ? location.getSpeed() : Double.NaN;
        double speedAccuracy = (Build.VERSION.SDK_INT >= 26 && location.hasSpeedAccuracy())
                ? location.getSpeedAccuracyMetersPerSecond() : Double.NaN;
        double bearing = location.hasBearing() ? location.getBearing() : Double.NaN;
        return new Fix(
                location.getTime(),                               // GPS가 준 측정 시각
                location.getElapsedRealtimeNanos() / 1_000_000L,  // 경과 시간 계산용
                System.currentTimeMillis(),                       // 폰 시계 (GPS 시각과 비교용)
                location.getLatitude(), location.getLongitude(),
                accuracy, speed, speedAccuracy, bearing);
    }

    private BusLocationData buildData(Fix fix, TripTracker.Snapshot snap, Integer etaSeconds, Integer backEtaSeconds) {
        BusLocationData d = new BusLocationData();
        d.busId = currentBusId;
        d.lineId = currentLineId;
        d.direction = currentDirection;
        d.latitude = snap.lat;
        d.longitude = snap.lon;
        d.timestampMillis = fix.tMillis;
        d.updatedAt = updatedAtFormat.format(new Date(fix.tMillis));
        d.currentSpeedKmh = fix.hasSpeed() ? Math.round(fix.speedMps * 3.6 * 10) / 10.0 : 0;
        d.isDriving = "운행 중";

        if (leg == null) {
            d.state = "unregistered";
            d.stateText = "노선 미등록";
            return d;
        }

        d.state = snap.state.code;
        d.stateText = snap.state.label;
        d.legId = snap.legId;
        RouteLeg l = RouteCatalog.legById(snap.legId);
        d.routeLengthMeters = Math.round((l == null ? leg : l).lengthM() * 10) / 10.0;

        if (snap.state == TripTracker.State.OUTBOUND) {
            d.tripId = snap.tripId;
            d.targetStop = leg.endStopName;
            d.progressMeters = Math.round(snap.progressM * 10) / 10.0;
            d.offRoute = snap.offRoute;
            d.arrived = snap.arrived;
            d.segment = segmentName(snap.legId, snap.segIndex);
            if (snap.offRoute) {
                d.stateText = "노선 이탈";
            } else if (snap.arrived) {
                d.stateText = "도착";
            }
        }

        if (etaSeconds != null) {
            // 곧 도착 (가는 길): 마지막 정차 토막을 지났을 때 (노트북 6-2: 맞음 100%)
            boolean soon = !snap.arrived && snap.soon;
            d.etaSeconds = etaSeconds;
            d.soon = soon;
            d.arrivalAtMillis = fix.tMillis + etaSeconds * 1000L;
            d.etaMethod = METHOD;
            if (snap.arrived) {
                d.etaMinutes = 0;
                d.etaText = "도착";
            } else if (soon) {
                d.etaMinutes = 0;
                d.etaText = "곧 도착";
            } else {
                int min = Math.max(1, (int) Math.ceil(etaSeconds / 60.0));
                d.etaMinutes = min;
                d.etaText = min + "분";
            }
        }

        if (snap.backActive) {
            d.returnTargetStop = "한양여대";
            d.returnLegId = snap.backLegId;
            if (!Double.isNaN(snap.backProgressM)) {
                d.returnProgressMeters = Math.round(snap.backProgressM * 10) / 10.0;
            }
            SegmentCatalog.RouteSegments backSegs = SegmentCatalog.forRoute(snap.backLegId);
            if (backSegs != null) {
                // 진행거리는 학교 구역(150m)에 들어오면 멈추므로, 게이지 끝은 토막 끝(실제로 찍히는 가장 먼 진행거리)
                d.returnRouteLengthMeters = backSegs.endM;
            }
            d.returnOffRoute = snap.backOffRoute;
            if (snap.backOffRoute && snap.state != TripTracker.State.OUTBOUND) {
                d.stateText = "복귀 중 · 노선 밖 정차";
            }
            if (backEtaSeconds != null) {
                // 곧 도착 (오는 길): ETA 60초 이하 (노트북 6-2: 맞음 97%)
                boolean soon = backEtaSeconds <= config.soonSec;
                d.returnEtaSeconds = backEtaSeconds;
                d.returnArrivalAtMillis = fix.tMillis + backEtaSeconds * 1000L;
                d.returnEtaMinutes = soon ? 0 : (int) Math.ceil(backEtaSeconds / 60.0);
                d.returnEtaText = soon ? "곧 도착" : d.returnEtaMinutes + "분";
            }
        }
        return d;
    }

    private static String segmentName(String routeId, int j) {
        SegmentCatalog.RouteSegments segs = SegmentCatalog.forRoute(routeId);
        if (segs == null || j < 0 || j >= segs.size()) return null;
        return segs.names[j];
    }

    /** 한국 시간 날짜 yyyyMMdd (숫자) */
    private static int todayKey(long tMillis) {
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMdd", Locale.US);
        f.setTimeZone(KST);
        return Integer.parseInt(f.format(new Date(tMillis)));
    }

    public void stopTracking() {
        if (!tracking) return;
        tracking = false;

        if (locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback);
            locationCallback = null;
        }
        if (staleCheckHandler != null && staleCheckRunnable != null) {
            staleCheckHandler.removeCallbacks(staleCheckRunnable);
        }
        staleCheckHandler = null;
        staleCheckRunnable = null;

        // 진행 중인 운행이 있으면 닫고, 남은 기록을 모두 저장한다
        long now = System.currentTimeMillis();
        if (tracker != null && logger != null) {
            TripTracker.Snapshot snap = tracker.stop(now);
            for (TripTracker.Event e : snap.events) {
                logger.logEvent(e);
            }
            if (snap.tripChanged != null) {
                logger.logTrip(snap.tripChanged);
            }
            // 종료 순간에 끝난 오는 길(학교 구역 안에서 이미 선 경우)도 과거 기록으로 저장한다
            for (TripRecord r : snap.learned) {
                if (model != null && model.add(r) && history != null) history.save(r);
            }
            logger.logAppEvent("service_stop", now, null);
            logger.flush();
        }
        if (history != null) {
            history.stop();
        }

        // 실시간 위치 노드를 지워서 학생 화면에 마지막 위치가 남지 않게 한다
        markBusStopped(currentBusId, currentDirection);
    }

    // 운행 종료 시 이 버스의 실시간 위치 노드를 통째로 지운다.
    // (같은 방면의 다른 호차 데이터는 건드리지 않는다)
    public void markBusStopped(String busId, String direction) {
        if (busId != null && !busId.isEmpty() && direction != null && !direction.isEmpty()) {
            busLocationsRef.child(direction).child(busLabelFor(busId)).removeValue();
        }
    }

    // busId -> "왕십리역 1호차" 같은 한글 라벨 (Realtime Database 하위 노드 키)
    private String busLabelFor(String busId) {
        switch (busId) {
            case "wangsimni_bus_1": return "왕십리역 1호차";
            case "wangsimni_bus_2": return "왕십리역 2호차";
            case "hanyang_bus_1":   return "한양대역 1호차";
            case "hanyang_bus_2":   return "한양대역 2호차";
            default: return busId;
        }
    }

    /** DB의 eta_config를 한 번 읽어 설정값을 덮어쓴다. 없거나 못 읽으면 앱에 든 초기값을 쓴다. */
    private void loadConfigFromDb() {
        final EtaConfig target = config;
        final TrackLogger targetLogger = logger;
        configRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (target != config) return; // 그 사이에 다시 시작했으면 무시
                Object raw = snapshot.getValue();
                if (!(raw instanceof Map)) return;
                Map<String, Object> values = new HashMap<>();
                for (Map.Entry<?, ?> e : ((Map<?, ?>) raw).entrySet()) {
                    values.put(String.valueOf(e.getKey()), e.getValue());
                }
                int changed = target.applyOverrides(values);
                if (changed > 0) {
                    autoStopAtMillis = nextOccurrenceMillis(trackingStartedAtMillis, target.autoStopHHmm);
                    Map<String, Object> info = new HashMap<>();
                    info.put("config", target.toMap());
                    targetLogger.logAppEvent("config_applied", System.currentTimeMillis(), info);
                    Log.i(TAG, "DB 설정값 적용: " + changed + "개 (version " + target.version + ")");
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.w(TAG, "설정값을 읽지 못해 초기값을 쓴다: " + error.getMessage());
            }
        });
    }

    /** 기록에 남길 앱·기기·설정 정보 */
    private Map<String, Object> sessionInfo() {
        Map<String, Object> m = new HashMap<>();
        m.put("busId", currentBusId);
        m.put("lineId", currentLineId);
        m.put("direction", currentDirection);
        m.put("legId", leg == null ? "none" : leg.legId);
        m.put("routeVersion", leg == null ? "none" : leg.version);
        m.put("config", config.toMap());
        m.put("intervalMillis", LOCATION_INTERVAL_MILLIS);
        m.put("etaMethod", METHOD);
        m.put("device", Build.MANUFACTURER + " " + Build.MODEL);
        m.put("deviceId", DeviceRegistry.deviceId(appContext));
        m.put("sdk", Build.VERSION.SDK_INT);
        try {
            PackageInfo info = appContext.getPackageManager().getPackageInfo(appContext.getPackageName(), 0);
            m.put("appVersion", String.valueOf(info.versionName));
        } catch (Exception e) {
            m.put("appVersion", "unknown");
        }
        return m;
    }

    /** fromMillis 뒤에 처음 오는 한국 시간 HH:mm의 시각. 예) 2320 → 다음 23:20 */
    private static long nextOccurrenceMillis(long fromMillis, int hhmm) {
        Calendar c = Calendar.getInstance(KST);
        c.setTimeInMillis(fromMillis);
        c.set(Calendar.HOUR_OF_DAY, Math.max(0, Math.min(23, hhmm / 100)));
        c.set(Calendar.MINUTE, Math.max(0, Math.min(59, hhmm % 100)));
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= fromMillis) {
            c.add(Calendar.DAY_OF_MONTH, 1);
        }
        return c.getTimeInMillis();
    }
}
