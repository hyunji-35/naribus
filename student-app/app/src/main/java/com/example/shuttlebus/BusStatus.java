package com.example.shuttlebus;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * ▶ 이번 버스 / 다음 버스 줄 하나에 보여 줄 상태.
 *   안드로이드에 의존하지 않는다 (기사님 앱이 올린 값 → 상태 판단만 한다).
 *
 *   상태 (위에서부터 먼저 맞는 것)
 *     운행종료  두 버스 모두 기사님 앱 [운행 종료]가 눌려 있음 (control/{busId}/desired = off),
 *              또는 보여 줄 도착 정보가 없음 (막차 뒤, 운휴일)
 *              [운행 시작]/[운행 종료]를 읽을 수 없으면: 위치가 없거나 3분 넘게 안 올라옴
 *     차고지    차고지 좌표 반경 안 (매일 운행이 끝나고 버스가 서는 곳)
 *     도착      고른 정류장에 와 있음 (왕십리역: 가는 길 도착 / 한양여대: 학교에서 대기)
 *     곧 도착   고른 정류장 곧 도착 (왕십리역: 마지막 정차 토막을 지남 / 한양여대: 학교 도착 ETA 60초 이하)
 *     N분 후    고른 정류장 도착 예정
 *                - 그 정류장으로 달리는 중인 버스: 기사님 앱의 토막 ETA
 *                - 아직 출발 전인 버스: 시간표 출발 시각 + 토막 시간 합 (ArrivalPlanner)
 *
 *   (변경) 주유중은 학생에게 필요 없는 정보라 없앴다.
 *   (변경) 상태는 "고른 정류장 기준"으로 정한다. 가는 길(한양여대 → 왕십리역) ETA는 왕십리역 탭에만,
 *          오는 길(왕십리역 → 한양여대) ETA는 한양여대 탭에만 나온다.
 *
 *   게이지(진행률): 고른 정류장으로 달리는 구간에서 달린 거리 비율. 출발 전(시간표)이면 0.
 *
 *   좌표 근거 (10/19~11/04 운행 기록)
 *     차고지: 13일 동안 두 버스가 하루를 마치고 서 있던 자리 (12일, 같은 30m 칸)
 */
public final class BusStatus {

    public enum Kind { ENDED, GARAGE, ARRIVED, SOON, ETA }

    public static final String SCHOOL = "한양여대";
    public static final String STATION = "왕십리역";

    public static final double GARAGE_LAT = 37.55950;
    public static final double GARAGE_LON = 127.04937;
    public static final double GARAGE_RADIUS_M = 40;

    /** 이 분을 넘으면 "N분 후" 대신 "HH:MM 도착 예정"으로 보여 준다 (첫차 전처럼 오래 남았을 때) */
    public static final int MAX_MINUTES_TEXT = 99;

    private static final TimeZone KST = TimeZone.getTimeZone("Asia/Seoul");

    public final Kind kind;
    /** 도착·곧 도착이면 그 정류장 이름 */
    public final String stop;
    /** 도착 예정까지 남은 분 (Kind.ETA일 때) */
    public final int minutes;
    /** 게이지 0~1 */
    public final float progress;
    /** 게이지 양끝 정류장. 모르면 null (화면에서 고른 정류장 기준 라벨을 그대로 둔다) */
    public final String fromStop;
    public final String toStop;
    /** 이 버스가 지금 향하는 정류장 (가는 길 = 왕십리역, 오는 길 = 한양여대). 모르면 null */
    public final String heading;
    /** true = 아직 출발 전이라 시간표 출발 시각 + 토막 시간 합으로 구한 값 */
    public final boolean scheduled;
    /** 도착 예정 시각 (밀리초). 모르면 0 */
    public final long arrivalAtMillis;
    /** 시간표 출발 시각 (scheduled일 때만, 밀리초). 아니면 0 */
    public final long departAtMillis;
    /** 달리는 중인 버스면 그 버스 ID (지도 아이콘 말풍선 "이번 · N분" 짝짓기용). 시간표로 구한 값이면 null */
    public String busId;

    private BusStatus(Kind kind, String stop, int minutes, float progress, String fromStop, String toStop,
                      String heading, boolean scheduled, long arrivalAtMillis, long departAtMillis) {
        this.kind = kind;
        this.stop = stop;
        this.minutes = minutes;
        this.progress = Math.max(0f, Math.min(1f, progress));
        this.fromStop = fromStop;
        this.toStop = toStop;
        this.heading = heading;
        this.scheduled = scheduled;
        this.arrivalAtMillis = arrivalAtMillis;
        this.departAtMillis = departAtMillis;
    }

    /** 화면에 보여 줄 글자 */
    public String text() {
        switch (kind) {
            case ENDED: return "운행종료";
            case GARAGE: return "차고지";
            case ARRIVED: return stop + " 도착";
            case SOON: return stop + " 곧 도착";
            default:
                if (minutes > MAX_MINUTES_TEXT && arrivalAtMillis > 0) return clock(arrivalAtMillis) + " 도착 예정";
                return minutes + "분 후";
        }
    }

    /** "14:20" 처럼 한국 시각 */
    public static String clock(long millis) {
        SimpleDateFormat f = new SimpleDateFormat("HH:mm", Locale.KOREA);
        f.setTimeZone(KST);
        return f.format(new Date(millis));
    }

