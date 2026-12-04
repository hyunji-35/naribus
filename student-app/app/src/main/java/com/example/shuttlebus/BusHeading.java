package com.example.shuttlebus;

import com.kakao.vectormap.LatLng;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ▶ 버스가 지금 "화면에서 어느 방향으로 가고 있는지"(각도)를 구한다.
 *
 *   - 각도는 GPS 흔들림 대신 버스가 지나고 있는 노선 구간의 방향을 쓴다.
 *     그래서 노선이 꺾이는 곳을 지나면 버스도 그 각도로 꺾인다.
 *   - 노선을 정방향/역방향 중 어느 쪽으로 도는지는 버스가 실제로 움직인 쪽으로 판단한다.
 *     (기사님마다 반대로 도는 경우가 있어도 맞게 나온다)
 *   - 버스가 거의 안 움직이면(정차 중) 직전 각도를 그대로 유지한다.
 *
 *   반환 각도: 화면 기준, 0 = 오른쪽(동쪽), 90 = 아래(남쪽), 180 = 왼쪽(서쪽), -90 = 위(북쪽)
 */
public class BusHeading {

    /** 이만큼(m) 이상 움직였을 때만 "움직였다"고 본다 (GPS 흔들림 무시) */
    private static final double MIN_MOVE_M = 3;
    /** 노선에서 이보다(m) 멀리 떨어져 있으면 노선 방향 대신 실제 움직인 방향을 쓴다 */
    private static final double MAX_ROUTE_DIST_M = 40;

    private final List<List<LatLng>> routes;
    private final Map<String, LatLng> lastMovedPos = new HashMap<>();
    private final Map<String, Double> lastHeading = new HashMap<>();

    public BusHeading(List<List<LatLng>> routes) {
        this.routes = routes;
    }

    /** 새 위치를 받아서 그 버스의 화면 각도(도)를 돌려준다 */
    public double update(String busId, LatLng pos) {
        double kx = 111320 * Math.cos(Math.toRadians(pos.getLatitude()));
        double ky = 110540;

        // 1) 실제로 움직인 방향 (동쪽 +x, 북쪽 +y, 단위 m)
        LatLng prev = lastMovedPos.get(busId);
        double mx = 0, my = 0;
        boolean moved = false;
        if (prev == null) {
            lastMovedPos.put(busId, pos);
        } else {
            mx = (pos.getLongitude() - prev.getLongitude()) * kx;
            my = (pos.getLatitude() - prev.getLatitude()) * ky;
            moved = Math.hypot(mx, my) >= MIN_MOVE_M;
            if (moved) lastMovedPos.put(busId, pos);
        }

        // 2) 가장 가까운 노선 구간의 방향
        double bestDist = Double.MAX_VALUE, tx = 0, ty = 0;
        for (List<LatLng> route : routes) {
            for (int i = 0; i + 1 < route.size(); i++) {
                LatLng a = route.get(i);
                LatLng b = route.get(i + 1);
                double ax = (a.getLongitude() - pos.getLongitude()) * kx;
                double ay = (a.getLatitude() - pos.getLatitude()) * ky;
                double vx = (b.getLongitude() - a.getLongitude()) * kx;
                double vy = (b.getLatitude() - a.getLatitude()) * ky;
                double len2 = vx * vx + vy * vy;
                if (len2 <= 0) continue;
                double t = Math.max(0, Math.min(1, -(ax * vx + ay * vy) / len2));
                double d = Math.hypot(ax + t * vx, ay + t * vy);
                if (d < bestDist) {
                    bestDist = d;
                    tx = vx;
                    ty = vy;
                }
            }
        }

        Double previous = lastHeading.get(busId);
        double dirX, dirY;
        if (bestDist <= MAX_ROUTE_DIST_M) {
            dirX = tx;
            dirY = ty;
            // 정방향/역방향: 실제 움직인 방향(없으면 직전 각도)과 같은 쪽으로 맞춘다
            double refX, refY;
            if (moved) {
                refX = mx;
                refY = my;
            } else if (previous != null) {
                refX = Math.cos(Math.toRadians(previous));
                refY = -Math.sin(Math.toRadians(previous)); // 화면 각도 → 북쪽 +y 로 변환
            } else {
                refX = dirX;
                refY = dirY;
            }
            if (dirX * refX + dirY * refY < 0) {
                dirX = -dirX;
                dirY = -dirY;
            }
        } else if (moved) {
            // 노선에서 멀리 벗어남 → 실제 움직인 방향 사용
            dirX = mx;
            dirY = my;
        } else {
            return previous != null ? previous : 180; // 정보 없음 → 직전 각도 (처음이면 그림 원래 방향인 왼쪽)
        }

        double heading = Math.toDegrees(Math.atan2(-dirY, dirX)); // 화면은 y가 아래로 증가
        lastHeading.put(busId, heading);
        return heading;
    }
}
