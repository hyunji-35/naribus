package com.example.shuttlebus;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

/**
 * ▶ 고른 정류장의 "이번 버스 / 다음 버스"를 정한다. 안드로이드에 의존하지 않는다.
 *
 *   후보 두 가지를 모아 도착 예정이 빠른 순서로 두 줄을 채운다.
 *     ① 달리는 중인 버스: 고른 정류장으로 가는 중이면 기사님 앱의 토막 ETA (BusStatus.onTheWay)
 *        - 왕십리역 탭: 가는 길(한양여대 → 왕십리역) 버스의 etaMinutes
 *        - 한양여대 탭: 오는 길(왕십리역 → 한양여대) 버스의 returnEtaMinutes
 *     ② 출발 전 버스: 시간표 출발 시각 + 토막 시간 합 (TravelTimes)
 *        - 왕십리역 탭: 학교 출발 시각(시간표) + 가는 길 토막 시간 합
 *        - 한양여대 탭: 왕십리역 출발 시각(= 학교 출발 + schoolToStationMin, 시간표) + 오는 길 토막 시간 합
 *        - 출발 시각이 지났는데 아직 안 떠난 버스(조금 늦음)는 "지금 출발"로 보고 계산한다 (GRACE_MIN 안)
 *        - 한양여대 탭: 왕십리역 출발은 그 버스가 왕십리역에 도착한 뒤(+ 최소 정차 1분)보다 빠를 수 없다
 *
 *   운행 시작 / 운행 종료 (기사님 앱 control/{busId}/desired)
 *     - [운행 시작]이 눌린 버스가 하나도 없으면 두 줄 모두 "운행종료" (시간표 값도 안 보여 준다)
 *     - 하나라도 눌려 있으면 ① 토막 ETA + ② 시간표 기반 ETA
 *     - [운행 종료]가 눌린 버스는 위치가 남아 있어도 ①에서 뺀다
 *
 *   같은 버스를 두 번 세지 않기
 *     ①의 버스는 이미 어떤 시간표 출발을 맡아 달리는 중이다.
 *     그 버스가 출발한 시각을 (도착 예정 − 토막 시간 합)으로 어림하고,
 *     그 시각과 MATCH_MIN 안에 있는 가장 가까운 시간표 출발 하나를 ②에서 뺀다.
 */
public final class ArrivalPlanner {

    /** 시간표 출발 시각이 이만큼(분) 지났어도 아직 안 떠났을 수 있다고 본다 (실제 출발은 90%가 ±40초 안) */
    public static final int GRACE_MIN = 5;
    /** 달리는 버스와 시간표 출발을 짝지을 때 허용하는 차이(분). 배차 간격(최소 10분)의 절반보다 작게 */
    public static final int MATCH_MIN = 4;

    private static final TimeZone KST = TimeZone.getTimeZone("Asia/Seoul");

    /** 시간표 (ScheduleConfig에서 옮겨 담는다) */
    public static final class Timetable {
        /** 오늘 운행하는 날인지 (운행 기간·요일·운휴일) */
        public boolean serviceDay;
        /** 학교 출발 시각 (하루 중 몇 분째, 예: 08:10 → 490) */
        public final List<Integer> schoolDepartMin = new ArrayList<>();
        /** 학교 출발 → 왕십리역 출발 (분). 시간표 이미지: 학교 08:00 → 왕십리역 08:06 */
        public int stationOffsetMin = 6;
    }

    private ArrivalPlanner() {}

