package com.example.driver.eta;

import java.util.Arrays;

/**
 * 경로선 하나 위에서 버스를 따라가는 것. 이동 하나(가는 길 또는 오는 길) 동안 후보 경로마다 하나씩 둔다.
 *
 *   진행거리 = 경로선에 올린 값의 누적 최대 (버스는 뒤로 가지 않는다)
 *   자취     = (시각, 진행거리)를 시간 순으로 쌓은 것. 토막 경계를 언제 지났는지 직선으로 나눠 구한다
 *             (노트북 5단계 [10]과 같은 방법)
 *   가까움   = 경로선까지 거리를 부드럽게 한 값. 어느 경로로 가는지 고르는 데 쓴다
 */
final class LegProgress {

    final RouteLeg leg;
    final SegmentCatalog.RouteSegments segs;

    double progressM;
    /** 경로선까지 거리의 지수평균. 처음엔 NaN */
    double xtEma = Double.NaN;
    /** 마지막으로 올린 결과 */
    RouteLeg.Projection last;

    /** 직전 정상 점의 시각과, 다듬기 전 진행거리 (도착 경계를 넘은 시각을 나눌 때 씀) */
    long lastRawT;
    double lastRawProgressM;

    private long[] trackT = new long[256];
    private double[] trackP = new double[256];
    private int trackN;

    LegProgress(RouteLeg leg) {
        this.leg = leg;
        this.segs = SegmentCatalog.forRoute(leg.legId);
    }

    /** 이동 시작: 출발 시각에 진행거리 startM (보통 0) */
    void reset(long departT, double startM) {
        progressM = startM;
        xtEma = Double.NaN;
        last = null;
        lastRawT = departT;
        lastRawProgressM = startM;
        trackN = 0;
        addTrack(departT, startM);
    }

    /** 직전 진행거리 뒤 behindM ~ 앞 aheadM 안에서 경로선에 올린다 */
    RouteLeg.Projection project(double lat, double lon, double behindM, double aheadM, double bearingDeg) {
        last = leg.project(lat, lon, progressM - behindM, progressM + aheadM, bearingDeg, progressM);
        xtEma = Double.isNaN(xtEma) ? last.crossTrackM : 0.7 * xtEma + 0.3 * last.crossTrackM;
        return last;
    }

    /** 경로선 위의 정상 점: 진행거리를 갱신하고 자취에 남긴다 */
    void accept(long t, double rawProgressM) {
        progressM = Math.max(progressM, rawProgressM);
        addTrack(t, progressM);
        lastRawT = t;
        lastRawProgressM = rawProgressM;
    }

    /** 이동이 끝났을 때: 도착 시각에 경로 끝(마지막 토막 끝)에 있었다고 자취를 닫는다 (노트북과 같음) */
    void closeAt(long arriveT) {
        double end = segs == null ? progressM : Math.max(progressM, segs.endM);
        addTrack(arriveT, end);
    }

    private void addTrack(long t, double p) {
        if (trackN > 0 && t <= trackT[trackN - 1]) return;
        if (trackN == trackT.length) {
            trackT = Arrays.copyOf(trackT, trackN * 2);
            trackP = Arrays.copyOf(trackP, trackN * 2);
        }
        trackT[trackN] = t;
        trackP[trackN] = p;
        trackN++;
    }

    /**
     * 진행거리 boundaryM를 처음 지난 시각. 앞뒤 두 기록 사이를 진행거리 비율로 나눈다.
     * 아직 안 지났으면 0.
     */
    long crossingTime(double boundaryM) {
        if (trackN == 0) return 0;
        if (trackP[0] >= boundaryM) return trackT[0];
        for (int k = 1; k < trackN; k++) {
            if (trackP[k] >= boundaryM) {
                double p0 = trackP[k - 1];
                double p1 = trackP[k];
                double w = p1 > p0 ? (boundaryM - p0) / (p1 - p0) : 0;
                return Math.round(trackT[k - 1] + w * (trackT[k] - trackT[k - 1]));
            }
        }
        return 0;
    }

    /** 지금 든 토막 번호 */
    int segmentIndex() {
        return segs == null ? 0 : segs.indexAt(progressM);
    }

    /** 지금 토막에 들어온 시각 */
    long segmentEntryTime(int j, long departT) {
        if (segs == null || j <= 0) return departT;
        long t = crossingTime(segs.startM[j]);
        return t > 0 ? t : departT;
    }

    /**
     * 끝난 이동의 토막마다 들어간 시각. 마지막 토막이 끝난 시각 = arriveT.
     * @return 길이 = 토막 수 + 1 (마지막 값 = 도착). 경계를 못 지난 토막이 있으면 null
     */
    long[] segmentBoundaryTimes(long departT, long arriveT) {
        if (segs == null) return null;
        int n = segs.size();
        long[] e = new long[n + 1];
        e[0] = departT;
        for (int j = 1; j < n; j++) {
            long t = crossingTime(segs.startM[j]);
            if (t <= 0) return null;
            e[j] = Math.max(t, e[j - 1]);
        }
        e[n] = arriveT;
        if (arriveT < e[n - 1]) return null;
        return e;
    }
}
