package com.example.driver.eta;

/**
 * 구간(leg) 하나의 경로선.
 *
 * 구간 = 한 노선의 "가는 길" 또는 "오는 길" 경로 하나. 예) 가는길_1 = 한양여대 → 왕십리역 (RouteCatalog).
 * 좌표는 달리는 순서대로 넣고, 첫 점은 출발 정류장, 마지막 점은 도착 정류장이다.
 * 버스·정류장의 위치는 모두 "진행거리(시작점부터 경로를 따라 잰 m)"로 나타낸다.
 */
public final class RouteLeg {

    /** 한 점을 경로선에 올린 결과. */
    public static final class Projection {
        /** 진행거리(m) */
        public final double progressM;
        /** 경로선까지의 거리(m) */
        public final double crossTrackM;
        /** 올라간 선분의 번호 (0부터) */
        public final int segmentIndex;

        Projection(double progressM, double crossTrackM, int segmentIndex) {
            this.progressM = progressM;
            this.crossTrackM = crossTrackM;
            this.segmentIndex = segmentIndex;
        }
    }

    public final String legId;
    public final String lineId;
    public final String name;
    /** 경로선 좌표를 고치면 v2, v3 ...으로 올린다. 기록에 함께 남는다. */
    public final String version;
    public final String startStopName;
    public final String endStopName;

    private final double[] lat;
    private final double[] lon;
    /** 시작점부터 각 점까지의 누적 거리(m) */
    private final double[] cum;
    /** 평면 좌표(m). 첫 점이 원점. */
    private final double[] x;
    private final double[] y;
    /** 선분마다 진행 방향(도, 북쪽 0, 동쪽 90). 길이가 0인 선분은 NaN */
    private final double[] heading;
    private final double mPerDegLat;
    private final double mPerDegLon;

    /** 진행 방향이 선분 방향과 이 각도(도)보다 크게 다르면 그 선분에는 올리지 않는다 (같은 자리를 반대로 지나는 회차 구간용) */
    private static final double HEADING_TOLERANCE_DEG = 100;
    /** 가장 가까운 거리와 이만큼(m) 안쪽으로 차이 나는 후보는 "비슷하게 가깝다"로 보고, 직전 진행거리에 가까운 쪽을 고른다 */
    private static final double TIE_M = 3;

