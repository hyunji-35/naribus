package com.example.driver;

import android.util.Log;

import com.example.driver.eta.Fix;
import com.example.driver.eta.LogBuffer;
import com.example.driver.eta.TripTracker;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.ServerValue;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/*
 * 운행 기록을 Realtime Database에 쌓는다. 실시간 위치(bus_locations)와 달리 지우지 않는다.
 * 나중에 이 기록으로 기준 시간표를 만들고, 경로선 좌표를 고치고, 계산 방법을 비교한다.
 *
 * 저장 구조 (날짜는 한국 시간)
 *   logs/{yyyyMMdd}/{busId}/points/{HHmmss_기기}  위치 1분 묶음 {v, t0, n, p, e, rx, dev}
 *       v  = 형식 버전          t0 = 묶음의 기준 시각 (UTC 밀리초)     n = 점 개수
 *       p  = 위치 줄들 (LogBuffer.POINT_FORMAT)
 *       e  = 그 사이에 내보낸 ETA 줄들 (LogBuffer.ETA_FORMAT). 없으면 생략
 *       rx = DB가 받은 시각. t0와 비교하면 전송이 얼마나 늦었는지 알 수 있다
 *       dev = 보낸 폰의 짧은 번호(8글자). 만일 두 폰이 같은 호차로 기록해도 섞이거나 덮어쓰지 않도록
 *             묶음 이름 끝과 모든 기록(events, trips, sessions)에 붙인다
 *   logs/{yyyyMMdd}/{busId}/events/{자동 키}  상태 전환, 노선 이탈, 앱 시작·종료 등
 *   logs/{yyyyMMdd}/{busId}/trips/{운행 번호}  운행 한 번의 요약 (시작·도착 시각, 이탈 여부 등)
 *   logs/{yyyyMMdd}/{busId}/sessions/{자동 키} 운행 시작 버튼을 누를 때의 앱·기기·설정 정보
 *
 * 인터넷이 끊겨도 쓰기는 폰에 쌓였다가 연결되면 전송된다(DriverApplication에서 켠 기능).
 */
public class TrackLogger {

    private static final String TAG = "TrackLogger";

    private final DatabaseReference logsRef;
    private final String busId;
    private final String deviceShortId;
    private final LogBuffer buffer = new LogBuffer();
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("yyyyMMdd", Locale.US);
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HHmmss", Locale.US);
    private boolean warnedWriteFailure = false;

    public TrackLogger(DatabaseReference logsRef, String busId, String deviceShortId) {
        this.logsRef = logsRef;
        this.busId = busId;
        this.deviceShortId = deviceShortId;
        TimeZone kst = TimeZone.getTimeZone("Asia/Seoul");
        dateFmt.setTimeZone(kst);
        timeFmt.setTimeZone(kst);
    }

    /** 위치 한 점. 묶음이 flushSec만큼 차면 저장한다. */
    public void addPoint(Fix f, TripTracker.Snapshot s, double flushSec) {
        if (buffer.shouldFlush(f.tMillis, flushSec)) {
            flush();
        }
        buffer.addPoint(f, s);
    }

    /** 내보낸 ETA 한 건. 위치 묶음에 함께 저장된다. */
    public void addEta(long tMillis, String tripKey, boolean outbound, String route, int seg,
                       double elapsedSec, boolean standing, double progressM, int etaSeconds) {
        buffer.addEta(tMillis, tripKey, outbound, route, seg, elapsedSec, standing, progressM, etaSeconds);
    }

    /** 쌓인 묶음을 지금 저장한다. */
    public void flush() {
        LogBuffer.Batch b = buffer.drain();
        if (b == null) return;
        Map<String, Object> m = new HashMap<>();
        m.put("v", LogBuffer.FORMAT_VERSION);
        m.put("t0", b.t0);
        m.put("n", b.pointCount);
        m.put("p", b.points);
        if (b.etas != null) m.put("e", b.etas);
        m.put("rx", ServerValue.TIMESTAMP);
        m.put("dev", deviceShortId);
        Date d = new Date(b.t0);
        write(dayRef(b.t0).child("points").child(timeFmt.format(d) + "_" + deviceShortId), m);
    }

    /** 상태 전환 등 TripTracker가 알려 준 일 */
    public void logEvent(TripTracker.Event e) {
        Map<String, Object> m = new HashMap<>(e.toMap());
        m.put("rx", ServerValue.TIMESTAMP);
        m.put("dev", deviceShortId);
        write(dayRef(e.tMillis).child("events").push(), m);
    }

    /** 앱에서 생긴 일 (시작, 종료, 설정 적용 등) */
    public void logAppEvent(String type, long tMillis, Map<String, Object> extra) {
        Map<String, Object> m = new HashMap<>();
        if (extra != null) m.putAll(extra);
        m.put("type", type);
        m.put("t", tMillis);
        m.put("rx", ServerValue.TIMESTAMP);
        m.put("dev", deviceShortId);
        write(dayRef(tMillis).child("events").push(), m);
    }

    /** 운행 한 번의 요약. 시작·도착·종료 때마다 같은 자리에 덮어쓴다. */
    public void logTrip(TripTracker.Trip trip) {
        Map<String, Object> m = new HashMap<>(trip.toMap());
        m.put("rx", ServerValue.TIMESTAMP);
        m.put("dev", deviceShortId);
        write(dayRef(trip.confirmMillis).child("trips").child(trip.id), m);
    }

    /** 운행 시작 버튼을 누를 때의 앱·기기·설정 정보 */
    public void logSession(long tMillis, Map<String, Object> info) {
        Map<String, Object> m = new HashMap<>(info);
        m.put("t", tMillis);
        m.put("pointFormat", LogBuffer.POINT_FORMAT);
        m.put("etaFormat", LogBuffer.ETA_FORMAT);
        m.put("rx", ServerValue.TIMESTAMP);
        m.put("dev", deviceShortId);
        write(dayRef(tMillis).child("sessions").push(), m);
    }

    private DatabaseReference dayRef(long tMillis) {
        return logsRef.child(dateFmt.format(new Date(tMillis))).child(busId);
    }

    private void write(DatabaseReference ref, Map<String, Object> value) {
        ref.setValue(value).addOnFailureListener(e -> {
            // 가장 흔한 원인: DB 규칙이 logs 쓰기를 막고 있음
            if (!warnedWriteFailure) {
                warnedWriteFailure = true;
                Log.e(TAG, "기록 저장 실패. Realtime Database 규칙에서 logs 쓰기가 허용돼 있는지 확인: "
                        + e.getMessage(), e);
            }
        });
    }
}