    /**
     * @param stop  고른 정류장 (BusStatus.SCHOOL / BusStatus.STATION)
     * @param buses 버스마다 기사님 앱 값
     * @return 항상 2개 (이번 버스, 다음 버스). 보여 줄 게 없으면 운행종료 / 차고지
     */
    public static List<BusStatus> plan(String stop, List<BusStatus.Input> buses, long nowMillis,
                                       long staleMillis, Timetable tt) {
        boolean toStation = BusStatus.STATION.equals(stop);
        List<BusStatus> rows = new ArrayList<>();

        boolean anyOn = false;                                    // [운행 시작]이 눌린 버스가 있는지
        for (BusStatus.Input in : buses) {
            if (BusStatus.isSwitchedOn(in, nowMillis, staleMillis)) anyOn = true;
        }
        if (!anyOn) {
            List<BusStatus> off = new ArrayList<>();
            off.add(BusStatus.ended());
            off.add(BusStatus.ended());
            return off;
        }

        // ① 달리는 중인 버스
        List<BusStatus> live = new ArrayList<>();
        boolean anyGarage = false;
        for (BusStatus.Input in : buses) {
            BusStatus s = BusStatus.onTheWay(in, stop, nowMillis, staleMillis);
            if (s != null) s.busId = in.busId;                     // 지도 아이콘 말풍선과 짝짓기
            if (s != null) live.add(s);
            else if (BusStatus.isSwitchedOn(in, nowMillis, staleMillis)
                    && BusStatus.isLive(in, nowMillis, staleMillis) && BusStatus.atGarage(in)) anyGarage = true;
        }
        rows.addAll(live);

        // ② 출발 전 버스 (시간표)
        if (tt != null && tt.serviceDay) {
            long midnight = midnight(nowMillis);
            List<Long> departs = new ArrayList<>();
            int offset = toStation ? 0 : tt.stationOffsetMin;
            for (Integer m : tt.schoolDepartMin) {
                if (m == null) continue;
                long d = midnight + (m + offset) * 60_000L;
                if (d >= nowMillis - GRACE_MIN * 60_000L) departs.add(d);
            }
            Collections.sort(departs);
            // 한양여대 탭: 왕십리역 출발은 그 버스가 왕십리역에 온 뒤여야 한다 (학교를 늦게 떠난 버스)
            List<BusStatus> goingOut = new ArrayList<>();
            if (!toStation) {
                for (BusStatus.Input in : buses) {
                    BusStatus s = BusStatus.onTheWay(in, BusStatus.STATION, nowMillis, staleMillis);
                    if (s != null) goingOut.add(s);
                }
            }
            for (BusStatus s : live) {                            // 달리는 버스가 맡은 출발은 뺀다
                long est = s.arrivalAtMillis - TravelTimes.seconds(toStation, hourOf(s.arrivalAtMillis)) * 1000L;
                int best = -1;
                long bestGap = MATCH_MIN * 60_000L + 1;
                for (int i = 0; i < departs.size(); i++) {
                    long gap = Math.abs(departs.get(i) - est);
                    if (gap < bestGap) { bestGap = gap; best = i; }
                }
                if (best >= 0) departs.remove(best);
            }
            for (long d : departs) {
                if (rows.size() >= live.size() + 2) break;        // 두 줄만 필요
                long go = Math.max(d, nowMillis);                 // 시각이 지났으면 지금 출발로 본다
                if (!toStation) go = Math.max(go, stationReady(d - tt.stationOffsetMin * 60_000L, goingOut, nowMillis));
                long arrive = go + TravelTimes.seconds(toStation, hourOf(d)) * 1000L;
                rows.add(BusStatus.scheduled(stop, d, arrive, nowMillis));
            }
        }

        Collections.sort(rows, (a, b) -> Long.compare(a.sortKey(), b.sortKey()));
        List<BusStatus> out = new ArrayList<>(rows.subList(0, Math.min(2, rows.size())));
        while (out.size() < 2) out.add(anyGarage && out.isEmpty() ? BusStatus.garage() : BusStatus.ended());
        return out;
    }

    /** 왕십리역에서 학생을 태우는 최소 시간 (도착하자마자 떠나지는 않는다) */
    public static final int MIN_DWELL_S = 60;

    /**
     * 학교 출발 schoolDepart를 맡은 버스가 왕십리역을 떠날 수 있는 가장 이른 시각.
     *   - 그 출발을 맡아 가는 길을 달리는 버스가 있으면: 그 버스의 왕십리역 도착 예정 + 최소 정차
     *   - 없으면(아직 학교): max(학교 출발 시각, 지금) + 가는 길 토막 시간 합 + 최소 정차
     */
    private static long stationReady(long schoolDepart, List<BusStatus> goingOut, long nowMillis) {
        for (BusStatus s : goingOut) {
            long est = s.arrivalAtMillis - TravelTimes.seconds(true, hourOf(s.arrivalAtMillis)) * 1000L;
            if (Math.abs(est - schoolDepart) <= MATCH_MIN * 60_000L) return s.arrivalAtMillis + MIN_DWELL_S * 1000L;
        }
        long leave = Math.max(schoolDepart, nowMillis);
        return leave + (TravelTimes.seconds(true, hourOf(schoolDepart)) + MIN_DWELL_S) * 1000L;
    }

    /** 실제로 달리거나 정류장에 서 있는 버스 수 (홈 화면 "운행 중" 표시용) */
    public static int liveCount(List<BusStatus.Input> buses, long nowMillis, long staleMillis) {
        int n = 0;
        for (BusStatus.Input in : buses) {
            if (BusStatus.isSwitchedOn(in, nowMillis, staleMillis)
                    && BusStatus.isLive(in, nowMillis, staleMillis) && !BusStatus.atGarage(in)) n++;
        }
        return n;
    }

    private static long midnight(long millis) {
        Calendar c = Calendar.getInstance(KST);
        c.setTimeInMillis(millis);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static int hourOf(long millis) {
        Calendar c = Calendar.getInstance(KST);
        c.setTimeInMillis(millis);
        return c.get(Calendar.HOUR_OF_DAY);
    }
}
