package com.example.driver.eta;

/** GPS가 한 번 측정한 위치 한 점. 값이 없는 항목은 NaN. */
public final class Fix {

    /** GPS가 준 측정 시각 (UTC 밀리초). 도착 예정 시각과 기록의 기준. */
    public final long tMillis;
    /** 부팅 뒤 흐른 시간(밀리초). 시계를 맞춰도 변하지 않아서 "몇 초 지났나"를 잴 때 쓴다. */
    public final long monoMillis;
    /** 이 점을 받은 순간의 폰 시계 (UTC 밀리초). GPS 시각과의 차이를 확인하려고 남긴다. */
    public final long phoneMillis;
    public final double lat;
    public final double lon;
    /** 위치 정확도(m) */
    public final double accuracyM;
    /** 속도(m/s) */
    public final double speedMps;
    /** 속도 정확도(m/s) */
    public final double speedAccuracyMps;
    /** 방향(도, 북쪽이 0) */
    public final double bearingDeg;

    public Fix(long tMillis, long monoMillis, long phoneMillis, double lat, double lon,
               double accuracyM, double speedMps, double speedAccuracyMps, double bearingDeg) {
        this.tMillis = tMillis;
        this.monoMillis = monoMillis;
        this.phoneMillis = phoneMillis;
        this.lat = lat;
        this.lon = lon;
        this.accuracyM = accuracyM;
        this.speedMps = speedMps;
        this.speedAccuracyMps = speedAccuracyMps;
        this.bearingDeg = bearingDeg;
    }

    public boolean hasAccuracy() { return !Double.isNaN(accuracyM); }
    public boolean hasSpeed() { return !Double.isNaN(speedMps); }
    public boolean hasSpeedAccuracy() { return !Double.isNaN(speedAccuracyMps); }
    public boolean hasBearing() { return !Double.isNaN(bearingDeg); }
}
