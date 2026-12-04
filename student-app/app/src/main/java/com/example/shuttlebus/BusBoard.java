package com.example.shuttlebus;

import com.example.shuttlebus.data.ScheduleConfig;
import com.example.shuttlebus.data.ScheduleRepository;
import com.google.firebase.database.DataSnapshot;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * ▶ 셔틀버스 탭(지도 화면)의 "실시간 도착 정보"와 홈 화면이 똑같은 결과를 보여 주도록
 *   두 화면이 함께 쓰는 계산.
 *
 *   1) readStatusInput(): 기사님 앱이 올린 값(bus_locations)을 BusStatus.Input 으로 읽기
 *   2) rank(): 고른 정류장의 [0] = 이번 버스, [1] = 다음 버스 (계산은 ArrivalPlanner)
 *        - 그 정류장으로 달리는 중인 버스: 기사님 앱 토막 ETA
 *            왕십리역 = 가는 길(한양여대 → 왕십리역) etaMinutes,
 *            한양여대 = 오는 길(왕십리역 → 한양여대) returnEtaMinutes
 *            (다른 정류장으로 가는 버스의 ETA는 섞지 않는다)
 *        - 출발 전 버스: 시간표 출발 시각 + 토막 시간 합 (TravelTimes) → "N분 후"
 *   3) liveCount(): 실제로 위치가 살아 있는 버스 수 ("운행 중 셔틀 N대")
 *
 *   (변경) 주유중은 없앴고, 노선 거리 ÷ 평균 속도로 구한 추정(estimatedEta)은 더 이상 쓰지 않는다.
 */
public final class BusBoard {

    private BusBoard() {}

    /** 버스 한 대 */
    public static final class Entry {
        public final String busId;
        public final BusStatus.Input input;
        /** (안 씀) 예전 노선 거리 추정. 호출하는 쪽 코드를 그대로 두려고 남겨 둠 */
        public final Integer estimatedEta;

        public Entry(String busId, BusStatus.Input input, Integer estimatedEta) {
            this.busId = busId;
            this.input = input;
            this.estimatedEta = estimatedEta;
        }
    }

    /** 고른 정류장(BusStatus.STATION / BusStatus.SCHOOL)의 이번/다음 버스 (항상 2개) */
    public static List<BusStatus> rank(List<Entry> entries, String selectedStop, long nowMillis) {
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(nowMillis);
        return ArrivalPlanner.plan(selectedStop, inputs(entries), nowMillis, BusFreshness.STALE_MS,
                timetable(ScheduleRepository.current(), now));
    }

    /** 위치가 살아 있는 버스 수 (차고지는 뺀다) */
    public static int liveCount(List<Entry> entries, long nowMillis) {
        return ArrivalPlanner.liveCount(inputs(entries), nowMillis, BusFreshness.STALE_MS);
    }

    /** 목록의 i번째 상태 (없으면 운행종료) */
    public static BusStatus at(List<BusStatus> ranked, int i) {
        return ranked.size() > i ? ranked.get(i) : BusStatus.ended();
    }

    /** 보여 줄 도착 정보가 있는지 (운행종료·차고지가 아님. 시간표로 구한 값도 포함) */
    public static boolean isRunning(BusStatus s) {
        return s != null && s.kind != BusStatus.Kind.ENDED && s.kind != BusStatus.Kind.GARAGE;
    }

    /** 관리자 시간표 → 왕십리역 경유 시간표 (학교 출발 시각, 학교 → 왕십리역 출발 간격) */
    public static ArrivalPlanner.Timetable timetable(ScheduleConfig c, Calendar now) {
        ArrivalPlanner.Timetable t = new ArrivalPlanner.Timetable();
        t.serviceDay = c.isServiceDay(now);
        t.stationOffsetMin = Math.max(1, c.schoolToStationMin);
        for (String hhmm : c.wangsimniTimes) {
            int m = ScheduleConfig.toMinutes(hhmm, -1);
            if (m >= 0) t.schoolDepartMin.add(m);
        }
        return t;
    }

    private static List<BusStatus.Input> inputs(List<Entry> entries) {
        List<BusStatus.Input> list = new ArrayList<>();
        for (Entry e : entries) {
            e.input.busId = e.busId;
            list.add(e.input);
        }
        return list;
    }

    /** 상태 판단에 쓰는 값을 스냅샷에서 읽는다 (타입이 Long/Double 어느 쪽이어도 되게) */
    public static void readStatusInput(DataSnapshot s, BusStatus.Input in, Double lat, Double lon, Long ts) {
        in.present = true;
        in.lat = lat;
        in.lon = lon;
        in.timestampMillis = ts;
        Object state = s.child("state").getValue();
        in.state = state == null ? null : String.valueOf(state);
        in.arrived = readBool(s, "arrived");
        in.soon = readBool(s, "soon");
        in.offRoute = readBool(s, "offRoute");
        in.etaMinutes = readInt(s, "etaMinutes");
        in.progressMeters = readDouble(s, "progressMeters");
        in.routeLengthMeters = readDouble(s, "routeLengthMeters");
        in.returnEtaMinutes = readInt(s, "returnEtaMinutes");
        in.returnProgressMeters = readDouble(s, "returnProgressMeters");
        in.returnRouteLengthMeters = readDouble(s, "returnRouteLengthMeters");
    }

    private static Boolean readBool(DataSnapshot s, String key) {
        Object v = s.child(key).getValue();
        return v instanceof Boolean ? (Boolean) v : null;
    }

    private static Integer readInt(DataSnapshot s, String key) {
        Object v = s.child(key).getValue();
        return v instanceof Number ? ((Number) v).intValue() : null;
    }

    private static Double readDouble(DataSnapshot s, String key) {
        Object v = s.child(key).getValue();
        return v instanceof Number ? ((Number) v).doubleValue() : null;
    }

    /**
     * 지도 아이콘 말풍선에 넣을 짧은 글자 ("이번 · 3분"의 "3분" 부분).
     *   N분 / 곧 도착 / 도착. 운행 중이 아니면 null
     */
    public static String shortText(BusStatus s) {
        if (s == null) return null;
        switch (s.kind) {
            case ETA: return s.minutes <= BusStatus.MAX_MINUTES_TEXT ? s.minutes + "분" : BusStatus.clock(s.arrivalAtMillis);
            case SOON: return "곧 도착";
            case ARRIVED: return "도착";
            default: return null;
        }
    }
}
