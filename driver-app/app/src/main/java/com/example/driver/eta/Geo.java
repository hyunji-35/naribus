package com.example.driver.eta;

/** 위도·경도 거리 계산. 안드로이드에 의존하지 않는다. */
public final class Geo {

    private static final double EARTH_RADIUS_M = 6371008.8;

    private Geo() {}

    /** 두 지점 사이의 거리(m). 하버사인 공식. */
    public static double distanceM(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dLat = p2 - p1;
        double dLon = Math.toRadians(lon2 - lon1);
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(p1) * Math.cos(p2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1.0, Math.sqrt(h)));
    }
}
