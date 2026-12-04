package com.example.shuttlebus.data;

import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.SetOptions;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * ▶ 이용 통계: 앱을 열 때마다 날짜별 / 시간대별 접속 수를 1씩 올린다.
 *   stats/{yyyy-MM-dd} : { opens: 오늘 전체 접속 수, h00 ~ h23: 시간대별 접속 수 }
 *   한 번 앱을 켠 동안에는 한 번만 센다 (화면을 오갈 때마다 세지 않도록).
 */
public final class StatsRecorder {

    private static boolean recordedThisSession = false;

    private StatsRecorder() {}

    public static String dayKey(Date date) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(date);
    }

    public static String hourKey(int hour) {
        return String.format(Locale.US, "h%02d", hour);
    }

    public static void recordAppOpen() {
        if (recordedThisSession || Session.uid() == null) return;
        recordedThisSession = true;

        Calendar now = Calendar.getInstance();
        Map<String, Object> data = new HashMap<>();
        data.put("opens", FieldValue.increment(1));
        data.put(hourKey(now.get(Calendar.HOUR_OF_DAY)), FieldValue.increment(1));
        Session.db().collection("stats").document(dayKey(now.getTime())).set(data, SetOptions.merge());
    }
}
