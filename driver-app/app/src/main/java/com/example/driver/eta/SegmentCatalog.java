package com.example.driver.eta;

import java.util.HashMap;
import java.util.Map;

/**
 * 경로마다 토막(정차 토막 S, 주행 토막 R)의 경계. 셔틀_ETA_전체 노트북 4장 결과(최종_토막.csv) 그대로.
 *
 * 정차 토막 = 운행의 3% 이상이 멈춘 25m 칸을 50m 안끼리 묶고 앞뒤 25m 여유를 둔 구간. 나머지가 주행 토막.
 * 마지막 토막의 끝(endM)은 그 경로에서 실제로 찍힌 가장 먼 진행거리다.
 * 마지막 토막이 "끝나는" 시각은 진행거리가 아니라 실제 도착(정차) 시각으로 잰다 (TripTracker).
 */
public final class SegmentCatalog {

    private SegmentCatalog() {}

    /** 경로 하나의 토막 목록 */
    public static final class RouteSegments {
        public final String routeId;
        public final String[] names;
        public final boolean[] isStop;
        /** 토막 시작 진행거리(m). 다음 토막 시작 = 이 토막 끝 */
        public final double[] startM;
        /** 마지막 토막 끝 진행거리(m) */
        public final double endM;
        /** 마지막 정차 토막의 번호. 이 뒤로 가면 가는 길 "곧 도착" */
        public final int lastStopIndex;

        RouteSegments(String routeId, String[] names, boolean[] isStop, double[] startM, double endM) {
            this.routeId = routeId;
            this.names = names;
            this.isStop = isStop;
            this.startM = startM;
            this.endM = endM;
            int last = -1;
            for (int i = 0; i < isStop.length; i++) if (isStop[i]) last = i;
            this.lastStopIndex = last;
        }

        public int size() { return names.length; }

        public double lengthM(int j) {
            return (j + 1 < startM.length ? startM[j + 1] : endM) - startM[j];
        }

        /** 진행거리 progressM가 든 토막 번호 (시작 경계를 지난 마지막 토막) */
        public int indexAt(double progressM) {
            int j = 0;
            for (int i = 0; i < startM.length; i++) {
                if (progressM >= startM[i]) j = i;
            }
            return j;
        }
    }

    private static final Map<String, RouteSegments> ALL = new HashMap<>();

    private static void put(RouteSegments r) { ALL.put(r.routeId, r); }

    static {
        put(new RouteSegments("가는길_1",
                new String[]{"R1", "S1", "R2", "S2", "R3", "S3", "R4", "S4", "R5", "S5", "R6", "S6", "R7"},
                new boolean[]{false, true, false, true, false, true, false, true, false, true, false, true, false},
                new double[]{0, 225, 375, 575, 650, 775, 850, 900, 1000, 1275, 1525, 1625, 1725},
                1970));
        put(new RouteSegments("가는길_2",
                new String[]{"R1", "S1", "R2", "S2", "R3", "S3", "R4", "S4", "S5", "R5"},
                new boolean[]{false, true, false, true, false, true, false, true, true, false},
                new double[]{0, 225, 375, 1000, 1100, 1250, 1325, 1525, 1625, 1800},
                2040));
        put(new RouteSegments("오는길_1",
                new String[]{"R1", "S1", "S2", "R2", "S3", "R3", "S4", "S5", "R4", "S6", "R5", "S7", "R6", "S8", "R7"},
                new boolean[]{false, true, true, false, true, false, true, true, false, true, false, true, false, true, false},
                new double[]{0, 100, 250, 375, 600, 700, 800, 900, 1000, 1075, 1175, 1575, 1650, 1800, 1875},
                2305));
        put(new RouteSegments("오는길_2",
                new String[]{"R1", "S1", "R2", "S2", "R3", "S3", "S4", "R4", "S5", "R5", "S6", "R6", "S7", "R7", "S8", "R8"},
                new boolean[]{false, true, false, true, false, true, true, false, true, false, true, false, true, false, true, false},
                new double[]{0, 100, 175, 200, 375, 500, 725, 925, 1025, 1300, 1350, 1500, 1600, 1700, 1875, 1975},
                2183));
    }

    /** 경로 이름 → 토막 목록. 없으면 null */
    public static RouteSegments forRoute(String routeId) {
        return routeId == null ? null : ALL.get(routeId);
    }
}
