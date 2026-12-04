package com.example.driver.eta;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * 위치가 들어올 때마다 버스의 운행 상태를 판정하고, 끝난 이동의 토막 시간을 잰다. 안드로이드에 의존하지 않는다.
 *
 * 기사님은 버튼을 하루에 두 번(출근 때 시작, 퇴근 때 종료)만 누른다.
 * 그 사이에는 이 클래스가 위치만 보고 아래 순서로 상태를 돌린다.
 *
 *   대기 ──(경로선을 따라 100m 넘게 전진)──▶ 가는 중 ──(도착 뒤 정류장을 떠남)──▶ 복귀 중 ──(학교 구역 진입)──▶ 대기
 *
 *   대기      : 학교 구역(승차 위치 반경 150m) 안.
 *   가는 중   : 운행 번호를 발급하고 진행거리·노선 이탈·도착을 판정. 왕십리역 ETA가 나온다.
 *   복귀 중   : 학교로 돌아오는 중. 학교 도착 ETA가 나온다 (오는 길).
 *   운행 아님 : 어느 쪽도 아님 (주유·식사·차고지 이동, 또는 앱을 막 켜서 아직 모르는 상태).
 *
 * 경로 고르기: 가는 길·오는 길마다 경로선이 두 개다(RouteCatalog). 둘 다 따라가면서, 다른 쪽이 계속 더 가까우면
 * 그쪽으로 바꾼다. 갈라지기 전에는 두 선이 겹쳐 있어서 기본 경로(_1)로 계산한다 (노트북과 같음).
 *
 * 실제 시각 (노트북 5장과 같은 정의. ETA가 맞히려는 정답이자, 토막 시간을 재는 기준)
 *   학교 출발 = 운행으로 확정되기 전 마지막으로 서 있던 시각
 *   역 도착   = 도착 경계(역 30m 앞)를 지난 뒤 처음 선 시각
 *   역 출발   = 역을 떠나기 전, 역 자리(67m) 안에서 마지막으로 서 있던 시각
 *   학교 도착 = 학교 구역에 들어온 뒤 첫 정차. 그 정차가 학교 자리(25m) 밖이면 13.2분 안에 25m 안에 다시 설 때 그 시각
 *
 * 끝난 이동은 TripRecord(토막마다 걸린 초)로 만들어 Snapshot.learned로 내보낸다. 앱이 DB에 저장하고 다음 ETA에 쓴다.
 * 배울 재료에서 빼는 이동 (노트북 3-5에서 정한 것)
 *   가는 길: 노선 이탈이 있었던 운행 (월요일 18:20 한양대역·마장역 운행처럼 역에 안 간 운행 포함), 출발 시각을 모르는 운행
 *   오는 길: 정류장 350m 밖에서 경로밖(21.4m 넘게 떨어짐)에 3분 넘게 있던 오는 길 (밤 주유처럼 노선 밖에 선 경우)
 */
public final class TripTracker {

    public enum State {
        WAITING("waiting", "대기", "W"),
        OUTBOUND("outbound", "가는 중", "O"),
        RETURNING("returning", "복귀 중", "R"),
        INACTIVE("inactive", "운행 아님", "I");

        /** DB에 쓰는 값 */
        public final String code;
        /** 화면에 보여주는 말 */
        public final String label;
        /** 기록 한 줄에 쓰는 한 글자 */
        public final String letter;

        State(String code, String label, String letter) {
            this.code = code;
            this.label = label;
            this.letter = letter;
        }
    }

    /** 계산에 그대로 쓴 점 */
    public static final String FLAG_OK = "";
    /** 정확도가 나빠서 계산에서 뺀 점 */
    public static final String FLAG_BAD_ACCURACY = "A";
    /** 시각이 직전 점과 같거나 더 일러서 뺀 점 */
    public static final String FLAG_BAD_TIME = "T";
    /** 직전 점에서 너무 멀리 튀어서 뺀 점 */
    public static final String FLAG_JUMP = "J";
    /** 정차 중 떨림으로 보고 직전 위치를 유지한 점 */
    public static final String FLAG_HOLD = "S";

