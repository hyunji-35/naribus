package com.example.shuttlebus;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * ▶ 학교 위치의 현재 날씨를 가져온다 (홈 화면 메인 카드의 눈 / 비 효과용).
 *
 *   날씨 정보: Open-Meteo (https://open-meteo.com) — 회원가입 / API 키 없이 무료로 쓸 수 있는 날씨 API.
 *   한 번 받아 온 날씨는 30분 동안 다시 묻지 않고 그대로 쓴다.
 *
 *   날씨 코드(WMO) → 효과
 *     눈:  71~77 (눈), 85~86 (소나기 눈)
 *     비:  51~57 (이슬비), 61~67 (비), 80~82 (소나기), 95~99 (뇌우)
 */
public final class WeatherRepository {

    public enum Sky { CLEAR, RAIN, SNOW, UNKNOWN }

    public interface Callback {
        void onWeather(Sky sky);
    }

    private static final String TAG = "WeatherRepository";
    private static final String URL_SCHOOL_WEATHER =
            "https://api.open-meteo.com/v1/forecast?latitude=37.5589&longitude=127.0497&current=weather_code&timezone=Asia%2FSeoul";
    private static final long CACHE_MS = 30 * 60 * 1000L;

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());

    private static Sky lastSky = Sky.UNKNOWN;
    private static long lastFetched = 0L;

    private WeatherRepository() {}

    /** 현재 날씨 (30분 이내에 받아 온 값이 있으면 바로, 없으면 인터넷에서 받아서) */
    public static void load(Callback callback) {
        if (lastSky != Sky.UNKNOWN && System.currentTimeMillis() - lastFetched < CACHE_MS) {
            callback.onWeather(lastSky);
            return;
        }
        executor.execute(() -> {
            Sky sky = fetch();
            if (sky != Sky.UNKNOWN) {
                lastSky = sky;
                lastFetched = System.currentTimeMillis();
            }
            main.post(() -> callback.onWeather(sky));
        });
    }

    private static Sky fetch() {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(URL_SCHOOL_WEATHER).openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            StringBuilder body = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
            }
            int code = new JSONObject(body.toString()).getJSONObject("current").getInt("weather_code");
            return fromCode(code);
        } catch (Exception e) {
            Log.w(TAG, "날씨를 가져오지 못했어요 (효과 없이 표시)", e);
            return Sky.UNKNOWN;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    static Sky fromCode(int code) {
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return Sky.SNOW;
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95) return Sky.RAIN;
        return Sky.CLEAR;
    }
}