    public RouteLeg(String legId, String lineId, String name, String version,
                    String startStopName, String endStopName, double[][] points) {
        if (points == null || points.length < 2) {
            throw new IllegalArgumentException("경로선은 점이 2개 이상이어야 한다: " + legId);
        }
        this.legId = legId;
        this.lineId = lineId;
        this.name = name;
        this.version = version;
        this.startStopName = startStopName;
        this.endStopName = endStopName;

        int n = points.length;
        lat = new double[n];
        lon = new double[n];
        cum = new double[n];
        x = new double[n];
        y = new double[n];
        for (int i = 0; i < n; i++) {
            lat[i] = points[i][0];
            lon[i] = points[i][1];
        }
        // 위도 1도 ≈ 111km, 경도 1도 ≈ 111km × cos(위도). 경로가 2~4km라 평면으로 봐도 오차가 작다.
        mPerDegLat = 111320.0;
        mPerDegLon = 111320.0 * Math.cos(Math.toRadians(lat[0]));
        for (int i = 0; i < n; i++) {
            x[i] = (lon[i] - lon[0]) * mPerDegLon;
            y[i] = (lat[i] - lat[0]) * mPerDegLat;
            cum[i] = i == 0 ? 0 : cum[i - 1] + Geo.distanceM(lat[i - 1], lon[i - 1], lat[i], lon[i]);
        }
        heading = new double[n - 1];
        for (int i = 0; i < n - 1; i++) {
            double dx = x[i + 1] - x[i];
            double dy = y[i + 1] - y[i];
            heading[i] = (dx == 0 && dy == 0) ? Double.NaN : (Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360;
        }
    }

    /** 경로선 전체 길이(m) */
    public double lengthM() {
        return cum[cum.length - 1];
    }

    public int pointCount() {
        return lat.length;
    }

    public double startLat() { return lat[0]; }
    public double startLon() { return lon[0]; }
    public double endLat() { return lat[lat.length - 1]; }
    public double endLon() { return lon[lon.length - 1]; }

    /** 경로선 전체에서 가장 가까운 지점을 찾는다. */
    public Projection project(double pLat, double pLon) {
        return project(pLat, pLon, 0, lengthM());
    }

    /**
     * 진행거리 [fromM, toM] 범위 안에서만 가장 가까운 지점을 찾는다.
     * 달리는 중에는 "직전 위치의 조금 뒤 ~ 앞쪽 일정 거리"만 보게 해서,
     * 길이 굽어 가까워 보이는 엉뚱한 구간으로 위치가 튀는 것을 막는다.
     */
    public Projection project(double pLat, double pLon, double fromM, double toM) {
        double total = lengthM();
        double lo = Math.max(0, Math.min(fromM, total));
        double hi = Math.max(lo, Math.min(toM, total));

        double px = (pLon - lon[0]) * mPerDegLon;
        double py = (pLat - lat[0]) * mPerDegLat;

        double bestDist = Double.MAX_VALUE;
        double bestProgress = lo;
        int bestSeg = 0;

        for (int i = 0; i < lat.length - 1; i++) {
            double segStart = cum[i];
            double segEnd = cum[i + 1];
            if (segEnd < lo || segStart > hi) continue;
            double segLen = segEnd - segStart;

            double dx = x[i + 1] - x[i];
            double dy = y[i + 1] - y[i];
            double lenSq = dx * dx + dy * dy;
            double t = lenSq == 0 ? 0 : ((px - x[i]) * dx + (py - y[i]) * dy) / lenSq;

            // 선분 안, 그리고 허용 범위 [lo, hi] 안으로 제한
            double tMin = segLen == 0 ? 0 : Math.max(0, (lo - segStart) / segLen);
            double tMax = segLen == 0 ? 0 : Math.min(1, (hi - segStart) / segLen);
            t = Math.max(tMin, Math.min(tMax, t));

            double qx = x[i] + t * dx;
            double qy = y[i] + t * dy;
            double dist = Math.hypot(px - qx, py - qy);
            if (dist < bestDist) {
                bestDist = dist;
                bestProgress = segStart + t * segLen;
                bestSeg = i;
            }
        }
        return new Projection(bestProgress, bestDist, bestSeg);
    }

    /**
     * 진행 방향까지 보고 [fromM, toM] 범위 안에서 경로선에 올린다.
     *
     * 오는길_1의 회차처럼 같은 도로를 올라갔다 내려오는 구간은 위치만으로는 어느 쪽인지 모른다.
     *   1) bearingDeg가 있으면(달리는 중) 방향이 맞는 선분만 본다. 맞는 선분이 없으면 전부 본다.
     *   2) 거의 같은 거리(3m 안)인 후보가 여럿이면 preferM(직전 진행거리)에 가까운 쪽을 고른다.
     *
     * @param bearingDeg GPS 진행 방향. 모르거나 서 있으면 NaN
     * @param preferM    직전 진행거리
     */
    public Projection project(double pLat, double pLon, double fromM, double toM, double bearingDeg, double preferM) {
        double total = lengthM();
        double lo = Math.max(0, Math.min(fromM, total));
        double hi = Math.max(lo, Math.min(toM, total));
        double px = (pLon - lon[0]) * mPerDegLon;
        double py = (pLat - lat[0]) * mPerDegLat;

        int nSeg = lat.length - 1;
        double[] segDist = new double[nSeg];
        double[] segProg = new double[nSeg];
        boolean[] inRange = new boolean[nSeg];
        boolean[] dirOk = new boolean[nSeg];
        double bestAll = Double.MAX_VALUE;
        double bestOk = Double.MAX_VALUE;

        for (int i = 0; i < nSeg; i++) {
            double segStart = cum[i];
            double segEnd = cum[i + 1];
            if (segEnd < lo || segStart > hi) continue;
            double segLen = segEnd - segStart;
            double dx = x[i + 1] - x[i];
            double dy = y[i + 1] - y[i];
            double lenSq = dx * dx + dy * dy;
            double t = lenSq == 0 ? 0 : ((px - x[i]) * dx + (py - y[i]) * dy) / lenSq;
            double tMin = segLen == 0 ? 0 : Math.max(0, (lo - segStart) / segLen);
            double tMax = segLen == 0 ? 0 : Math.min(1, (hi - segStart) / segLen);
            t = Math.max(tMin, Math.min(tMax, t));
            double dist = Math.hypot(px - (x[i] + t * dx), py - (y[i] + t * dy));
            inRange[i] = true;
            segDist[i] = dist;
            segProg[i] = segStart + t * segLen;
            dirOk[i] = Double.isNaN(bearingDeg) || Double.isNaN(heading[i])
                    || angleDiff(bearingDeg, heading[i]) <= HEADING_TOLERANCE_DEG;
            if (dist < bestAll) bestAll = dist;
            if (dirOk[i] && dist < bestOk) bestOk = dist;
        }
        if (bestAll == Double.MAX_VALUE) {
            // 범위 안에 선분이 없음 (범위가 경로 끝 밖): 범위 끝 점까지의 거리
            double[] q = pointAt(lo);
            return new Projection(lo, Geo.distanceM(pLat, pLon, q[0], q[1]), 0);
        }
        boolean useOk = bestOk != Double.MAX_VALUE;
        double best = useOk ? bestOk : bestAll;

        int pick = -1;
        double pickGap = Double.MAX_VALUE;
        for (int i = 0; i < nSeg; i++) {
            if (!inRange[i] || (useOk && !dirOk[i])) continue;
            if (segDist[i] > best + TIE_M) continue;
            double gap = Math.abs(segProg[i] - preferM);
            if (gap < pickGap) {
                pickGap = gap;
                pick = i;
            }
        }
        return new Projection(segProg[pick], segDist[pick], pick);
    }

    private static double angleDiff(double a, double b) {
        double d = Math.abs(a - b) % 360;
        return d > 180 ? 360 - d : d;
    }

    /** 출발 정류장(승차 위치)까지의 직선거리(m) */
    public double distanceToStartM(double pLat, double pLon) {
        return Geo.distanceM(pLat, pLon, startLat(), startLon());
    }

    /** 도착 정류장까지의 직선거리(m) */
    public double distanceToEndM(double pLat, double pLon) {
        return Geo.distanceM(pLat, pLon, endLat(), endLon());
    }

    /** 진행거리에 해당하는 좌표 {위도, 경도}. 시험용. */
    public double[] pointAt(double progressM) {
        double p = Math.max(0, Math.min(progressM, lengthM()));
        for (int i = 0; i < cum.length - 1; i++) {
            if (p <= cum[i + 1]) {
                double segLen = cum[i + 1] - cum[i];
                double t = segLen == 0 ? 0 : (p - cum[i]) / segLen;
                return new double[]{lat[i] + t * (lat[i + 1] - lat[i]), lon[i] + t * (lon[i + 1] - lon[i])};
            }
        }
        return new double[]{endLat(), endLon()};
    }
}
