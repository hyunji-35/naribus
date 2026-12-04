package com.example.shuttlebus;

import com.kakao.vectormap.LatLng;

import java.util.List;

/**
 * 버스 위치 좌표만 가지고
 *  1) 지금 어느 노선(폴리라인)을 타고 있는 중인지 추정하고,
 *  2) 그 노선 기준으로 얼마나 진행했는지(0~1) 계산하는 공용 유틸.
 *
 * 왕십리/한양대 두 Activity가 동일한 로직을 그대로 재사용한다.
 */
public class RouteProgressUtils {

    // 두 후보 노선의 "버스와의 최단 거리" 차이가 이 값(미터) 이상 나야만
    // 이전에 매칭돼 있던 노선에서 다른 노선으로 갈아탄 것으로 인정한다.
    // 값이 너무 작으면 노선이 겹치는 구간에서 값이 계속 흔들리고(flickering),
    // 너무 크면 실제로 노선이 바뀌었는데도 못 따라간다. 실측하면서 조정할 것.
    private static final double SWITCH_MARGIN_METERS = 8.0;

    private RouteProgressUtils() {}

    /**
     * candidateRoutes 중 busPos와 가장 가까운 노선의 인덱스를 반환한다.
     * previousRouteIndex(-1이면 "아직 없음")가 있으면 쉽게 안 바뀌도록(히스테리시스) 처리한다.
     */
    public static int matchBestRoute(LatLng busPos, List<List<LatLng>> candidateRoutes, int previousRouteIndex) {
        if (candidateRoutes == null || candidateRoutes.isEmpty()) return -1;

        double[] dists = new double[candidateRoutes.size()];
        for (int i = 0; i < candidateRoutes.size(); i++) {
            dists[i] = minDistanceToRoute(busPos, candidateRoutes.get(i));
        }

        int bestIdx = 0;
        for (int i = 1; i < dists.length; i++) {
            if (dists[i] < dists[bestIdx]) bestIdx = i;
        }

        if (previousRouteIndex >= 0 && previousRouteIndex < dists.length) {
            // 이전 노선이 "충분히" 더 멀어지지 않았다면 그대로 유지
            if (dists[previousRouteIndex] <= dists[bestIdx] + SWITCH_MARGIN_METERS) {
                return previousRouteIndex;
            }
        }
        return bestIdx;
    }

    /** routePoints 위에서 busPos와 가장 가까운 지점까지의 "누적 이동 거리 비율"(0~1) */
    public static float calcProgress(LatLng busPos, List<LatLng> routePoints) {
        if (routePoints == null || routePoints.size() < 2) return 0f;

        int nearestIdx = 0;
        double minDist = Double.MAX_VALUE;
        for (int i = 0; i < routePoints.size(); i++) {
            double d = distanceMeters(busPos, routePoints.get(i));
            if (d < minDist) {
                minDist = d;
                nearestIdx = i;
            }
        }

        double traveled = 0;
        double total = 0;
        for (int i = 1; i < routePoints.size(); i++) {
            double seg = distanceMeters(routePoints.get(i - 1), routePoints.get(i));
            total += seg;
            if (i <= nearestIdx) traveled += seg;
        }

        return total == 0 ? 0f : (float) (traveled / total);
    }

    /** 노선 첫 점부터 각 점까지의 누적 거리(m). 마지막 값 = 노선 전체 길이 */
    public static double[] cumulativeMeters(List<LatLng> route) {
        double[] cum = new double[route.size()];
        for (int i = 1; i < route.size(); i++) {
            cum[i] = cum[i - 1] + distanceMeters(route.get(i - 1), route.get(i));
        }
        return cum;
    }

    /** route 위에서 target과 가장 가까운 점의 누적 거리(m) (정류장 위치를 노선 위 거리로 바꿀 때 사용) */
    public static double alongOfNearestPoint(LatLng target, List<LatLng> route, double[] cum) {
        int nearest = 0;
        double min = Double.MAX_VALUE;
        for (int i = 0; i < route.size(); i++) {
            double d = distanceMeters(target, route.get(i));
            if (d < min) {
                min = d;
                nearest = i;
            }
        }
        return cum[nearest];
    }

    /**
     * 버스 위치를 노선 위에 투영해서 "노선 첫 점부터 몇 m 지점인지"를 구한다.
     * 순환 노선처럼 같은 길을 두 번 지나는 구간에서는 직전 값(previousMeters, 없으면 -1)과
     * 가장 가까운 후보를 골라서 값이 엉뚱하게 튀지 않게 한다.
     */
    public static double projectAlong(LatLng p, List<LatLng> route, double[] cum, double previousMeters) {
        double kx = 111320 * Math.cos(Math.toRadians(p.getLatitude()));
        double ky = 110540;
        int n = route.size() - 1;
        if (n < 1) return 0;
        double[] along = new double[n];
        double[] dist = new double[n];
        double minDist = Double.MAX_VALUE;

        for (int i = 0; i < n; i++) {
            LatLng a = route.get(i);
            LatLng b = route.get(i + 1);
            double ax = (a.getLongitude() - p.getLongitude()) * kx;
            double ay = (a.getLatitude() - p.getLatitude()) * ky;
            double vx = (b.getLongitude() - a.getLongitude()) * kx;
            double vy = (b.getLatitude() - a.getLatitude()) * ky;
            double len2 = vx * vx + vy * vy;
            double t = len2 > 0 ? -(ax * vx + ay * vy) / len2 : 0;
            t = Math.max(0, Math.min(1, t));
            dist[i] = Math.hypot(ax + t * vx, ay + t * vy);
            along[i] = cum[i] + t * (cum[i + 1] - cum[i]);
            minDist = Math.min(minDist, dist[i]);
        }

        int best = -1;
        for (int i = 0; i < n; i++) {
            if (dist[i] > minDist + 20) continue; // 20m 여유 안의 후보만
            if (best < 0) {
                best = i;
            } else if (previousMeters < 0) {
                if (dist[i] < dist[best]) best = i;
            } else if (Math.abs(along[i] - previousMeters) < Math.abs(along[best] - previousMeters)) {
                best = i;
            }
        }
        return best >= 0 ? along[best] : 0;
    }

    private static double minDistanceToRoute(LatLng pos, List<LatLng> route) {
        double min = Double.MAX_VALUE;
        for (LatLng p : route) {
            double d = distanceMeters(pos, p);
            if (d < min) min = d;
        }
        return min;
    }

    private static double distanceMeters(LatLng a, LatLng b) {
        double earthRadius = 6371000; // 지구 반지름(m)
        double lat1 = Math.toRadians(a.getLatitude());
        double lat2 = Math.toRadians(b.getLatitude());
        double dLat = Math.toRadians(b.getLatitude() - a.getLatitude());
        double dLng = Math.toRadians(b.getLongitude() - a.getLongitude());
        double sinDLat = Math.sin(dLat / 2);
        double sinDLng = Math.sin(dLng / 2);
        double h = sinDLat * sinDLat + Math.cos(lat1) * Math.cos(lat2) * sinDLng * sinDLng;
        return 2 * earthRadius * Math.asin(Math.min(1, Math.sqrt(h)));
    }
}