    /** 운행(가는 길) 한 번의 기록 */
    public static final class Trip {
        public String id;
        public String busId;
        /** 지금(또는 마지막으로) 고른 경로. 예) 가는길_1 */
        public String legId;
        public String routeVersion;
        public String configVersion;
        /** 확정되기 직전의 상태 (waiting / returning / inactive) */
        public String fromState;
        /** 승차 위치 20m 뒤 경계를 지난 시각. 모르면 0 */
        public long startMillis;
        /** 시작 시각을 아는지. false면 중간에 합류한 운행 */
        public boolean startKnown;
        /** 학교 출발 시각 (확정 전 마지막으로 서 있던 시각). 모르면 0 */
        public long departMillis;
        /** "가는 중"으로 확정한 시각 */
        public long confirmMillis;
        /** 확정한 순간의 진행거리(m) */
        public double confirmProgressM;
        /** 도착 경계(역 30m 앞)를 지난 시각. 아직이면 0 */
        public long arriveMillis;
        /** 도착 경계를 지난 앞뒤 두 점의 시간 간격(ms). 크면 도착 시각이 부정확하다 */
        public long arriveGapMillis;
        /** 역 도착: 도착 경계를 지난 뒤 처음 선 시각. 아직이면 0 */
        public long stationArriveMillis;
        /** 역 출발: 떠나기 전 역 자리 안에서 마지막으로 서 있던 시각. 아직이면 0 */
        public long stationDepartMillis;
        /** 운행이 끝난 시각. 진행 중이면 0 */
        public long endMillis;
        /** completed / off_route_timeout / returned_to_school / service_stop */
        public String endReason;
        /** 이 운행 중에 노선 이탈이 있었는지. 있었으면 배울 재료에서 뺀다 */
        public boolean hadOffRoute;
        /** 토막 시간을 과거 기록으로 남겼는지 */
        public boolean learned;

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("busId", busId);
            m.put("legId", legId);
            m.put("routeVersion", routeVersion);
            m.put("configVersion", configVersion);
            m.put("fromState", fromState);
            m.put("startKnown", startKnown);
            if (startMillis > 0) m.put("startMillis", startMillis);
            if (departMillis > 0) m.put("departMillis", departMillis);
            m.put("confirmMillis", confirmMillis);
            m.put("confirmProgressM", Math.round(confirmProgressM * 10) / 10.0);
            if (arriveMillis > 0) {
                m.put("arriveMillis", arriveMillis);
                m.put("arriveGapMillis", arriveGapMillis);
            }
            if (stationArriveMillis > 0) m.put("stationArriveMillis", stationArriveMillis);
            if (stationDepartMillis > 0) m.put("stationDepartMillis", stationDepartMillis);
            if (endMillis > 0) m.put("endMillis", endMillis);
            if (endReason != null) m.put("endReason", endReason);
            m.put("hadOffRoute", hadOffRoute);
            m.put("learned", learned);
            return m;
        }
    }

    /** 상태가 바뀐 순간 등, 기록에 남길 일 */
    public static final class Event {
        public final String type;
        public final long tMillis;
        public final Map<String, Object> data = new LinkedHashMap<>();

        Event(String type, long tMillis) {
            this.type = type;
            this.tMillis = tMillis;
        }

        Event put(String key, Object value) {
            if (value != null) data.put(key, value);
            return this;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", type);
            m.put("t", tMillis);
            m.putAll(data);
            return m;
        }
    }

    /** 점 하나를 처리한 결과 */
    public static final class Snapshot {
        /** FLAG_* 중 하나 */
        public String flag = FLAG_OK;
        /** 이 점을 계산에 썼는지 (FLAG_OK 또는 FLAG_HOLD) */
        public boolean used;
        public State state;
        /** 지금 서 있나 (느린 점 2개 연속) */
        public boolean standing;
        /** 계산에 쓴 위치 (떨림을 거른 뒤) */
        public double lat;
        public double lon;
        /** 경로선까지의 거리(m). 경로선이 없으면 NaN */
        public double crossTrackM = Double.NaN;
        /** 이 호차 번호. 0 = 1호차, 1 = 2호차 */
        public int bus;

        // ----- 가는 길 (가는 중일 때만) -----
        /** 진행 중인 운행 번호. 없으면 null */
        public String tripId;
        /** 운행 번호의 시각 부분(HHmmss). 기록 한 줄에 쓴다. 복귀 중이면 오는 길 번호 */
        public String tripKey;
        /** 지금 고른 경로. 예) 가는길_1 */
        public String legId;
        /** 진행거리(m) */
        public double progressM = Double.NaN;
        /** 도착 경계까지 남은 거리(m) */
        public double remainingM = Double.NaN;
        public boolean offRoute;
        public boolean arrived;
        /** 지금 토막 번호, 그 토막에 들어온 뒤 흐른 초 */
        public int segIndex = -1;
        public double segElapsedSec = Double.NaN;
        /** 출발 시각 (하루 중 몇 분째). ETA 계산에 쓴다 */
        public int startMin;
        /** 가는 길 "곧 도착": 마지막 정차 토막을 지났다 */
        public boolean soon;

        // ----- 오는 길 (역을 떠나 학교에 도착할 때까지) -----
        public boolean backActive;
        public String backTripId;
        public String backLegId;
        public double backProgressM = Double.NaN;
        public int backSegIndex = -1;
        public double backSegElapsedSec = Double.NaN;
        public int backStartMin;
        /** 학교 구역에 들어옴 (도착 정차를 기다리는 중) */
        public boolean backInSchoolZone;
        /** 노선 밖에 1분 넘게 있는 중 (주유 등) */
        public boolean backOffRoute;

        /** 이번 점에서 생긴 일 */
        public List<Event> events = Collections.emptyList();
        /** 이번 점에서 내용이 바뀐 운행 기록. 없으면 null */
        public Trip tripChanged;
        /** 이번 점에서 끝나서 배울 재료가 된 이동 (보통 비어 있음) */
        public List<TripRecord> learned = Collections.emptyList();
    }

    /** 오는 길 하나 */
    private static final class Back {
        String id;
        long departT;
        int startMin;
        final List<LegProgress> cands = new ArrayList<>();
        int best;
        long lastMono;
        /** 정류장 350m 밖에서 경로밖에 있던 시간(초) 합 */
        double offSec;
        /** 지금 경로밖에 이어서 있는 시간(초) */
        double offRunSec;
        boolean inZone;
        long zoneT;
        long firstStopT;
    }

    private final EtaConfig cfg;
    private final RouteCatalog.Line line;
    /** 기본 가는 길 경로선 (학교 구역·운행 시작 판정에 쓴다) */
    private final RouteLeg leg;
    private final String busId;
    private final int busIndex;

    private State state = State.INACTIVE;

    // 직전에 계산에 쓴 점
    private boolean hasPrev;
    private long prevT;
    private long prevMono;
    private double prevLat;
    private double prevLon;
    private boolean prevSlow;
    private boolean standingNow;

    // 가는 중이 아닐 때: 경로선 위에서 앞으로 나아간 자취 {시각, 진행거리}. 진행거리가 커지는 순서로만 쌓인다.
    private final List<double[]> run = new ArrayList<>();
    private long runLastMono;
    /** 가는 중이 아닐 때 마지막으로 서 있던 시각 (학교 출발 시각 후보) */
    private long lastIdleStandT;
    /** 최근 점들의 {시각, 느림(0/1)}. 운행이 확정되기 전 부분의 "서 있나"를 알려고 남긴다 */
    private final ArrayDeque<long[]> recentFixes = new ArrayDeque<>();

    // 가는 중일 때
    private Trip trip;
    private final List<LegProgress> outCands = new ArrayList<>();
    private int outBest;
    private long departT;
    private boolean departKnown;
    private int departMin;
    private long lastGoodMono;
    private long arriveCandidateT;
    private long arriveCandidateGap;
    private boolean offRoute;
    private long offSinceMono;
    private long offRouteStartMono;
    private long backSinceMono;
    private double backStartProgressM;
    private boolean arrived;
    private long leaveSinceMono;
    private long leaveSinceT;
    private int offCount;
    private int backCount;
    private int leaveCount;
    /** 도착한 뒤 정류장 30m 안쪽에 실제로 들어온 적이 있는지 */
    private boolean nearStopSeen;
    /** 이번 운행의 점마다 {시각, 느림} (지금 토막 D 표본을 만들 때 "서 있나"에 씀) */
    private long[] fixT = new long[512];
    private boolean[] fixSlow = new boolean[512];
    private int fixN;

    // 오는 길
    private Back back;

    /** "이어짐"으로 인정하는 최소 점 개수. 두 점만으로 시간 조건이 채워지는 것을 막는다. */
    private static final int MIN_CONSECUTIVE_FIXES = 3;
    /** 이 속도(m/s) 이상일 때만 GPS 진행 방향을 믿는다 */
    private static final double BEARING_MIN_SPEED_MPS = 2.0;
    /** D 표본을 만들 때 10초 점에 붙이는 GPS 점은 이 시간(ms) 안 (노트북 GPS_허용_ms) */
    private static final long STAND_MATCH_MILLIS = 4000;

    private static final TimeZone KST = TimeZone.getTimeZone("Asia/Seoul");
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("yyyyMMdd", Locale.US);
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HHmmss", Locale.US);

    /**
     * @param line 이 버스가 달리는 노선의 경로선 묶음. 아직 등록되지 않은 노선이면 null (상태는 계속 "운행 아님").
     */
    public TripTracker(EtaConfig cfg, RouteCatalog.Line line, String busId) {
        this.cfg = cfg;
        this.line = line;
        this.leg = line == null ? null : line.defaultOutbound();
        this.busId = busId;
        this.busIndex = busIndexOf(busId);
        dateFmt.setTimeZone(KST);
        timeFmt.setTimeZone(KST);
    }

    /** "..._2"로 끝나는 호차 = 1 (2호차), 나머지 = 0 */
    public static int busIndexOf(String busId) {
        return busId != null && busId.endsWith("_2") ? 1 : 0;
    }

    public State getState() { return state; }
    public Trip getTrip() { return trip; }
    /** 기본 가는 길 경로선 */
    public RouteLeg getLeg() { return leg; }

    /** 도착 판정 경계의 진행거리(m): 지금 고른 가는 길 경로의 도착 정류장 30m 앞 */
    public double arrivalBoundaryM() {
        RouteLeg l = bestOutLeg();
        return l == null ? Double.NaN : Math.max(0, l.lengthM() - cfg.arrivalBeforeStopM);
    }

    private RouteLeg bestOutLeg() {
        if (!outCands.isEmpty()) return outCands.get(outBest).leg;
        return leg;
    }

    /** 위치 한 점을 처리한다. */
    public Snapshot update(Fix f) {
        Snapshot s = new Snapshot();
        List<Event> events = new ArrayList<>();
        s.events = events;
        s.lat = f.lat;
        s.lon = f.lon;
        s.bus = busIndex;

        // ----- 1) 불량 위치 거르기 -----
        double lat = f.lat;
        double lon = f.lon;
        double impliedMps = Double.NaN;
        if (f.hasAccuracy() && f.accuracyM > cfg.maxAccuracyM) {
            s.flag = FLAG_BAD_ACCURACY;
        } else if (hasPrev) {
            long dtMono = f.monoMillis - prevMono;
            if (f.tMillis <= prevT || dtMono <= 0) {
                s.flag = FLAG_BAD_TIME;
            } else {
                double dist = Geo.distanceM(prevLat, prevLon, f.lat, f.lon);
                double dtSec = dtMono / 1000.0;
                impliedMps = dist / dtSec;
                if (impliedMps * 3.6 > cfg.maxJumpKmh) {
                    s.flag = FLAG_JUMP;
                } else {
                    double speed = f.hasSpeed() ? f.speedMps : impliedMps;
                    double noise = f.hasAccuracy() ? f.accuracyM : cfg.maxAccuracyM;
                    if (speed < cfg.stationarySpeedMps && dist < noise) {
                        // 서 있는 동안 GPS가 떨리는 것: 위치는 직전 값을 그대로 쓴다
                        s.flag = FLAG_HOLD;
                        lat = prevLat;
                        lon = prevLon;
                    }
                }
            }
        }

        s.used = FLAG_OK.equals(s.flag) || FLAG_HOLD.equals(s.flag);
        if (!s.used) {
            fillSnapshot(s, Double.NaN, f.tMillis);
            return s;
        }

        // 서 있나: 느린 점(2.24m/s 미만)이 2개 이어짐
        double speedNow = f.hasSpeed() ? f.speedMps : (Double.isNaN(impliedMps) ? 0 : impliedMps);
        boolean slow = speedNow < cfg.standSpeedMps;
        standingNow = slow && prevSlow;
        prevSlow = slow;
        s.standing = standingNow;

        hasPrev = true;
        prevT = f.tMillis;
        prevMono = f.monoMillis;
        prevLat = lat;
        prevLon = lon;
        s.lat = lat;
        s.lon = lon;

        // ----- 2) 상태 판정 -----
        if (leg == null) {
            fillSnapshot(s, Double.NaN, f.tMillis);
            return s;
        }

        double bearing = (f.hasBearing() && speedNow >= BEARING_MIN_SPEED_MPS) ? f.bearingDeg : Double.NaN;
        List<TripRecord> learned = new ArrayList<>();

        if (back != null) {
            handleBack(f, lat, lon, bearing, events, learned);
        }

        double crossTrack;
        if (state == State.OUTBOUND) {
            addTripFix(f.tMillis, slow);
            crossTrack = handleOutbound(f, lat, lon, bearing, s, events, learned);
        } else {
            rememberIdleFix(f.tMillis, slow);
            if (standingNow) lastIdleStandT = f.tMillis;
            crossTrack = handleIdle(f, lat, lon, s, events, learned);
        }
        if (!learned.isEmpty()) s.learned = learned;
        fillSnapshot(s, crossTrack, f.tMillis);
        return s;
    }

    /** 운행 종료 버튼을 눌렀을 때: 진행 중인 운행이 있으면 닫는다. */
    public Snapshot stop(long tMillis) {
        Snapshot s = new Snapshot();
        List<Event> events = new ArrayList<>();
        s.events = events;
        s.bus = busIndex;
        if (trip != null) {
            endTrip("service_stop", tMillis, s, events);
        }
        if (back != null) {
            events.add(new Event("return_drop", tMillis).put("trip", back.id).put("reason", "service_stop"));
            back = null;
        }
        if (state != State.INACTIVE) {
            events.add(new Event("state", tMillis).put("from", state.code).put("to", State.INACTIVE.code));
            state = State.INACTIVE;
        }
        run.clear();
        fillSnapshot(s, Double.NaN, tMillis);
        return s;
    }

    // ------------------------------------------------------------------
    // 가는 중이 아닐 때 (대기 / 복귀 중 / 운행 아님)
    // ------------------------------------------------------------------
    private double handleIdle(Fix f, double lat, double lon, Snapshot s, List<Event> events, List<TripRecord> learned) {
        RouteLeg.Projection g = leg.project(lat, lon);
        boolean nearRoute = g.crossTrackM <= cfg.offRouteM;
        boolean inSchool = leg.distanceToStartM(lat, lon) <= cfg.schoolZoneRadiusM;

        // 경로선 50m 안쪽을 유지하는 동안, 앞으로 나아간 자취를 쌓는다.
        if (!nearRoute) {
            run.clear();
        } else {
            if (!run.isEmpty()) {
                double[] last = run.get(run.size() - 1);
                double dtSec = Math.max(0, (f.monoMillis - runLastMono) / 1000.0);
                double maxStep = cfg.maxJumpKmh / 3.6 * dtSec + 30;
                if (g.progressM - last[1] > maxStep) {
                    // 한 번에 너무 멀리 건너뜀: 경로선의 다른 부분에 잘못 붙은 것이므로 자취를 새로 시작
                    run.clear();
                }
            }
            // 뒤로 물러난 만큼은 지운다. 그래서 자취는 항상 "가장 뒤였던 곳부터 지금까지"가 된다.
            while (!run.isEmpty() && run.get(run.size() - 1)[1] >= g.progressM) {
                run.remove(run.size() - 1);
            }
            run.add(new double[]{f.tMillis, g.progressM});
            runLastMono = f.monoMillis;
            if (run.size() > 600) {
                // 맨 앞(가장 뒤였던 곳)은 남기고 중간을 줄인다
                run.subList(1, 301).clear();
            }
        }

        // 운행 시작: 경로선을 따라 100m 넘게 나아감
        if (!run.isEmpty()) {
            double gain = g.progressM - run.get(0)[1];
            // 이미 도착 경계를 지난 자리에서는 새 운행을 잡지 않는다 (정류장 근처에서 GPS가 흔들리는 경우)
            if (gain > cfg.startConfirmGainM && g.progressM < leg.lengthM() - cfg.arrivalBeforeStopM) {
                long startT = crossingTime(cfg.startBoundaryM);
                boolean startKnown = startT > 0;
                if (startKnown || state == State.WAITING || cfg.midJoinEnabled) {
                    beginTrip(f, g, startT, s, events, learned);
                    return g.crossTrackM;
                }
            }
        }

        // 그 밖의 상태 전환
        if (inSchool) {
            setState(State.WAITING, f.tMillis, events);
        } else if (state == State.WAITING && !nearRoute) {
            // 학교 구역을 나갔는데 가는 길이 아님: 주유·식사·차고지 이동
            setState(State.INACTIVE, f.tMillis, events);
        }
        return g.crossTrackM;
    }

    /** 자취에서 진행거리 boundaryM를 마지막으로 넘은 시각. 자취가 그 뒤에서 시작했으면 0. */
    private long crossingTime(double boundaryM) {
        for (int i = run.size() - 2; i >= 0; i--) {
            double[] a = run.get(i);
            double[] b = run.get(i + 1);
            if (a[1] < boundaryM && b[1] >= boundaryM) {
                double ratio = (boundaryM - a[1]) / (b[1] - a[1]);
                return Math.round(a[0] + ratio * (b[0] - a[0]));
            }
        }
        return 0;
    }

    private void beginTrip(Fix f, RouteLeg.Projection g, long startT, Snapshot s, List<Event> events,
                           List<TripRecord> learned) {
        // 앞 오는 길이 아직 학교 도착을 못 정했으면 지금 정한다
        if (back != null) {
            if (back.firstStopT > 0) {
                finishBack(back.firstStopT, events, learned);
            } else {
                events.add(new Event("return_drop", f.tMillis).put("trip", back.id).put("reason", "next_trip"));
                back = null;
            }
        }

        Trip t = new Trip();
        Date d = new Date(f.tMillis);
        t.id = dateFmt.format(d) + "_" + busId + "_" + timeFmt.format(d);
        t.busId = busId;
        t.legId = leg.legId;
        t.routeVersion = leg.version;
        t.configVersion = cfg.version;
        t.fromState = state.code;
        t.startMillis = startT;
        t.startKnown = startT > 0;
        t.confirmMillis = f.tMillis;
        t.confirmProgressM = g.progressM;

        // 학교 출발 = 확정 전 마지막으로 서 있던 시각 (10분 안). 없으면 20m 경계를 지난 시각
        long ref = startT > 0 ? startT : f.tMillis;
        if (lastIdleStandT > 0 && lastIdleStandT <= ref && ref - lastIdleStandT <= 600_000L) {
            departT = lastIdleStandT;
            departKnown = true;
        } else if (startT > 0) {
            departT = startT;
            departKnown = true;
        } else {
            departT = f.tMillis;
            departKnown = false;
        }
        t.departMillis = departKnown ? departT : 0;
        departMin = minuteOfDay(departT);
        trip = t;

        outCands.clear();
        for (RouteLeg l : line.outbound) {
            LegProgress c = new LegProgress(l);
            c.reset(departT, 0);
            RouteLeg.Projection p0 = l.project(f.lat, f.lon, 0, g.progressM + cfg.windowAheadM, Double.NaN, g.progressM);
            c.accept(f.tMillis, p0.progressM);
            outCands.add(c);
        }
        outBest = 0;

        // 확정 전 점들의 "서 있나"도 D 표본에 쓰려고 옮겨 둔다
        fixN = 0;
        for (long[] r : recentFixes) {
            if (r[0] >= departT - STAND_MATCH_MILLIS) addTripFix(r[0], r[1] != 0);
        }

        lastGoodMono = f.monoMillis;
        arriveCandidateT = 0;
        offRoute = false;
        offSinceMono = 0;
        offRouteStartMono = 0;
        backSinceMono = 0;
        arrived = false;
        leaveSinceMono = 0;
        run.clear();

        events.add(new Event("trip_start", f.tMillis)
                .put("trip", t.id).put("leg", t.legId).put("startKnown", t.startKnown)
                .put("progressM", Math.round(g.progressM)));
        setState(State.OUTBOUND, f.tMillis, events);
        s.tripChanged = t;
    }

    // ------------------------------------------------------------------
    // 가는 중
    // ------------------------------------------------------------------
    private double handleOutbound(Fix f, double lat, double lon, double bearing, Snapshot s, List<Event> events,
                                  List<TripRecord> learned) {
        boolean inSchool = leg.distanceToStartM(lat, lon) <= cfg.schoolZoneRadiusM;
        LegProgress best = outCands.get(outBest);

        // 도착한 뒤: 정류장을 떠나면 복귀 중
        if (arrived) {
            double toStop = best.leg.distanceToEndM(lat, lon);
            if (standingNow) {
                if (trip.stationArriveMillis == 0) {
                    trip.stationArriveMillis = f.tMillis;     // 역 도착 = 도착 경계 뒤 첫 정차
                    s.tripChanged = trip;
                }
                if (toStop <= cfg.stationStopRadiusM) trip.stationDepartMillis = f.tMillis;  // 역 자리 안 마지막 정차
            }
            if (toStop <= cfg.arrivalBeforeStopM) nearStopSeen = true;
            // 정류장 가까이 온 적이 없으면(GPS가 튀어서 도착이 일찍 잡힌 경우) 아직 다가오는 중일 수 있다.
            // 그때는 두 배 거리만큼 멀어져야 떠난 것으로 본다.
            double leaveRadius = nearStopSeen ? cfg.stopLeaveRadiusM : cfg.stopLeaveRadiusM * 2;
            if (toStop > leaveRadius) {
                if (leaveSinceMono == 0) {
                    leaveSinceMono = f.monoMillis;
                    leaveSinceT = f.tMillis;
                    leaveCount = 0;
                }
                leaveCount++;
                if (leaveCount >= MIN_CONSECUTIVE_FIXES
                        && f.monoMillis - leaveSinceMono >= cfg.stopLeaveSec * 1000) {
                    long stationDepart = trip.stationDepartMillis > 0 ? trip.stationDepartMillis : leaveSinceT;
                    learnOutbound(f.tMillis, events, learned);
                    endTrip("completed", f.tMillis, s, events);
                    startBack(f, lat, lon, stationDepart, bearing, events);
                    setState(inSchool ? State.WAITING : State.RETURNING, f.tMillis, events);
                }
            } else {
                leaveSinceMono = 0;
            }
            return best.leg.project(lat, lon).crossTrackM;
        }

        // 경로선에 올리기: 직전 진행거리의 뒤 30m ~ 앞 300m. 수신이 끊겼거나 이탈 중이면 앞쪽을 넓힌다.
        double gapSec = Math.max(0, (f.monoMillis - lastGoodMono) / 1000.0 - 5);
        double ahead = cfg.windowAheadM + gapSec * cfg.windowGrowMps;
        double minXt = Double.MAX_VALUE;
        for (LegProgress c : outCands) {
            RouteLeg.Projection w = c.project(lat, lon, cfg.windowBehindM, ahead, bearing);
            minXt = Math.min(minXt, w.crossTrackM);
        }
        best = chooseBest(outCands, f.tMillis, events, true);
        RouteLeg.Projection w = best.last;

        if (!offRoute) {
            if (minXt > cfg.offRouteM) {
                if (offSinceMono == 0) {
                    offSinceMono = f.monoMillis;
                    offCount = 0;
                }
                offCount++;
                if (offCount >= MIN_CONSECUTIVE_FIXES
                        && f.monoMillis - offSinceMono >= cfg.offRouteSec * 1000) {
                    offRoute = true;
                    offRouteStartMono = offSinceMono;
                    backSinceMono = 0;
                    trip.hadOffRoute = true;
                    s.tripChanged = trip;
                    events.add(new Event("off_route_start", f.tMillis)
                            .put("trip", trip.id).put("progressM", Math.round(best.progressM))
                            .put("crossTrackM", Math.round(minXt)));
                }
            } else {
                offSinceMono = 0;
                acceptAll(f, events, s);
            }
        } else {
            if (minXt <= cfg.onRouteM) {
                if (backSinceMono == 0) {
                    backSinceMono = f.monoMillis;
                    backStartProgressM = w.progressM;
                    backCount = 0;
                }
                backCount++;
                boolean longEnough = backCount >= MIN_CONSECUTIVE_FIXES
                        && f.monoMillis - backSinceMono >= cfg.onRouteSec * 1000;
                boolean movedForward = w.progressM - backStartProgressM >= cfg.returnMinGainM;
                if (longEnough && movedForward) {
                    offRoute = false;
                    offSinceMono = 0;
                    backSinceMono = 0;
                    events.add(new Event("off_route_end", f.tMillis)
                            .put("trip", trip.id).put("progressM", Math.round(w.progressM)));
                    acceptAll(f, events, s);
                }
            } else {
                backSinceMono = 0;
            }

            if (offRoute) {
                if (inSchool) {
                    // 이탈한 채로 학교에 돌아옴: 역까지 가지 않은 운행 (예: 월요일 18:20 한양대역·마장역 운행)
                    endTrip("returned_to_school", f.tMillis, s, events);
                    setState(State.WAITING, f.tMillis, events);
                } else if (f.monoMillis - offRouteStartMono >= cfg.abortSec * 1000) {
                    endTrip("off_route_timeout", f.tMillis, s, events);
                    setState(State.INACTIVE, f.tMillis, events);
                }
            }
        }
        return w.crossTrackM;
    }

    /**
     * 후보 경로 중 고른다. 지금 경로보다 계속(지수평균) margin 넘게 가까운 후보가 있으면 그쪽으로 바꾼다.
     * 갈라지기 전에는 두 선이 겹쳐 있어서 기본 경로가 유지된다.
     */
    private LegProgress chooseBest(List<LegProgress> cands, long t, List<Event> events, boolean outbound) {
        int cur = outbound ? outBest : back.best;
        LegProgress c0 = cands.get(cur);
        int pick = cur;
        double pickEma = c0.xtEma;
        for (int i = 0; i < cands.size(); i++) {
            if (i == cur) continue;
            double e = cands.get(i).xtEma;
            if (!Double.isNaN(e) && !Double.isNaN(c0.xtEma) && e + cfg.routeSwitchMarginM < c0.xtEma && e < pickEma) {
                pick = i;
                pickEma = e;
            }
        }
        if (pick != cur) {
            events.add(new Event("route_change", t)
                    .put("trip", outbound ? (trip == null ? null : trip.id) : back.id)
                    .put("from", c0.leg.legId).put("to", cands.get(pick).leg.legId));
            if (outbound) {
                outBest = pick;
                arriveCandidateT = 0;
                if (trip != null) trip.legId = cands.get(pick).leg.legId;
            } else {
                back.best = pick;
            }
        }
        return cands.get(pick);
    }

    /** 경로선 위의 정상 점: 후보마다(그 선에서 21.4m 안이면) 진행거리를 갱신하고, 고른 경로로 도착을 판정한다. */
    private void acceptAll(Fix f, List<Event> events, Snapshot s) {
        for (int i = 0; i < outCands.size(); i++) {
            LegProgress c = outCands.get(i);
            if (c.last == null || c.last.crossTrackM > cfg.progressMaxCrossTrackM) continue;
            double raw = c.last.progressM;
            if (i == outBest) checkArrival(f, c, raw, events, s);
            c.accept(f.tMillis, raw);
            if (i == outBest) lastGoodMono = f.monoMillis;
        }
    }

    /**
     * 도착은 "두 점이 연달아 도착 경계를 넘어 있을 때" 확정하고, 시각은 처음 넘은 순간으로 적는다.
     * 경계 바로 앞에 서 있을 때 GPS가 한 번 튀어서 도착으로 잡히는 것을 줄인다.
     */
    private void checkArrival(Fix f, LegProgress c, double rawProgressM, List<Event> events, Snapshot s) {
        if (arrived) return;
        double boundary = Math.max(0, c.leg.lengthM() - cfg.arrivalBeforeStopM);
        if (rawProgressM >= boundary) {
            if (arriveCandidateT == 0) {
                long at = f.tMillis;
                if (c.lastRawProgressM < boundary && rawProgressM > c.lastRawProgressM && f.tMillis > c.lastRawT) {
                    // 경계 앞뒤 두 점의 시각을 진행거리 비율로 나눈다
                    double ratio = (boundary - c.lastRawProgressM) / (rawProgressM - c.lastRawProgressM);
                    at = Math.round(c.lastRawT + ratio * (f.tMillis - c.lastRawT));
                }
                arriveCandidateT = at;
                arriveCandidateGap = Math.max(0, f.tMillis - c.lastRawT);
            } else {
                arrived = true;
                leaveSinceMono = 0;
                nearStopSeen = false;
                trip.arriveMillis = arriveCandidateT;
                trip.arriveGapMillis = arriveCandidateGap;
                trip.legId = c.leg.legId;
                if (standingNow) trip.stationArriveMillis = f.tMillis;
                s.tripChanged = trip;
                events.add(new Event("arrive", arriveCandidateT)
                        .put("trip", trip.id).put("stop", c.leg.endStopName).put("leg", c.leg.legId));
            }
        } else {
            arriveCandidateT = 0;
        }
    }

    /** 끝난 가는 길의 토막 시간 → 과거 기록 */
    private void learnOutbound(long tNow, List<Event> events, List<TripRecord> learned) {
        if (!cfg.learnEnabled || trip == null) return;
        String why = null;
        long arriveT = trip.stationArriveMillis > 0 ? trip.stationArriveMillis : trip.arriveMillis;
        if (trip.hadOffRoute) why = "off_route";
        else if (!departKnown) why = "depart_unknown";
        else if (arriveT <= 0) why = "no_arrival";
        LegProgress best = outCands.get(outBest);
        long[] e = null;
        if (why == null) {
            best.closeAt(arriveT);
            e = best.segmentBoundaryTimes(departT, arriveT);
            if (e == null) why = "segments";
            else if (arriveT - departT < 60_000L || arriveT - departT > 1_800_000L) why = "duration";
        }
        if (why != null) {
            events.add(new Event("learn_skip", tNow).put("trip", trip.id).put("dir", "out").put("reason", why));
            return;
        }
        TripRecord r = makeRecord(trip.id + "_out", best.leg.legId, true, departT, arriveT, e);
        r.nowSamples = nowSamples(e);
        trip.learned = true;
        learned.add(r);
        events.add(new Event("learn", tNow).put("trip", trip.id).put("dir", "out").put("route", r.route)
                .put("sec", Math.round((arriveT - departT) / 1000.0)));
    }

    /** 10초마다 (토막 번호:경과 칸:서 있나:그 토막 남은 초). 노트북 2-3 "10초 평가 점"과 같은 방법 */
    private String nowSamples(long[] e) {
        StringBuilder b = new StringBuilder();
        int n = e.length - 1;
        long arriveT = e[n];
        for (long ts = e[0]; ts < arriveT; ts += 10_000L) {
            int j = 0;
            while (j < n - 1 && e[j + 1] <= ts) j++;            // 아직 안 나온 첫 토막
            double el = (ts - e[j]) / 1000.0;
            double y = (e[j + 1] - ts) / 1000.0;
            int bin = (int) Math.min(Math.floor(el / cfg.nowBinSec), EtaModel.MAX_BIN - 1);
            int st = standingAt(ts) ? 1 : 0;
            if (b.length() > 0) b.append(';');
            b.append(j).append(':').append(bin).append(':').append(st).append(':')
                    .append(String.format(Locale.US, "%.1f", y));
        }
        return b.toString();
    }

    /** ts 바로 전(4초 안) 점이 서 있었나. 그 점과 앞이나 뒤 점이 모두 느리면 서 있음 (노트북 2-2) */
    private boolean standingAt(long ts) {
        int k = -1;
        for (int i = fixN - 1; i >= 0; i--) {
            if (fixT[i] <= ts) {
                k = i;
                break;
            }
        }
        if (k < 0 || ts - fixT[k] > STAND_MATCH_MILLIS) return false;
        if (!fixSlow[k]) return false;
        return (k > 0 && fixSlow[k - 1]) || (k + 1 < fixN && fixSlow[k + 1]);
    }

    private void addTripFix(long t, boolean slow) {
        if (fixN > 0 && t <= fixT[fixN - 1]) return;
        if (fixN == fixT.length) {
            fixT = Arrays.copyOf(fixT, fixN * 2);
            fixSlow = Arrays.copyOf(fixSlow, fixN * 2);
        }
        fixT[fixN] = t;
        fixSlow[fixN] = slow;
        fixN++;
    }

    private void rememberIdleFix(long t, boolean slow) {
        recentFixes.addLast(new long[]{t, slow ? 1 : 0});
        while (!recentFixes.isEmpty() && t - recentFixes.peekFirst()[0] > 900_000L) recentFixes.removeFirst();
    }

    private void endTrip(String reason, long tMillis, Snapshot s, List<Event> events) {
        if (trip == null) return;
        trip.endMillis = tMillis;
        trip.endReason = reason;
        s.tripChanged = trip;
        events.add(new Event("trip_end", tMillis).put("trip", trip.id).put("reason", reason));
        trip = null;
        offRoute = false;
        arrived = false;
        offSinceMono = 0;
        backSinceMono = 0;
        leaveSinceMono = 0;
        run.clear();
    }

    // ------------------------------------------------------------------
    // 오는 길 (역 출발 → 학교 도착)
    // ------------------------------------------------------------------
    private void startBack(Fix f, double lat, double lon, long stationDepartT, double bearing, List<Event> events) {
        if (line.inbound.isEmpty()) return;
        Back b = new Back();
        b.departT = stationDepartT;
        b.startMin = minuteOfDay(stationDepartT);
        Date d = new Date(stationDepartT);
        b.id = dateFmt.format(d) + "_" + busId + "_" + timeFmt.format(d);
        for (RouteLeg l : line.inbound) {
            LegProgress c = new LegProgress(l);
            c.reset(stationDepartT, 0);
            // 방금 역을 떠났으므로 앞부분(0~300m)에서만 찾는다. 회차 구간은 진행 방향으로 올라가는 쪽을 고른다
            RouteLeg.Projection p = c.project(lat, lon, 0, cfg.windowAheadM, bearing);
            if (p.crossTrackM <= cfg.progressMaxCrossTrackM) c.accept(f.tMillis, p.progressM);
            b.cands.add(c);
        }
        b.best = 0;
        b.lastMono = f.monoMillis;
        back = b;
        events.add(new Event("return_start", stationDepartT).put("trip", b.id));
    }

    private void handleBack(Fix f, double lat, double lon, double bearing, List<Event> events, List<TripRecord> learned) {
        Back b = back;
        long t = f.tMillis;
        double dtSec = Math.max(0, Math.min(10, (f.monoMillis - b.lastMono) / 1000.0));
        b.lastMono = f.monoMillis;

        if (t - b.departT > cfg.returnAbortSec * 1000) {
            events.add(new Event("return_drop", t).put("trip", b.id).put("reason", "too_long"));
            back = null;
            return;
        }
        double dSchool = Geo.distanceM(lat, lon, RouteCatalog.SCHOOL_LAT, RouteCatalog.SCHOOL_LON);
        double dStation = Geo.distanceM(lat, lon, RouteCatalog.STATION_LAT, RouteCatalog.STATION_LON);

        if (!b.inZone && dSchool <= cfg.schoolZoneRadiusM) {
            b.inZone = true;
            b.zoneT = t;
        }
        if (!b.inZone) {
            double minXt = Double.MAX_VALUE;
            for (LegProgress c : b.cands) {
                RouteLeg.Projection p = c.project(lat, lon, cfg.windowBehindM, cfg.windowAheadM, bearing);
                minXt = Math.min(minXt, p.crossTrackM);
            }
            chooseBest(b.cands, t, events, false);
            for (LegProgress c : b.cands) {
                if (c.last.crossTrackM <= cfg.progressMaxCrossTrackM) c.accept(t, c.last.progressM);
            }
            boolean awayFromStops = dSchool > cfg.offStopZoneM && dStation > cfg.offStopZoneM;
            if (minXt > cfg.progressMaxCrossTrackM && awayFromStops) {
                b.offSec += dtSec;
                b.offRunSec += dtSec;
            } else {
                b.offRunSec = 0;
            }
            return;
        }

        // 학교 구역 안: 도착 정차를 찾는다
        long pullIn = Math.round(cfg.schoolPullInMin * 60_000);
        if (standingNow) {
            if (b.firstStopT == 0) {
                b.firstStopT = t;
                if (dSchool <= cfg.schoolStopRadiusM) {
                    finishBack(t, events, learned);              // 정류장에 바로 섬
                    return;
                }
            } else if (dSchool <= cfg.schoolStopRadiusM && t - b.firstStopT <= pullIn) {
                finishBack(t, events, learned);                  // 잠깐 섰다가 정류장으로 들어옴
                return;
            }
        }
        if (b.firstStopT > 0 && t - b.firstStopT > pullIn) {
            finishBack(b.firstStopT, events, learned);           // 먼 곳에 오래 섬: 첫 정차가 도착
        }
    }

    /** 오는 길 끝 (학교 도착). 배울 재료가 되면 기록을 만든다 */
    private void finishBack(long arriveT, List<Event> events, List<TripRecord> learned) {
        Back b = back;
        back = null;
        if (b == null) return;
        LegProgress best = b.cands.get(b.best);
        String why = null;
        long[] e = null;
        if (!cfg.learnEnabled) why = "disabled";
        else if (b.offSec > cfg.offStopMaxSec) why = "off_route_stop";   // 노선 밖에 3분 넘게 (주유 등)
        else {
            best.closeAt(arriveT);
            e = best.segmentBoundaryTimes(b.departT, arriveT);
            if (e == null) why = "segments";
            else if (arriveT - b.departT < 60_000L || arriveT - b.departT > cfg.returnAbortSec * 1000) why = "duration";
        }
        Event ev = new Event("return_end", arriveT).put("trip", b.id).put("route", best.leg.legId)
                .put("offStopSec", Math.round(b.offSec)).put("learned", why == null);
        if (why != null) ev.put("skip", why);
        events.add(ev);
        if (why == null) {
            learned.add(makeRecord(b.id + "_back", best.leg.legId, false, b.departT, arriveT, e));
        }
    }

    private TripRecord makeRecord(String id, String route, boolean outbound, long depart, long arrive, long[] e) {
        TripRecord r = new TripRecord();
        r.id = id;
        r.route = route;
        r.outbound = outbound;
        r.day = Integer.parseInt(dateFmt.format(new Date(depart)));
        r.bus = busIndex;
        r.busId = busId;
        r.startMin = minuteOfDay(depart);
        r.departMillis = depart;
        r.arriveMillis = arrive;
        r.secs = new double[e.length - 1];
        for (int j = 0; j < r.secs.length; j++) r.secs[j] = (e[j + 1] - e[j]) / 1000.0;
        return r;
    }

    // ------------------------------------------------------------------

    private void setState(State next, long tMillis, List<Event> events) {
        if (state == next) return;
        events.add(new Event("state", tMillis).put("from", state.code).put("to", next.code));
        state = next;
    }

    private void fillSnapshot(Snapshot s, double crossTrack, long tNow) {
        s.state = state;
        s.legId = leg == null ? null : bestOutLeg().legId;
        s.crossTrackM = crossTrack;
        if (state == State.OUTBOUND && trip != null) {
            LegProgress best = outCands.get(outBest);
            s.tripId = trip.id;
            s.tripKey = trip.id.substring(trip.id.length() - 6);
            s.legId = best.leg.legId;
            s.progressM = best.progressM;
            s.offRoute = offRoute;
            s.arrived = arrived;
            s.remainingM = Math.max(0, arrivalBoundaryM() - best.progressM);
            s.startMin = departMin;
            if (best.segs != null) {
                int j = best.segmentIndex();
                s.segIndex = j;
                s.segElapsedSec = Math.max(0, (tNow - best.segmentEntryTime(j, departT)) / 1000.0);
                s.soon = j > best.segs.lastStopIndex;
            }
        }
        if (back != null) {
            LegProgress best = back.cands.get(back.best);
            s.backActive = true;
            s.backTripId = back.id;
            s.backLegId = best.leg.legId;
            s.backProgressM = best.progressM;
            s.backStartMin = back.startMin;
            s.backInSchoolZone = back.inZone;
            s.backOffRoute = back.offRunSec >= 60;
            if (best.segs != null) {
                int j = best.segmentIndex();
                s.backSegIndex = j;
                s.backSegElapsedSec = Math.max(0, (tNow - best.segmentEntryTime(j, back.departT)) / 1000.0);
            }
            if (s.tripKey == null) s.tripKey = back.id.substring(back.id.length() - 6);
        }
    }

    private static int minuteOfDay(long tMillis) {
        Calendar c = Calendar.getInstance(KST);
        c.setTimeInMillis(tMillis);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }
}
