package com.example.driver.eta;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 가상 운행으로 운행 상태 판정을 확인한다.
 * 실제 도로 좌표(TestRoutes) 위를 2초 간격으로 달리게 하고, 상태가 기대한 대로 바뀌는지 본다.
 *
 * 실행: Android Studio에서 이 파일을 우클릭 → Run, 또는 ./gradlew test
 */
public class TripTrackerTest {

    private static final RouteLeg LEG = RouteCatalog.GO_1_LEG;
    private static final long T0 = 1760311800000L; // 2025-10-13 08:30:00 KST
    private static final double CITY_SPEED = 6.0;  // m/s (시속 약 22km)

    /** 가상 버스. 2초마다 위치를 한 점씩 만들어 TripTracker에 넣는다. */
    private static final class Sim {
        final EtaConfig cfg = new EtaConfig();
        final TripTracker tracker;
        final List<TripRecord> learned = new ArrayList<>();
        final Random rnd = new Random(7);
        final List<String> states = new ArrayList<>();
        final List<TripTracker.Event> events = new ArrayList<>();
        final List<TripTracker.Trip> trips = new ArrayList<>();
        long t = T0;
        long mono = 1_000_000L;
        double lat;
        double lon;
        double noiseM = 0;
        /** 진행 방향(도). 모르면 NaN */
        double bearing = Double.NaN;
        double accuracyM = 8;
        TripTracker.Snapshot last;
        /** 가는 길에서 진짜 진행거리가 특정 값을 처음 넘은 시각을 재려고 남기는 자취 */
        final List<double[]> truth = new ArrayList<>();

        Sim() {
            tracker = new TripTracker(cfg, RouteCatalog.WANGSIMNI, "wangsimni_bus_1");
        }

        void place(double lat, double lon) {
            this.lat = lat;
            this.lon = lon;
        }

        TripTracker.Snapshot feed(double speedMps) {
            return feed(speedMps, accuracyM);
        }

        TripTracker.Snapshot feed(double speedMps, double acc) {
            double nLat = lat;
            double nLon = lon;
            if (noiseM > 0) {
                nLat += rnd.nextGaussian() * noiseM / 111320.0;
                nLon += rnd.nextGaussian() * noiseM / 88000.0;
            }
            Fix f = new Fix(t, mono, t + 300, nLat, nLon, acc, speedMps, 0.5, bearing);
            TripTracker.Snapshot s = tracker.update(f);
            learned.addAll(s.learned);
            for (TripTracker.Event e : s.events) {
                events.add(e);
                if ("state".equals(e.type)) states.add((String) e.data.get("to"));
            }
            if (s.tripChanged != null && !trips.contains(s.tripChanged)) trips.add(s.tripChanged);
            last = s;
            t += 2000;
            mono += 2000;
            return s;
        }

        void dwell(double seconds) {
            bearing = Double.NaN;
            for (double x = 0; x < seconds; x += 2) feed(0);
        }

        /** 지금 위치에서 path의 점들을 차례로 지나며 일정한 속도로 달린다. */
        void drive(double[][] path, double speedMps) {
            for (double[] target : path) {
                while (true) {
                    double d = Geo.distanceM(lat, lon, target[0], target[1]);
                    double step = speedMps * 2;
                    if (d <= step) {
                        lat = target[0];
                        lon = target[1];
                        feed(speedMps);
                        break;
                    }
                    double r = step / d;
                    bearing = bearingTo(lat, lon, target[0], target[1]);
                    lat += (target[0] - lat) * r;
                    lon += (target[1] - lon) * r;
                    feed(speedMps);
                }
            }
        }

        /** 가는 길 경로선을 따라 fromM에서 toM까지 달린다. 진짜 진행거리와 시각을 truth에 남긴다. */
        void driveOutbound(double fromM, double toM, double speedMps) {
            for (double p = fromM; ; p += speedMps * 2) {
                double q = Math.min(p, toM);
                double[] pt = LEG.pointAt(q);
                bearing = bearingTo(lat, lon, pt[0], pt[1]);
                lat = pt[0];
                lon = pt[1];
                truth.add(new double[]{t, q});
                feed(speedMps);
                if (q >= toM) break;
            }
        }

