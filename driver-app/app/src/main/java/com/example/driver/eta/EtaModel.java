package com.example.driver.eta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 토막 ETA 계산기. 과거 기록(TripRecord)을 모아 두고, 지금 버스 상태로 남은 시간을 계산한다.
 * 셔틀_ETA_전체 노트북 "최종 방법" 그대로다. 안드로이드에 의존하지 않는다.
 *
 *   ETA = 지금 토막의 남은 시간 + 뒤 토막들의 예측 합
 *
 * 방향마다 고른 방법 (노트북 4장 채택 규칙으로 고름)
 *   가는 길: 이전 날짜 기록만 / 친구 방식 과거 / 평균 / 지금 토막 D
 *     - 친구 방식: 정차 토막은 출발 ±60분 운행 안에서, 주행 토막은 전체에서 → 같은 호차 값으로 당김(k5)
 *     - D: 지금 토막 카운트다운을 "과거에 같은 토막·같은 경과 칸(10초)·같은 서 있나였던 순간의 실제 남은 시간"으로 당김(k3)
 *   오는 길: 같은 날 먼저 끝난 기록까지 / 전체 평균 / 카운트다운
 *
 * 과거 기록이 하나도 없는 토막은 길이 ÷ 5m/s로 계산한다 (새 경로를 넣었을 때만 생기는 경우).
 */
public final class EtaModel {

    /** 경과 칸 최대 개수 (10초 칸이면 4000초까지) */
    public static final int MAX_BIN = 400;
    private static final double FALLBACK_SPEED_MPS = 5.0;

    private final EtaConfig cfg;
    /** 오늘 날짜 yyyyMMdd. 가는 길은 이보다 앞선 날짜 기록만 쓴다 */
    private final int todayKey;

    private final Map<String, List<TripRecord>> records = new HashMap<>();
    private final Set<String> ids = new HashSet<>();
    // 지금 토막(D) 표. 키 = 토막 번호 * MAX_BIN + 경과 칸 → {합, 개수}. 이전 날짜 몫과 오늘 몫을 따로 둔다
    private final Map<String, Map<Integer, double[]>> waitPast = new HashMap<>();
    private final Map<String, Map<Integer, double[]>> standPast = new HashMap<>();
    private final Map<String, Map<Integer, double[]>> waitToday = new HashMap<>();
    private final Map<String, Map<Integer, double[]>> standToday = new HashMap<>();

    private int version;
    private final Map<String, double[]> cache = new HashMap<>();
    private int cacheVersion = -1;

    public EtaModel(EtaConfig cfg, int todayKey) {
        this.cfg = cfg;
        this.todayKey = todayKey;
    }

    public int todayKey() { return todayKey; }

    /** 기록이 바뀔 때마다 1씩 는다 */
    public int version() { return version; }

    /** 경로별 기록 수 (확인용) */
    public int recordCount(String route) {
        List<TripRecord> l = records.get(route);
        return l == null ? 0 : l.size();
    }

    public int totalRecords() { return ids.size(); }

    /**
     * 기록 한 건을 더한다. 같은 id는 한 번만 들어간다. 오늘보다 뒤 날짜는 무시한다.
     * @return 실제로 더했으면 true
     */
    public boolean add(TripRecord r) {
        if (r == null || r.id == null || r.route == null || r.secs == null) return false;
        if (r.day > todayKey) return false;
        SegmentCatalog.RouteSegments segs = SegmentCatalog.forRoute(r.route);
        if (segs == null || segs.size() != r.secs.length) return false;
        if (!ids.add(r.id)) return false;
        list(records, r.route).add(r);
        if (r.nowSamples != null && !r.nowSamples.isEmpty()) {
            boolean past = r.day < todayKey;
            addNowSamples(r.route, r.nowSamples, past);
        }
        version++;
        return true;
    }

    private void addNowSamples(String route, String encoded, boolean past) {
        Map<Integer, double[]> w = table(past ? waitPast : waitToday, route);
        Map<Integer, double[]> s = table(past ? standPast : standToday, route);
        for (String item : encoded.split(";")) {
            String[] p = item.split(":");
            if (p.length != 4) continue;
            try {
                int j = Integer.parseInt(p[0]);
                int bin = Math.min(Integer.parseInt(p[1]), MAX_BIN - 1);
                int st = Integer.parseInt(p[2]) != 0 ? 1 : 0;
                double y = Double.parseDouble(p[3]);
                acc(w, j * MAX_BIN + bin, y, 1);
                acc(s, (j * MAX_BIN + bin) * 2 + st, y, 1);
            } catch (NumberFormatException ignored) {
            }
        }
    }

    /** 앱에 든 기본 기록의 지금 토막(D) 표 한 칸 (이전 날짜 몫) */
    public void addSeedStand(String route, int j, int bin, boolean standing, double sum, double count) {
        acc(table(standPast, route), (j * MAX_BIN + Math.min(bin, MAX_BIN - 1)) * 2 + (standing ? 1 : 0), sum, count);
        version++;
    }

    public void addSeedWait(String route, int j, int bin, double sum, double count) {
        acc(table(waitPast, route), j * MAX_BIN + Math.min(bin, MAX_BIN - 1), sum, count);
        version++;
    }

    // ------------------------------------------------------------------
    // 계산
    // ------------------------------------------------------------------

