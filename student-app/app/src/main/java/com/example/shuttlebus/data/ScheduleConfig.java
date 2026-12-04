package com.example.shuttlebus.data;

import com.google.firebase.firestore.DocumentSnapshot;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * ▶ 시간표 · 운휴일 설정 (관리자 모드에서 수정).
 *   Firestore: config/schedule
 *
 *   값이 아직 없으면 2026학년도 2학기 시간표 이미지 기준 기본값을 쓴다.
 */
public class ScheduleConfig {

    public String semesterStart = "2026-09-01";   // 운행 기간 시작 (yyyy-MM-dd, 비우면 제한 없음)
    public String semesterEnd = "2026-12-21";     // 운행 기간 끝
    public String weekdayStart = "08:00";         // 운행 시작 시각
    public String weekdayEnd = "22:20";           // 운행 종료 시각
    public boolean saturdayService = false;       // 토요일 운행 여부 (일요일은 운행 안 함)
    public int schoolToStationMin = 6;            // 학교 출발 → 왕십리역 출발 간격(분). 시간표: 학교 08:00 → 왕십리역 08:06
    public List<String> holidays = new ArrayList<>(); // 운행 안 하는 날 (yyyy-MM-dd)

    /** 왕십리역 경유: 학교 출발 시각 */
    public List<String> wangsimniTimes = new ArrayList<>(Arrays.asList(
            "08:00", "08:10", "08:20", "08:30", "08:40", "08:50", "09:00", "09:10", "09:20", "09:30",
            "09:40", "09:50", "10:00", "10:10", "10:20", "10:30", "10:40", "10:50", "11:00", "11:20",
            "11:40", "12:00", "12:20", "12:40", "13:00", "13:20", "13:40", "14:00", "14:20", "14:40",
            "15:00", "15:20", "15:40", "16:00", "16:10", "16:20", "16:30", "16:40", "16:50", "17:00",
            "17:10", "17:20", "17:30", "17:40", "18:00", "18:20", "18:40", "19:00", "19:30", "20:00",
            "20:30", "21:00", "21:30", "22:00", "22:20"));

    /** 한양대역·마장역 경유: 학교 출발 시각 */
    public List<String> hanyangTimes = new ArrayList<>(Arrays.asList(
            "08:00", "08:05", "08:10", "08:15", "08:30", "17:35", "17:45", "17:55", "18:05", "18:20",
            "18:35", "18:50", "19:10", "19:30", "19:50", "20:10", "20:30", "20:50", "21:10", "21:30",
            "21:50", "22:10"));

    /** 한양대역·마장역 경유 안내 문구 */
    public String hanyangNote = "08:30 ~ 17:35 사이는 수시 운행";

    // ───────────────────────── Firestore ↔ 객체 ─────────────────────────

    @SuppressWarnings("unchecked")
    public static ScheduleConfig from(DocumentSnapshot doc) {
        ScheduleConfig c = new ScheduleConfig();
        if (doc == null || !doc.exists()) return c;
        if (doc.contains("semesterStart")) c.semesterStart = Session.str(doc, "semesterStart");
        if (doc.contains("semesterEnd")) c.semesterEnd = Session.str(doc, "semesterEnd");
        if (doc.contains("weekdayStart")) c.weekdayStart = Session.str(doc, "weekdayStart");
        if (doc.contains("weekdayEnd")) c.weekdayEnd = Session.str(doc, "weekdayEnd");
        if (doc.contains("saturdayService")) c.saturdayService = Session.bool(doc, "saturdayService");
        if (doc.contains("schoolToStationMin")) {
            long min = Session.num(doc, "schoolToStationMin");
            if (min > 0) c.schoolToStationMin = (int) min;
        }
        Object holidays = doc.get("holidays");
        if (holidays instanceof List) c.holidays = toStrings((List<Object>) holidays);
        Object w = doc.get("wangsimniTimes");
        if (w instanceof List) c.wangsimniTimes = toStrings((List<Object>) w);
        Object h = doc.get("hanyangTimes");
        if (h instanceof List) c.hanyangTimes = toStrings((List<Object>) h);
        if (doc.contains("hanyangNote")) c.hanyangNote = Session.str(doc, "hanyangNote");
        return c;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new HashMap<>();
        m.put("semesterStart", semesterStart);
        m.put("semesterEnd", semesterEnd);
        m.put("weekdayStart", weekdayStart);
        m.put("weekdayEnd", weekdayEnd);
        m.put("saturdayService", saturdayService);
        m.put("schoolToStationMin", schoolToStationMin);
        m.put("holidays", holidays);
        m.put("wangsimniTimes", wangsimniTimes);
        m.put("hanyangTimes", hanyangTimes);
        m.put("hanyangNote", hanyangNote);
        return m;
    }

    private static List<String> toStrings(List<Object> raw) {
        List<String> out = new ArrayList<>();
        for (Object o : raw) if (o != null) out.add(o.toString());
        return out;
    }

    // ───────────────────────── 운행 여부 판단 ─────────────────────────

    /** 지금 셔틀이 운행하는 시간인지 (운행 기간 + 요일 + 운휴일 + 운행 시각) */
    public boolean isOperating(Calendar now) {
        return isServiceDay(now) && inTimeRange(now);
    }

    /** 오늘이 운행하는 날인지 */
    public boolean isServiceDay(Calendar now) {
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(now.getTime());
        if (!semesterStart.isEmpty() && today.compareTo(semesterStart) < 0) return false;
        if (!semesterEnd.isEmpty() && today.compareTo(semesterEnd) > 0) return false;
        if (holidays.contains(today)) return false;
        int day = now.get(Calendar.DAY_OF_WEEK);
        if (day == Calendar.SUNDAY) return false;
        return day != Calendar.SATURDAY || saturdayService;
    }

    /** 오늘이 관리자가 지정한 운휴일인지 */
    public boolean isHoliday(Calendar now) {
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(now.getTime());
        return holidays.contains(today);
    }

    private boolean inTimeRange(Calendar now) {
        int minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return minutes >= toMinutes(weekdayStart, 8 * 60) && minutes <= toMinutes(weekdayEnd, 22 * 60 + 20);
    }

    /** "08:30" → 510 (형식이 틀리면 fallback) */
    public static int toMinutes(String hhmm, int fallback) {
        try {
            String[] p = hhmm.trim().split(":");
            return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
        } catch (Exception e) {
            return fallback;
        }
    }
}
