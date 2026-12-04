package com.example.driver.eta;

import java.util.Locale;

/**
 * 위치 기록을 1분치씩 묶는 버퍼. 안드로이드에 의존하지 않는다.
 *
 * 점 하나 = 글자 한 줄 (쉼표로 구분, 약 60바이트). 묶음 하나 = 여러 줄을 줄바꿈으로 이은 글자.
 * 이렇게 하면 점마다 따로 저장할 때보다 DB 쓰기 횟수와 용량이 크게 줄어든다.
 *
 * 위치 한 줄 (POINT_FORMAT)
 *   dt    묶음의 기준 시각(t0)부터 흐른 밀리초. 실제 시각 = t0 + dt (GPS 측정 시각, UTC)
 *   lat   위도 (소수점 6자리)
 *   lon   경도 (소수점 6자리)
 *   acc   위치 정확도 m
 *   spd   속도 m/s
 *   brg   방향 (도)
 *   sacc  속도 정확도 m/s
 *   clk   폰 시계 − GPS 시각 (밀리초). 폰 시계가 얼마나 틀린지 확인용
 *   flag  빈칸=계산에 씀, A=정확도 나쁨, T=시각 이상, J=튐, S=정차 중 떨림(직전 위치 유지)
 *   state W=대기, O=가는 중, R=복귀 중, I=운행 아님. 뒤에 x가 붙으면 노선 이탈, a가 붙으면 도착함
 *   trip  운행 번호의 시각 부분(HHmmss). 복귀 중이면 오는 길 번호(역 출발 시각). 운행 중이 아니면 빈칸
 *   prog  앱이 계산한 진행거리 m (가는 중이면 가는 길, 복귀 중이면 오는 길 경로 기준)
 *   xt    앱이 계산한 경로선까지의 거리 m
 * 값이 없는 칸은 비워 둔다. 분석할 때는 lat, lon으로 다시 계산하고 prog, xt는 대조용으로만 쓴다.
 *
 * ETA 한 줄 (ETA_FORMAT, 형식 버전 2부터. 버전 1은 거속시 "dt,trip,prog,etaSec,method,spd")
 *   dt     위와 같음
 *   trip   운행 번호의 시각 부분
 *   dir    o = 가는 길(왕십리역 도착 ETA), b = 오는 길(학교 도착 ETA)
 *   route  계산에 쓴 경로. 예) 가는길_1
 *   seg    지금 토막 번호(0부터)
 *   el     그 토막에 들어온 뒤 흐른 초
 *   st     서 있나 (1/0)
 *   prog   진행거리 m
 *   etaSec 남은 초
 */
public final class LogBuffer {

    public static final int FORMAT_VERSION = 2;
    public static final String POINT_FORMAT = "dt,lat,lon,acc,spd,brg,sacc,clk,flag,state,trip,prog,xt";
    public static final String ETA_FORMAT = "dt,trip,dir,route,seg,el,st,prog,etaSec";

    private static final int MAX_POINTS_PER_BATCH = 120;

    /** 꺼낸 묶음 하나 */
    public static final class Batch {
        public final long t0;
        public final int pointCount;
        public final String points;
        /** ETA 줄이 없으면 null */
        public final String etas;

        Batch(long t0, int pointCount, String points, String etas) {
            this.t0 = t0;
            this.pointCount = pointCount;
            this.points = points;
            this.etas = etas;
        }
    }

    private long t0;
    private int pointCount;
    private final StringBuilder points = new StringBuilder();
    private final StringBuilder etas = new StringBuilder();

    public boolean isEmpty() {
        return pointCount == 0 && etas.length() == 0;
    }

    /** 위치 한 점을 넣는다. */
    public void addPoint(Fix f, TripTracker.Snapshot s) {
        if (isEmpty()) t0 = f.tMillis;
        if (points.length() > 0) points.append('\n');
        points.append(f.tMillis - t0).append(',');
        points.append(String.format(Locale.US, "%.6f,%.6f", f.lat, f.lon)).append(',');
        if (f.hasAccuracy()) points.append(Math.round(f.accuracyM));
        points.append(',');
        if (f.hasSpeed()) points.append(String.format(Locale.US, "%.1f", f.speedMps));
        points.append(',');
        if (f.hasBearing()) points.append(Math.round(f.bearingDeg));
        points.append(',');
        if (f.hasSpeedAccuracy()) points.append(String.format(Locale.US, "%.1f", f.speedAccuracyMps));
        points.append(',');
        points.append(f.phoneMillis - f.tMillis).append(',');
        points.append(s.flag).append(',');
        points.append(s.state.letter);
        if (s.offRoute) points.append('x');
        if (s.arrived) points.append('a');
        points.append(',');
        if (s.tripKey != null) points.append(s.tripKey);
        points.append(',');
        double prog = !Double.isNaN(s.progressM) ? s.progressM : s.backProgressM;
        if (!Double.isNaN(prog)) points.append(Math.round(prog));
        points.append(',');
        if (!Double.isNaN(s.crossTrackM)) points.append(Math.round(s.crossTrackM));
        pointCount++;
    }

    /** 내보낸 ETA 한 건을 넣는다. */
    public void addEta(long tMillis, String tripKey, boolean outbound, String route, int seg,
                       double elapsedSec, boolean standing, double progressM, int etaSeconds) {
        if (isEmpty()) t0 = tMillis;
        if (etas.length() > 0) etas.append('\n');
        etas.append(tMillis - t0).append(',');
        etas.append(tripKey == null ? "" : tripKey).append(',');
        etas.append(outbound ? 'o' : 'b').append(',');
        etas.append(route == null ? "" : route).append(',');
        etas.append(seg).append(',');
        etas.append(Math.round(elapsedSec)).append(',');
        etas.append(standing ? 1 : 0).append(',');
        if (!Double.isNaN(progressM)) etas.append(Math.round(progressM));
        etas.append(',');
        etas.append(etaSeconds);
    }

    /** 지금 저장할 때가 됐는지: 묶음이 flushSec만큼 찼거나 점이 너무 많이 쌓였을 때. */
    public boolean shouldFlush(long tMillis, double flushSec) {
        if (isEmpty()) return false;
        return tMillis - t0 >= flushSec * 1000 || tMillis < t0 || pointCount >= MAX_POINTS_PER_BATCH;
    }

    /** 쌓인 것을 꺼내고 버퍼를 비운다. 비어 있으면 null. */
    public Batch drain() {
        if (isEmpty()) return null;
        Batch b = new Batch(t0, pointCount, points.toString(), etas.length() > 0 ? etas.toString() : null);
        points.setLength(0);
        etas.setLength(0);
        pointCount = 0;
        t0 = 0;
        return b;
    }
}