    /** 기사님 앱이 bus_locations에 올린 값 (없는 값은 null) */
    public static final class Input {
        public boolean present;          // 노드가 있는지
        public Long timestampMillis;
        public Double lat, lon;
        public String state;             // waiting / outbound / returning / inactive
        public Boolean arrived, soon, offRoute;
        public Integer etaMinutes;
        public Double progressMeters, routeLengthMeters;
        public Integer returnEtaMinutes;
        public Double returnProgressMeters, returnRouteLengthMeters;
        /** 기사님 앱 [운행 시작]이 눌려 있는지 (control/{busId}/desired). null = 모름 → 위치로 판단 */
        public Boolean switchedOn;
        /** 어느 버스의 값인지 (wangsimni_bus_1 / wangsimni_bus_2). BusBoard가 채운다 */
        public String busId;
    }

    /**
     * 운행 중인 버스로 볼지.
     *   [운행 시작]/[운행 종료] 상태를 알면 그대로 따른다 (운행 종료 = 위치가 남아 있어도 운행 아님).
     *   모르면 예전처럼 위치가 3분 안에 올라왔는지로 본다.
     */
    public static boolean isSwitchedOn(Input in, long nowMillis, long staleMillis) {
        if (in == null) return false;
        if (in.switchedOn != null) return in.switchedOn;
        return isLive(in, nowMillis, staleMillis);
    }

    /** 위치가 살아 있는지 (노드 있음 + 좌표 있음 + 3분 안에 올라옴) */
    public static boolean isLive(Input in, long nowMillis, long staleMillis) {
        return in != null && in.present && in.lat != null && in.lon != null
                && (in.timestampMillis == null || nowMillis - in.timestampMillis <= staleMillis);
    }

    public static boolean atGarage(Input in) {
        return in != null && in.lat != null && in.lon != null
                && distanceM(in.lat, in.lon, GARAGE_LAT, GARAGE_LON) <= GARAGE_RADIUS_M;
    }

    /**
     * ▶ 고른 정류장(stop) 기준으로, 이 버스가 그 정류장에 와 있거나 그 정류장으로 달리는 중이면 그 상태.
     *   아니면 null (다른 쪽으로 가는 중·대기·운행 아님 → ArrivalPlanner가 시간표로 채운다).
     */
    public static BusStatus onTheWay(Input in, String stop, long nowMillis, long staleMillis) {
        if (Boolean.FALSE.equals(in == null ? null : in.switchedOn)) return null;    // 운행 종료가 눌려 있음
        if (!isLive(in, nowMillis, staleMillis) || atGarage(in)) return null;
        if (STATION.equals(stop)) {
            if (!"outbound".equals(in.state)) return null;
            float out = ratio(in.progressMeters, in.routeLengthMeters);
            if (Boolean.TRUE.equals(in.arrived)) {
                return new BusStatus(Kind.ARRIVED, STATION, 0, 1f, SCHOOL, STATION, STATION, false, nowMillis, 0);
            }
            if (Boolean.TRUE.equals(in.offRoute) || in.etaMinutes == null) return null;   // 노선 이탈 등으로 ETA 없음
            if (Boolean.TRUE.equals(in.soon) || in.etaMinutes <= 0) {
                return new BusStatus(Kind.SOON, STATION, 0, out, SCHOOL, STATION, STATION, false, nowMillis, 0);
            }
            return eta(in.etaMinutes, out, SCHOOL, STATION, nowMillis);
        }
        // 한양여대
        float back = ratio(in.returnProgressMeters, in.returnRouteLengthMeters);
        if (in.returnEtaMinutes != null) {                        // 역을 떠나 학교로 오는 중
            if (in.returnEtaMinutes <= 0) {
                return new BusStatus(Kind.SOON, SCHOOL, 0, back, STATION, SCHOOL, SCHOOL, false, nowMillis, 0);
            }
            return eta(in.returnEtaMinutes, back, STATION, SCHOOL, nowMillis);
        }
        if ("waiting".equals(in.state)) {                         // 학교 구역에서 대기
            return new BusStatus(Kind.ARRIVED, SCHOOL, 0, 1f, STATION, SCHOOL, SCHOOL, false, nowMillis, 0);
        }
        return null;
    }

    private static BusStatus eta(int minutes, float progress, String from, String to, long nowMillis) {
        return new BusStatus(Kind.ETA, null, minutes, progress, from, to, to, false, nowMillis + minutes * 60_000L, 0);
    }

    /** 시간표로 구한 도착 예정 (출발 전 버스) */
    public static BusStatus scheduled(String stop, long departAtMillis, long arrivalAtMillis, long nowMillis) {
        String from = SCHOOL.equals(stop) ? STATION : SCHOOL;
        int min = (int) Math.max(0, Math.ceil((arrivalAtMillis - nowMillis) / 60_000.0));
        return new BusStatus(Kind.ETA, null, min, 0f, from, stop, stop, true, arrivalAtMillis, departAtMillis);
    }

    public static BusStatus garage() {
        return new BusStatus(Kind.GARAGE, null, 0, 0f, null, null, null, false, 0, 0);
    }

    public static BusStatus ended() {
        return new BusStatus(Kind.ENDED, null, 0, 0f, null, null, null, false, 0, 0);
    }

    /** 줄 순서를 정할 때 쓰는 도착 예정 시각 (도착·곧 도착 = 지금) */
    public long sortKey() {
        if (kind == Kind.ENDED || kind == Kind.GARAGE) return Long.MAX_VALUE;
        return arrivalAtMillis;
    }

    private static float ratio(Double done, Double total) {
        if (done == null || total == null || total <= 0) return 0f;
        return (float) (done / total);
    }

    /** 두 점 사이 거리(m). 몇백 m 안이라 평면 근사로 충분하다 */
    static double distanceM(double lat1, double lon1, double lat2, double lon2) {
        double dy = (lat1 - lat2) * 111320.0;
        double dx = (lon1 - lon2) * 111320.0 * Math.cos(Math.toRadians((lat1 + lat2) / 2));
        return Math.hypot(dx, dy);
    }
}