    /**
     * 경로의 토막마다 예측 걸린 시간(초). 이번 운행의 호차·출발 시각 기준.
     * @param outbound 가는 길이면 true
     * @param bus      0 = 1호차, 1 = 2호차
     * @param startMin 출발 시각 (하루 중 몇 분째)
     */
    public double[] predictSegments(String route, boolean outbound, int bus, int startMin) {
        if (cacheVersion != version) {
            cache.clear();
            cacheVersion = version;
        }
        String key = route + "|" + outbound + "|" + bus + "|" + startMin;
        double[] hit = cache.get(key);
        if (hit != null) return hit;

        SegmentCatalog.RouteSegments segs = SegmentCatalog.forRoute(route);
        int n = segs.size();
        List<TripRecord> all = records.get(route);
        List<TripRecord> use = new ArrayList<>();
        if (all != null) {
            for (TripRecord r : all) {
                // 가는 길 = 이전 날짜만, 오는 길 = 같은 날 먼저 끝난 기록까지
                if (outbound ? r.day < todayKey : r.day <= todayKey) use.add(r);
            }
        }

        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double base = mean(use, i, -1, 0, -1);
            if (Double.isNaN(base)) base = segs.lengthM(i) / FALLBACK_SPEED_MPS;
            if (!outbound) {
                out[i] = base;                                    // 오는 길: 전체 평균
                continue;
            }
            // 가는 길: 친구 방식
            double window = segs.isStop[i] ? cfg.friendWindowMin : -1;
            double target = base;
            if (window >= 0) {
                double w = mean(use, i, -1, startMin, window);
                if (!Double.isNaN(w)) target = w;
            }
            double[] mine = sumCount(use, i, bus, startMin, window);
            out[i] = mine[1] > 0 ? (mine[0] + cfg.kFriend * target) / (mine[1] + cfg.kFriend) : target;
        }
        cache.put(key, out);
        return out;
    }

    /**
     * 지금 토막의 남은 시간(초).
     * @param pj       지금 토막의 예측 걸린 시간
     * @param elapsed  지금 토막에 들어온 뒤 흐른 초
     * @param standing 지금 서 있나
     */
    public double currentRemaining(String route, boolean outbound, int j, double pj, double elapsed, boolean standing) {
        double now = Math.max(pj - elapsed, 0);                   // 카운트다운
        if (!outbound) return now;                                // 오는 길: 카운트다운만
        int bin = (int) Math.min(Math.floor(Math.max(0, elapsed) / cfg.nowBinSec), MAX_BIN - 1);
        double k = cfg.kNow;
        double[] w = get(waitPast, route, j * MAX_BIN + bin);
        now = (w[0] + k * now) / (w[1] + k);                      // 같은 토막·같은 경과 칸
        double[] s = get(standPast, route, (j * MAX_BIN + bin) * 2 + (standing ? 1 : 0));
        now = (s[0] + k * now) / (s[1] + k);                      // + 같은 서 있나
        return now;
    }

    /** 남은 시간(초) = 지금 토막의 남은 시간 + 뒤 토막 합 */
    public double eta(String route, boolean outbound, int bus, int startMin, int j, double elapsed, boolean standing) {
        double[] p = predictSegments(route, outbound, bus, startMin);
        int jj = Math.max(0, Math.min(j, p.length - 1));
        double rest = 0;
        for (int i = jj + 1; i < p.length; i++) rest += p[i];
        return currentRemaining(route, outbound, jj, p[jj], elapsed, standing) + rest;
    }

    // ------------------------------------------------------------------

    /** 토막 i 평균. bus < 0이면 호차 무관, window < 0이면 출발 시각 무관 */
    private static double mean(List<TripRecord> use, int i, int bus, int startMin, double window) {
        double[] sc = sumCount(use, i, bus, startMin, window);
        return sc[1] > 0 ? sc[0] / sc[1] : Double.NaN;
    }

    private static double[] sumCount(List<TripRecord> use, int i, int bus, int startMin, double window) {
        double sum = 0;
        double cnt = 0;
        for (TripRecord r : use) {
            if (bus >= 0 && r.bus != bus) continue;
            if (window >= 0 && Math.abs(r.startMin - startMin) > window) continue;
            double v = r.secs[i];
            if (Double.isNaN(v)) continue;
            sum += v;
            cnt++;
        }
        return new double[]{sum, cnt};
    }

    private static <T> List<T> list(Map<String, List<T>> m, String k) {
        List<T> l = m.get(k);
        if (l == null) {
            l = new ArrayList<>();
            m.put(k, l);
        }
        return l;
    }

    private static Map<Integer, double[]> table(Map<String, Map<Integer, double[]>> m, String route) {
        Map<Integer, double[]> t = m.get(route);
        if (t == null) {
            t = new HashMap<>();
            m.put(route, t);
        }
        return t;
    }

    private static void acc(Map<Integer, double[]> t, int key, double sum, double count) {
        double[] v = t.get(key);
        if (v == null) {
            v = new double[2];
            t.put(key, v);
        }
        v[0] += sum;
        v[1] += count;
    }

    private static final double[] ZERO = new double[2];

    private static double[] get(Map<String, Map<Integer, double[]>> m, String route, int key) {
        Map<Integer, double[]> t = m.get(route);
        if (t == null) return ZERO;
        double[] v = t.get(key);
        return v == null ? ZERO : v;
    }
}