        /** 아무 경로선이나 따라 fromM에서 toM까지 달린다 (오는 길 등) */
        void driveLeg(RouteLeg leg, double fromM, double toM, double speedMps) {
            for (double p = fromM; ; p += speedMps * 2) {
                double q = Math.min(p, toM);
                double[] pt = leg.pointAt(q);
                bearing = bearingTo(lat, lon, pt[0], pt[1]);
                lat = pt[0];
                lon = pt[1];
                feed(speedMps);
                if (q >= toM) break;
            }
        }

        /** 진짜 진행거리가 boundaryM를 넘은 시각 (앞뒤 두 점 사이를 나눠서 구함) */
        long trueCrossing(double boundaryM) {
            for (int i = truth.size() - 2; i >= 0; i--) {
                double[] a = truth.get(i);
                double[] b = truth.get(i + 1);
                if (a[1] < boundaryM && b[1] >= boundaryM) {
                    return Math.round(a[0] + (boundaryM - a[1]) / (b[1] - a[1]) * (b[0] - a[0]));
                }
            }
            return -1;
        }

        int count(String eventType) {
            int n = 0;
            for (TripTracker.Event e : events) if (eventType.equals(e.type)) n++;
            return n;
        }
    }

    private static double bearingTo(double lat1, double lon1, double lat2, double lon2) {
        double dx = (lon2 - lon1) * 88000.0;
        double dy = (lat2 - lat1) * 111320.0;
        if (dx == 0 && dy == 0) return Double.NaN;
        return (Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360;
    }

    private static Sim simAtSchool() {
        Sim sim = new Sim();
        sim.place(LEG.startLat(), LEG.startLon());
        sim.dwell(60);
        return sim;
    }

    private static double[][] reversed(double[][] path) {
        double[][] r = new double[path.length][];
        for (int i = 0; i < path.length; i++) r[i] = path[path.length - 1 - i];
        return r;
    }

    // ------------------------------------------------------------------

    @Test
    public void 정상_운행_한_바퀴_같은_도로로_복귀() {
        Sim sim = simAtSchool();
        assertEquals(TripTracker.State.WAITING, sim.tracker.getState());

        // 가는 길: 900m에서 빨간불 30초
        sim.driveOutbound(0, 900, CITY_SPEED);
        assertEquals(TripTracker.State.OUTBOUND, sim.tracker.getState());
        sim.dwell(30);
        sim.driveOutbound(900, LEG.lengthM(), CITY_SPEED);
        sim.dwell(4);
        assertTrue("도착 판정", sim.last.arrived);
        assertEquals(0, sim.last.remainingM, 0.001);

        TripTracker.Trip trip = sim.trips.get(0);
        assertTrue(trip.startKnown);
        assertEquals("waiting", trip.fromState);
        // 시작 시각 = 승차 위치 20m 뒤 경계를 지난 시각, 도착 시각 = 정류장 30m 앞 경계를 지난 시각
        assertEquals(sim.trueCrossing(20), trip.startMillis, 1500);
        assertEquals(sim.trueCrossing(LEG.lengthM() - 30), trip.arriveMillis, 1500);
        assertFalse(trip.hadOffRoute);

        // 정류장에서 20초 서 있는 동안은 아직 가는 중(도착)
        sim.dwell(20);
        assertEquals(TripTracker.State.OUTBOUND, sim.tracker.getState());

        // 같은 도로의 반대 차로로 복귀
        sim.drive(TestRoutes.RETURN_SAME_ROAD, CITY_SPEED);
        assertEquals("completed", trip.endReason);
        assertEquals(TripTracker.State.WAITING, sim.tracker.getState());
        assertEquals("돌아오는 동안 운행이 새로 잡히면 안 된다", 1, sim.count("trip_start"));

        // 승차 위치로 가서 기다렸다가 두 번째 운행
        sim.drive(new double[][]{{LEG.startLat(), LEG.startLon()}}, 3);
        sim.dwell(120);
        sim.driveOutbound(0, 400, CITY_SPEED);
        assertEquals(2, sim.count("trip_start"));
        assertTrue(sim.trips.get(1).startKnown);

        assertEquals("[waiting, outbound, returning, waiting, outbound]", sim.states.toString());
    }

    @Test
    public void 북쪽으로_도는_길로_복귀해도_운행이_새로_잡히지_않는다() {
        Sim sim = simAtSchool();
        sim.driveOutbound(0, LEG.lengthM(), CITY_SPEED);
        sim.dwell(20);
        sim.drive(TestRoutes.RETURN_NORTH_LOOP, CITY_SPEED);
        assertEquals(1, sim.count("trip_start"));
        assertEquals(TripTracker.State.WAITING, sim.tracker.getState());
        assertEquals("[waiting, outbound, returning, waiting]", sim.states.toString());
    }

    @Test
    public void 가운데_구간을_다른_길로_돌아오는_복귀도_운행으로_잡히지_않는다() {
        // 학생용 앱의 노선 3: 가는 길 약 1,670m 지점 → 약 800m 지점을 다른 길로 잇는다
        Sim sim = simAtSchool();
        sim.driveOutbound(0, LEG.lengthM(), CITY_SPEED);
        sim.dwell(20);
        double[] at1672 = LEG.pointAt(1672);
        sim.drive(new double[][]{at1672}, CITY_SPEED);
        sim.drive(TestRoutes.OUTBOUND_DETOUR, CITY_SPEED);
        sim.drive(reversed(subPath(0, 800)), CITY_SPEED);
        assertEquals(1, sim.count("trip_start"));
        assertEquals(TripTracker.State.WAITING, sim.tracker.getState());
    }

    @Test
    public void 가는길_2로_가면_이탈이_아니라_경로를_바꾼다() {
        Sim sim = simAtSchool();
        RouteLeg go2 = RouteCatalog.GO_2_LEG;
        sim.driveLeg(go2, 0, go2.lengthM(), CITY_SPEED);
        sim.dwell(4);
        TripTracker.Trip trip = sim.trips.get(0);
        assertEquals(0, sim.count("off_route_start"));
        assertEquals(1, sim.count("route_change"));
        assertEquals(RouteCatalog.GO_2, trip.legId);
        assertTrue(sim.last.arrived);
        assertFalse(trip.hadOffRoute);
    }

    @Test
    public void 가는_길에서_다른_길로_돌았다가_돌아오면_이탈_후_복귀로_잡는다() {
        Sim sim = simAtSchool();
        sim.driveOutbound(0, 600, CITY_SPEED);
        // 600m 지점에서 경로선 밖 300m로 갔다가 900m 지점으로 돌아온다
        double[] p = LEG.pointAt(600);
        sim.drive(new double[][]{{p[0] - 0.0027, p[1]}, LEG.pointAt(900)}, CITY_SPEED);
        assertTrue("다른 길에서는 노선 이탈", sim.count("off_route_start") >= 1);
        sim.driveOutbound(900, LEG.lengthM(), CITY_SPEED);
        sim.dwell(4);

        TripTracker.Trip trip = sim.trips.get(0);
        assertEquals(1, sim.count("trip_start"));
        assertEquals(sim.count("off_route_start"), sim.count("off_route_end"));
        assertTrue(trip.hadOffRoute);
        assertTrue("복귀한 뒤 도착까지 잡혀야 한다", trip.arriveMillis > 0);
        assertTrue(sim.last.arrived);
    }

    @Test
    public void 이탈한_채_10분이_지나면_운행을_중단으로_끝낸다() {
        Sim sim = simAtSchool();
        sim.driveOutbound(0, 600, CITY_SPEED);
        // 경로선에서 300m 떨어진 곳으로 가서 11분 머문다
        double[] p = LEG.pointAt(600);
        sim.drive(new double[][]{{p[0] - 0.0027, p[1]}}, CITY_SPEED);
        assertTrue(sim.last.offRoute);
        assertEquals(TripTracker.State.OUTBOUND, sim.tracker.getState());
        sim.dwell(11 * 60);
        assertEquals("off_route_timeout", sim.trips.get(0).endReason);
        assertEquals(TripTracker.State.INACTIVE, sim.tracker.getState());
    }

    @Test
    public void 달리는_중에_앱을_켜면_그_자리부터_운행으로_잡는다() {
        Sim sim = new Sim();
        double[] p = LEG.pointAt(600);
        sim.place(p[0], p[1]);
        sim.dwell(10);
        assertEquals(TripTracker.State.INACTIVE, sim.tracker.getState());
        sim.driveOutbound(600, 760, CITY_SPEED);
        assertEquals(TripTracker.State.OUTBOUND, sim.tracker.getState());
        TripTracker.Trip trip = sim.trips.get(0);
        assertFalse("시작 시각은 모른다", trip.startKnown);
        assertEquals("inactive", trip.fromState);
        assertTrue("100m 남짓 달린 뒤에 확정", trip.confirmProgressM > 700 && trip.confirmProgressM < 730);
    }

    @Test
    public void 중간_합류를_끄면_달리는_중에_켠_운행은_잡지_않는다() {
        Sim sim = new Sim();
        sim.cfg.midJoinEnabled = false;
        double[] p = LEG.pointAt(600);
        sim.place(p[0], p[1]);
        sim.driveOutbound(600, 1200, CITY_SPEED);
        assertEquals(0, sim.count("trip_start"));
        assertEquals(TripTracker.State.INACTIVE, sim.tracker.getState());
    }

    @Test
    public void 학교에서_다른_길로_나가면_운행이_아니다() {
        Sim sim = simAtSchool();
        // 북쪽으로 400m (가는 길은 남쪽으로 나간다)
        sim.drive(new double[][]{{LEG.startLat() + 0.0036, LEG.startLon()}}, CITY_SPEED);
        assertEquals(0, sim.count("trip_start"));
        assertEquals(TripTracker.State.INACTIVE, sim.tracker.getState());
        // 다시 학교로 돌아오면 대기
        sim.drive(new double[][]{{LEG.startLat(), LEG.startLon()}}, CITY_SPEED);
        assertEquals(TripTracker.State.WAITING, sim.tracker.getState());
    }

    @Test
    public void 학교_안에서_자리를_옮기는_것은_운행이_아니다() {
        Sim sim = simAtSchool();
        sim.driveOutbound(0, 60, 3);
        sim.dwell(60);
        sim.drive(new double[][]{{LEG.startLat(), LEG.startLon()}}, 3);
        sim.dwell(60);
        assertEquals(0, sim.count("trip_start"));
        assertEquals(TripTracker.State.WAITING, sim.tracker.getState());
    }

    @Test
    public void GPS가_흔들려도_운행은_한_번만_잡히고_도착_시각이_크게_틀리지_않는다() {
        for (int seed = 0; seed < 20; seed++) {
            Sim sim = new Sim();
            sim.rnd.setSeed(seed);
            sim.noiseM = 8; // 표준편차 8m: 가끔 20m 넘게 튄다
            sim.place(LEG.startLat(), LEG.startLon());
            sim.dwell(300);
            sim.driveOutbound(0, 500, CITY_SPEED);
            sim.dwell(40);
            sim.driveOutbound(500, 1300, CITY_SPEED);
            sim.dwell(40);
            sim.driveOutbound(1300, LEG.lengthM(), CITY_SPEED);
            sim.dwell(30);
            sim.drive(TestRoutes.RETURN_SAME_ROAD, CITY_SPEED);
            sim.drive(new double[][]{{LEG.startLat(), LEG.startLon()}}, 3);
            sim.dwell(300);

            String label = "seed " + seed;
            assertEquals(label, 1, sim.count("trip_start"));
            assertEquals(label, 0, sim.count("off_route_start"));
            TripTracker.Trip trip = sim.trips.get(0);
            assertEquals(label, "completed", trip.endReason);
            assertEquals(label, sim.trueCrossing(LEG.lengthM() - 30), trip.arriveMillis, 6000);
            assertEquals(label, TripTracker.State.WAITING, sim.tracker.getState());
        }
    }

    @Test
    public void 불량_위치는_계산에서_빠진다() {
        Sim sim = simAtSchool();
        sim.driveOutbound(0, 300, CITY_SPEED);
        double before = sim.last.progressM;

        // 정확도 80m: 계산에서 뺀다
        TripTracker.Snapshot bad = sim.feed(CITY_SPEED, 80);
        assertEquals(TripTracker.FLAG_BAD_ACCURACY, bad.flag);
        assertFalse(bad.used);
        assertEquals(before, bad.progressM, 0.001);

        // 2초 만에 1km 이동: 튄 점
        double keepLat = sim.lat;
        sim.lat += 0.009;
        TripTracker.Snapshot jump = sim.feed(CITY_SPEED);
        assertEquals(TripTracker.FLAG_JUMP, jump.flag);
        sim.lat = keepLat;

        // 서 있는 동안 5m 떨림: 직전 위치 유지
        sim.feed(CITY_SPEED);
        sim.lat += 5 / 111320.0;
        TripTracker.Snapshot hold = sim.feed(0.2);
        assertEquals(TripTracker.FLAG_HOLD, hold.flag);
        assertTrue(hold.used);
    }

    @Test
    public void 등록되지_않은_노선은_상태를_판정하지_않는다() {
        TripTracker tracker = new TripTracker(new EtaConfig(), RouteCatalog.lineFor("hanyang_line"), "hanyang_bus_1");
        TripTracker.Snapshot s = tracker.update(new Fix(T0, 1000, T0, 37.5583, 127.0507, 8, 0, 0.5, Double.NaN));
        assertEquals(TripTracker.State.INACTIVE, s.state);
        assertNull(s.tripId);
        assertNull(s.legId);
    }

    @Test
    public void 토막_ETA는_지금_토막의_남은_시간과_뒤_토막_합이다() {
        EtaConfig cfg = new EtaConfig();
        EtaModel m = new EtaModel(cfg, 20261118);
        SegmentCatalog.RouteSegments segs = SegmentCatalog.forRoute(RouteCatalog.GO_1);
        // 이전 날짜 기록 2건 (1호차·2호차), 오늘 기록 1건 (가는 길은 오늘 기록을 안 쓴다)
        m.add(record("a", RouteCatalog.GO_1, true, 20261117, 0, 540, segs.size(), 20));
        m.add(record("b", RouteCatalog.GO_1, true, 20261117, 1, 545, segs.size(), 40));
        m.add(record("c", RouteCatalog.GO_1, true, 20261118, 0, 540, segs.size(), 1000));
        assertFalse("같은 id는 한 번만", m.add(record("a", RouteCatalog.GO_1, true, 20261117, 0, 540, segs.size(), 20)));

        double[] p = m.predictSegments(RouteCatalog.GO_1, true, 0, 540);
        // 친구 방식: 전체 평균 30 쪽으로, 같은 호차(20, 1건)를 k5로 당김 → (1×20 + 5×30) / 6
        assertEquals((20 + 5 * 30) / 6.0, p[0], 1e-9);
        // D 표가 비어 있으면 지금 토막 = 카운트다운. 지금 토막 0에서 5초 지남 → p0 − 5 + 뒤 토막 합
        double rest = 0;
        for (int i = 1; i < p.length; i++) rest += p[i];
        assertEquals(p[0] - 5 + rest, m.eta(RouteCatalog.GO_1, true, 0, 540, 0, 5, false), 1e-9);
        // 지금 토막에 오래 있으면 0 아래로 내려가지 않는다
        assertEquals(rest, m.eta(RouteCatalog.GO_1, true, 0, 540, 0, 999, false), 1e-9);

        // D 표: 같은 토막·같은 경과 칸 표본이 있으면 그쪽으로 당긴다 (k3)
        m.addSeedWait(RouteCatalog.GO_1, 0, 0, 3 * 50, 3);           // 평균 50초
        m.addSeedStand(RouteCatalog.GO_1, 0, 0, true, 3 * 80, 3);    // 서 있을 때 평균 80초
        double now = Math.max(p[0] - 5, 0);
        now = (150 + 3 * now) / (3 + 3);
        now = (240 + 3 * now) / (3 + 3);
        assertEquals(now + rest, m.eta(RouteCatalog.GO_1, true, 0, 540, 0, 5, true), 1e-9);

        // 오는 길은 같은 날 기록까지, 전체 평균, 카운트다운만
        SegmentCatalog.RouteSegments back = SegmentCatalog.forRoute(RouteCatalog.BACK_1);
        m.add(record("d", RouteCatalog.BACK_1, false, 20261117, 0, 600, back.size(), 30));
        m.add(record("e", RouteCatalog.BACK_1, false, 20261118, 1, 600, back.size(), 60));
        double[] q = m.predictSegments(RouteCatalog.BACK_1, false, 0, 600);
        assertEquals(45, q[3], 1e-9);
    }

    private static TripRecord record(String id, String route, boolean out, int day, int bus, int startMin, int n, double sec) {
        TripRecord r = new TripRecord();
        r.id = id;
        r.route = route;
        r.outbound = out;
        r.day = day;
        r.bus = bus;
        r.startMin = startMin;
        r.secs = new double[n];
        java.util.Arrays.fill(r.secs, sec);
        return r;
    }

    @Test
    public void 끝난_운행은_토막_시간_기록이_되고_다음_ETA에_쓰인다() {
        Sim sim = simAtSchool();
        sim.driveOutbound(0, 950, CITY_SPEED);
        sim.dwell(30);                                   // 950m 지점 신호 대기 30초
        sim.driveOutbound(950, LEG.lengthM(), CITY_SPEED);
        sim.dwell(60);                                   // 역에서 1분 (학생 태우기)
        RouteLeg back1 = RouteCatalog.BACK_1_LEG;
        sim.driveLeg(back1, 0, back1.lengthM(), CITY_SPEED);   // 회차 포함 오는길_1
        sim.dwell(60);                                   // 학교 정류장에 섬 = 학교 도착

        assertEquals("가는 길 1건 + 오는 길 1건", 2, sim.learned.size());
        TripRecord out = sim.learned.get(0);
        assertTrue(out.outbound);
        assertEquals(RouteCatalog.GO_1, out.route);
        assertEquals(0, out.bus);
        double total = 0;
        for (double v : out.secs) total += v;
        assertEquals((out.arriveMillis - out.departMillis) / 1000.0, total, 0.5);
        assertNotNull("가는 길은 지금 토막(D) 표본도 남긴다", out.nowSamples);
        // 950m 지점(정차 토막 S4: 900~1000m)에서 30초 섰으므로 그 토막이 30초보다 길다
        SegmentCatalog.RouteSegments segs = SegmentCatalog.forRoute(RouteCatalog.GO_1);
        int s4 = java.util.Arrays.asList(segs.names).indexOf("S4");
        assertTrue(out.secs[s4] > 30);

        TripRecord back = sim.learned.get(1);
        assertFalse(back.outbound);
        assertEquals(RouteCatalog.BACK_1, back.route);
        assertTrue(back.departMillis >= out.arriveMillis);

        // DB에 저장하는 형식으로 바꿨다가 되읽어도 같다
        TripRecord again = TripRecord.fromMap(out.id, out.toMap());
        assertNotNull(again);
        assertEquals(out.route, again.route);
        assertEquals(out.secs.length, again.secs.length);
        assertEquals(out.secs[s4], again.secs[s4], 0.05);

        // 다음 날 모델에 넣으면 그 기록으로 계산한다
        EtaModel m = new EtaModel(sim.cfg, out.day + 1);
        assertTrue(m.add(again));
        assertEquals(1, m.recordCount(RouteCatalog.GO_1));
        assertEquals(out.secs[s4], m.predictSegments(RouteCatalog.GO_1, true, 0, out.startMin)[s4], 0.05);
    }

    @Test
    public void 노선_밖에_오래_선_오는_길은_배우지_않는다() {
        Sim sim = simAtSchool();
        sim.driveOutbound(0, LEG.lengthM(), CITY_SPEED);
        sim.dwell(60);
        // 오는 길 1,200m 지점에서 경로선 밖 300m(정류장 350m 밖)로 가서 5분 섬 (주유)
        RouteLeg back1 = RouteCatalog.BACK_1_LEG;
        sim.driveLeg(back1, 0, 1200, CITY_SPEED);
        double[] mid = back1.pointAt(1200);
        sim.drive(new double[][]{{mid[0] - 0.0027, mid[1]}}, CITY_SPEED);
        sim.dwell(300);
        sim.drive(new double[][]{mid}, CITY_SPEED);
        sim.driveLeg(back1, 1200, back1.lengthM(), CITY_SPEED);
        sim.dwell(60);

        assertEquals("가는 길만 배운다", 1, sim.learned.size());
        assertTrue(sim.learned.get(0).outbound);
        boolean skipped = false;
        for (TripTracker.Event e : sim.events) {
            if ("return_end".equals(e.type) && "off_route_stop".equals(e.data.get("skip"))) skipped = true;
        }
        assertTrue(skipped);
    }

    @Test
    public void 회차_구간은_진행_방향으로_올라가는지_내려오는지_구분한다() {
        RouteLeg back = RouteCatalog.BACK_1_LEG;
        double turn = RouteCatalog.BACK_1_TURN_M;
        double[] p = back.pointAt(120);                  // 올라가는 쪽 120m 지점 = 내려오는 쪽 (2×turn − 120)m 지점
        RouteLeg.Projection up = back.project(p[0], p[1], 0, 600, 0, 100);      // 북쪽으로 가는 중
        RouteLeg.Projection down = back.project(p[0], p[1], 0, 600, 180, 230);  // 남쪽으로 가는 중
        assertEquals(120, up.progressM, 3);
        assertEquals(2 * turn - 120, down.progressM, 6);
        // 방향을 모르면(서 있음) 직전 진행거리에 가까운 쪽
        RouteLeg.Projection still = back.project(p[0], p[1], 0, 600, Double.NaN, 110);
        assertEquals(120, still.progressM, 3);
    }

    @Test
    public void 기록_한_줄의_형식() {
        Sim sim = simAtSchool();
        sim.driveOutbound(0, 200, CITY_SPEED);
        LogBuffer buf = new LogBuffer();
        Fix f = new Fix(sim.t, sim.mono, sim.t + 250, sim.lat, sim.lon, 7.6, 5.96, 0.4, 181.2);
        TripTracker.Snapshot s = sim.tracker.update(f);
        buf.addPoint(f, s);
        buf.addEta(f.tMillis, s.tripKey, true, s.legId, s.segIndex, s.segElapsedSec, s.standing, s.progressM, 290);
        assertFalse(buf.shouldFlush(f.tMillis + 59_000, 60));
        assertTrue(buf.shouldFlush(f.tMillis + 60_000, 60));

        LogBuffer.Batch b = buf.drain();
        assertNotNull(b);
        String[] cols = b.points.split(",", -1);
        assertEquals(LogBuffer.POINT_FORMAT.split(",").length, cols.length);
        assertEquals("0", cols[0]);
        assertEquals("8", cols[3]);     // 정확도 반올림
        assertEquals("6.0", cols[4]);   // 속도
        assertEquals("181", cols[5]);   // 방향
        assertEquals("250", cols[7]);   // 폰 시계 − GPS 시각
        assertEquals("O", cols[9]);     // 가는 중
        assertEquals(6, cols[10].length());
        assertEquals(LogBuffer.ETA_FORMAT.split(",").length, b.etas.split(",", -1).length);
        assertTrue(buf.isEmpty());
        assertNull(buf.drain());
    }

    @Test
    public void 경로선_길이와_투영() {
        assertEquals(1969.6, LEG.lengthM(), 3);
        assertEquals(210, LEG.pointCount());
        // 토막 경계의 끝 = 경로 길이 (반올림)
        assertEquals(SegmentCatalog.forRoute(RouteCatalog.GO_1).endM, LEG.lengthM(), 3);
        double[] p = LEG.pointAt(1234.5);
        RouteLeg.Projection g = LEG.project(p[0], p[1]);
        assertEquals(1234.5, g.progressM, 0.5);
        assertEquals(0, g.crossTrackM, 0.5);
        // 범위를 제한하면 그 안에서만 찾는다
        RouteLeg.Projection w = LEG.project(p[0], p[1], 0, 300);
        assertEquals(300, w.progressM, 0.001);
        assertTrue(w.crossTrackM > 100);
    }

    @Test
    public void 설정값은_DB_값으로_덮어쓸_수_있다() {
        EtaConfig cfg = new EtaConfig();
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("offRouteM", 60L);
        m.put("version", "2026-10-20");
        m.put("midJoinEnabled", false);
        m.put("abortSec", "글자");      // 형식이 틀리면 무시
        m.put("unknownKey", 1);
        assertEquals(3, cfg.applyOverrides(m));
        assertEquals(60, cfg.offRouteM, 0);
        assertEquals("2026-10-20", cfg.version);
        assertFalse(cfg.midJoinEnabled);
        assertEquals(600, cfg.abortSec, 0);
    }

    /** 가는 길 경로선의 fromM~toM 부분을 20m 간격의 점으로 뽑는다. */
    private static double[][] subPath(double fromM, double toM) {
        List<double[]> pts = new ArrayList<>();
        for (double p = fromM; p < toM; p += 20) pts.add(LEG.pointAt(p));
        pts.add(LEG.pointAt(toM));
        return pts.toArray(new double[0][]);
    }
}
