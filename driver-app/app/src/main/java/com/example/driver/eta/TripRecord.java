package com.example.driver.eta;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 끝난 이동 하나(가는 길 또는 오는 길)에서 잰 값. "과거 기록" 한 건이다.
 *
 * 운행이 끝나면 TripTracker가 만들고, 앱이 DB(eta_history/{날짜}/{id})에 저장한다.
 * 다음 ETA는 이 기록들로 계산한다 (EtaModel). 그래서 운행할수록 과거가 쌓여 ETA에 반영된다.
 *
 * 저장 형식 (DB 한 건)
 *   v        형식 버전
 *   route    경로 이름. 예) 가는길_1
 *   dir      out(가는 길) / back(오는 길)
 *   day      날짜 yyyyMMdd (한국 시간, 숫자)
 *   bus      0 = 1호차, 1 = 2호차
 *   busId    wangsimni_bus_1 ...
 *   startMin 출발 시각(하루 중 몇 분째). 친구 방식의 ±60분 창에 쓴다
 *   secs     토막마다 걸린 초를 "|"로 이은 글자. 예) "27.1|12.4|..."
 *   now      가는 길만: 10초마다 (토막 번호:경과 칸:서 있나:그 토막 남은 초)를 ";"로 이은 글자. 지금 토막(D) 표에 쓴다
 *   departMillis, arriveMillis  출발·도착 시각 (확인용)
 */
public final class TripRecord {

    public static final int FORMAT_VERSION = 1;

    public String id;
    public String route;
    public boolean outbound;
    public int day;
    public int bus;
    public String busId;
    public int startMin;
    public double[] secs;
    /** 가는 길만. 없으면 null */
    public String nowSamples;
    public long departMillis;
    public long arriveMillis;

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("v", FORMAT_VERSION);
        m.put("route", route);
        m.put("dir", outbound ? "out" : "back");
        m.put("day", day);
        m.put("bus", bus);
        if (busId != null) m.put("busId", busId);
        m.put("startMin", startMin);
        m.put("secs", joinSecs(secs));
        if (nowSamples != null && !nowSamples.isEmpty()) m.put("now", nowSamples);
        if (departMillis > 0) m.put("departMillis", departMillis);
        if (arriveMillis > 0) m.put("arriveMillis", arriveMillis);
        return m;
    }

    /** DB에서 읽은 값으로 만든다. 형식이 틀리면 null. */
    public static TripRecord fromMap(String id, Map<?, ?> m) {
        if (m == null) return null;
        try {
            TripRecord r = new TripRecord();
            r.id = id;
            r.route = String.valueOf(m.get("route"));
            r.outbound = "out".equals(String.valueOf(m.get("dir")));
            r.day = ((Number) m.get("day")).intValue();
            r.bus = ((Number) m.get("bus")).intValue();
            Object busId = m.get("busId");
            r.busId = busId == null ? null : String.valueOf(busId);
            r.startMin = ((Number) m.get("startMin")).intValue();
            r.secs = parseSecs(String.valueOf(m.get("secs")));
            Object now = m.get("now");
            r.nowSamples = now == null ? null : String.valueOf(now);
            Object dep = m.get("departMillis");
            if (dep instanceof Number) r.departMillis = ((Number) dep).longValue();
            Object arr = m.get("arriveMillis");
            if (arr instanceof Number) r.arriveMillis = ((Number) arr).longValue();
            if (r.secs == null || r.route == null) return null;
            return r;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static String joinSecs(double[] secs) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < secs.length; i++) {
            if (i > 0) b.append('|');
            if (!Double.isNaN(secs[i])) b.append(String.format(Locale.US, "%.1f", secs[i]));
        }
        return b.toString();
    }

    public static double[] parseSecs(String s) {
        if (s == null) return null;
        String[] parts = s.split("\\|", -1);
        double[] out = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = parts[i].isEmpty() ? Double.NaN : Double.parseDouble(parts[i]);
        }
        return out;
    }
}
