package com.example.shuttlebus;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;

/**
 * ▶ 휴대폰 위치로 "왕십리역 / 한양여대 정문 중 더 가까운 정류장"을 고른다 (홈 화면 메인 카드용).
 *
 *   - 위치는 홈 화면을 열 때 한 번만 가볍게 확인한다 (계속 추적하지 않음 → 배터리 걱정 없음)
 *   - 최근 5분 안에 휴대폰이 알고 있던 위치가 있으면 그걸 바로 쓰고, 없으면 새로 한 번 받아 온다
 *   - 권한이 없거나 10초 안에 위치를 못 받으면 결과 없음(null) → 홈 화면은 기본값(왕십리역)으로 보여줌
 *
 *   정류장 좌표는 지도 화면의 정류장 마커와 같은 값.
 */
public final class NearestStop {

    public interface Callback {
        /** true = 한양여대 정문이 더 가까움, false = 왕십리역이 더 가까움, null = 알 수 없음 */
        void onResult(Boolean schoolIsNearest);
    }

    private static final double STATION_LAT = 37.56116405093464, STATION_LNG = 127.03788201652792;
    private static final double SCHOOL_LAT = 37.55922895554208, SCHOOL_LNG = 127.05046937883539;
    private static final long FRESH_MS = 5 * 60 * 1000L;
    private static final long TIMEOUT_MS = 10 * 1000L;

    private NearestStop() {}

    public static boolean hasPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission") // hasPermission()으로 확인한 뒤에만 호출
    public static void locate(Context context, Callback callback) {
        if (!hasPermission(context)) {
            callback.onResult(null);
            return;
        }
        LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            callback.onResult(null);
            return;
        }

        // 1) 휴대폰이 최근에 알고 있던 위치
        Location best = null;
        for (String provider : lm.getProviders(true)) {
            Location loc = lm.getLastKnownLocation(provider);
            if (loc != null && (best == null || loc.getTime() > best.getTime())) best = loc;
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < FRESH_MS) {
            callback.onResult(isSchoolNearer(best));
            return;
        }
        final Location fallback = best;

        // 2) 새로 한 번 받아 오기 (네트워크 위치가 빠르고 실내에서도 잘 잡힘)
        String provider = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER
                : lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER : null;
        if (provider == null) {
            callback.onResult(fallback != null ? isSchoolNearer(fallback) : null);
            return;
        }

        Handler handler = new Handler(Looper.getMainLooper());
        final boolean[] done = {false};
        final LocationListener[] holder = new LocationListener[1];
        Runnable timeout = () -> {
            if (done[0]) return;
            done[0] = true;
            if (holder[0] != null) lm.removeUpdates(holder[0]);
            callback.onResult(fallback != null ? isSchoolNearer(fallback) : null);
        };

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lm.getCurrentLocation(provider, null, ContextCompat.getMainExecutor(context), loc -> {
                if (done[0]) return;
                done[0] = true;
                handler.removeCallbacks(timeout);
                Location use = loc != null ? loc : fallback;
                callback.onResult(use != null ? isSchoolNearer(use) : null);
            });
        } else {
            holder[0] = new LocationListener() {
                @Override
                public void onLocationChanged(Location loc) {
                    if (done[0]) return;
                    done[0] = true;
                    handler.removeCallbacks(timeout);
                    lm.removeUpdates(this);
                    callback.onResult(isSchoolNearer(loc));
                }

                @Override
                public void onStatusChanged(String p, int status, Bundle extras) {}

                @Override
                public void onProviderEnabled(String p) {}

                @Override
                public void onProviderDisabled(String p) {}
            };
            lm.requestLocationUpdates(provider, 0L, 0f, holder[0], Looper.getMainLooper());
        }
        handler.postDelayed(timeout, TIMEOUT_MS);
    }

    private static boolean isSchoolNearer(Location loc) {
        float[] toStation = new float[1];
        float[] toSchool = new float[1];
        Location.distanceBetween(loc.getLatitude(), loc.getLongitude(), STATION_LAT, STATION_LNG, toStation);
        Location.distanceBetween(loc.getLatitude(), loc.getLongitude(), SCHOOL_LAT, SCHOOL_LNG, toSchool);
        return toSchool[0] < toStation[0];
    }
}
