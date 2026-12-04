package com.example.shuttlebus;

import android.graphics.Color;
import android.os.Bundle;
import android.widget.ImageView;
import androidx.annotation.NonNull;

import com.kakao.vectormap.KakaoMap;
import com.kakao.vectormap.KakaoMapReadyCallback;
import com.kakao.vectormap.LatLng;
import com.kakao.vectormap.MapLifeCycleCallback;
import com.kakao.vectormap.MapView;
import com.kakao.vectormap.camera.CameraUpdateFactory;
import com.kakao.vectormap.label.Label;
import com.kakao.vectormap.label.LabelManager;
import com.kakao.vectormap.label.LabelLayerOptions;
import com.kakao.vectormap.label.OrderingType;
import com.kakao.vectormap.label.CompetitionUnit;
import com.kakao.vectormap.label.CompetitionType;
import com.kakao.vectormap.label.LabelLayer;
import com.kakao.vectormap.label.LabelOptions;
import com.kakao.vectormap.label.LabelStyles;
import com.kakao.vectormap.shape.MapPoints;
import com.kakao.vectormap.shape.Polygon;
import com.kakao.vectormap.shape.PolygonOptions;
import com.kakao.vectormap.shape.Polyline;
import com.kakao.vectormap.shape.PolylineOptions;
import com.kakao.vectormap.shape.PolylineStyle;
import com.kakao.vectormap.shape.PolylineStyles;
import com.kakao.vectormap.shape.PolylineStylesSet;

import com.example.shuttlebus.data.QueueRepository;
import com.example.shuttlebus.data.ScheduleRepository;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ▶ 셔틀버스 지도 화면 (왕십리 순환 노선, 셔틀 2대).
 *
 *   지도 위 [왕십리역 | 한양여대] 토글로 "어느 정류장에서 기다리는지"를 고르면,
 *   그 정류장에 먼저 도착하는 버스를 "이번 버스", 그 다음 버스를 "다음 버스"로 보여준다.
 *
 * ▶ (변경) 이번/다음 버스 = 고른 정류장 기준 "N분 후" (BusBoard → ArrivalPlanner, 홈 화면과 같은 계산)
 *   - 그 정류장으로 달리는 중인 버스: 기사님 앱 토막 ETA
 *       왕십리역 탭 = 가는 길(한양여대 → 왕십리역) etaMinutes
 *       한양여대 탭 = 오는 길(왕십리역 → 한양여대) returnEtaMinutes
 *     다른 정류장으로 가는 버스의 ETA는 섞지 않는다.
 *   - 출발 전 버스: 시간표 출발 시각 + 토막 시간 합 (TravelTimes)
 *   - 상태: 운행종료 / 차고지 / 도착 / 곧 도착 / N분 후 (주유중은 없앴다)
 *   - 위치가 3분 넘게 안 올라온 버스는 운행 중이 아닌 것으로 본다.
 *   - 예전의 "거리 ÷ 평균 속도" 추정(arrivalFor)은 이번/다음 버스 계산에 더 이상 쓰지 않는다.
 *
 * ▶ (예전) 진행률 바: 선택한 정류장으로 가는 구간 기준
 *   - 왕십리역 선택: 한양여대 → 왕십리역 구간 진행률
 *   - 한양여대 선택: 왕십리역 → 한양여대 구간 진행률
 *   (다른 정류장을 먼저 들르는 버스는 아직 그 구간에 들어오지 않았으므로 0)
 */
public class WangsimniActivity extends PhoneSizedActivity {

    /** 지도 화면을 열 때 "한양여대" 탭으로 열지 (없으면 마지막으로 고른 탭) */
    public static final String EXTRA_STOP_SCHOOL = "stop_school";

    private static final String DIRECTION = "왕십리역 방면";
    // 구독할 왕십리 버스 ID 목록 (1호차, 2호차) - 내부 관리용 식별자 (마커, 리스너, 상태 관리 key)
    private static final String BUS_LAYER_ID = "bus_marker_layer";
    private static final List<String> BUS_IDS = Arrays.asList("wangsimni_bus_1", "wangsimni_bus_2");
    // RTDB 상 실제 노드 이름: bus_locations/왕십리역 방면/<노드이름> - BUS_IDS와 순서 1:1 대응
    private static final List<String> BUS_NODE_NAMES = Arrays.asList("왕십리역 1호차", "왕십리역 2호차");

    /** 한양여대 위치 (노선 위에서 가장 가까운 점을 학교 정류장으로 사용) */
    private static final LatLng SCHOOL_POSITION = LatLng.from(37.5589, 127.0497);
    /** 학교 출발 → 왕십리역 도착 소요시간(분): 관리자 모드 "시간표 · 운휴일 관리"에서 바꿀 수 있음 (기본 6분) */
    private static int schoolToStationMin() {
        return Math.max(1, ScheduleRepository.current().schoolToStationMin);
    }

    private static final int ROUTE1_COLOR = Color.parseColor("#7D4FE3"); //보라 (앱 메인 보라와 통일)
    private static final int ROUTE1_OUTLINE_COLOR = Color.WHITE; //흰색 테두리 (지도 위에서 또렷하게)
    private static final int ROUTE2_COLOR = Color.parseColor("#D3D3D3"); //연한 회색 (실선)
    private static final int ROUTE3_COLOR = Color.parseColor("#D3D3D3"); //연한 회색 (실선, 2호선과 동일 스타일)
    private static final int ROUTE23_OUTLINE_COLOR = Color.WHITE; //흰색 (2·3번 노선 테두리)

    private MapView mapView;
    private KakaoMap kakaoMap;
    private RouteDetailSheetController sheetController;

    private Polygon areaPolygon;  // 셔틀 운행 구역 (반투명 칠)
    private Polyline routePolyline;   // 왕십리노선1 (보라, 코어 노선)
    private Polyline routePolyline2;  // 왕십리노선2 (연한 회색)
    private Polyline routePolyline3;  // 왕십리노선3 (연한 회색)

    // 버스 ID별 실시간 마커 및 Firebase 리스너 관리
    private final Map<String, Label> busMarkers = new HashMap<>();
    private final Map<String, ValueEventListener> busListeners = new HashMap<>();
    private final Map<String, DatabaseReference> busRefs = new HashMap<>();

    // ▼ 버스 마커: 동그란 보라 버스 아이콘(ic_bus_marker_live)을 항상 똑바로 세워서 표시
    private BusHeading busHeading;
    private BusMarkerStyler markerStyler;

    // ▼ 지도 위 정류장 마커 (왕십리역 / 한양여대). 토글에서 고른 정류장이 강조된다.
    private StopMarkers stopMarkers;
    /** 정류장 마커 위치: 노선(WANGSIMNI_ROUTE_1) 위에서 실제 정류장과 가장 가까운 점 */
    private static final LatLng STATION_MARKER_POSITION = LatLng.from(37.56116405093464, 127.03788201652792);
    private static final LatLng SCHOOL_MARKER_POSITION = LatLng.from(37.55922895554208, 127.05046937883539);

    /** 버스 한 대의 최신 정보 */
    private static class BusInfo {
        Integer etaToStation;      // Firebase etaMinutes (왕십리역까지 남은 분)
        double alongMeters = -1;   // 노선(WANGSIMNI_ROUTE_1) 첫 점(왕십리역)부터 버스까지 거리
        boolean reverse;           // true = 노선을 반대 방향으로 도는 중
        Long timestampMillis;      // 기사님 앱이 위치를 올린 시각 (오래되면 운행 중이 아닌 것으로 봄)
        final BusStatus.Input input = new BusStatus.Input();   // 상태 판단에 쓰는 기사님 앱 값
    }

    /** 노선 위에서 이만큼(m) 이상 움직여야 방향(정방향/역방향)을 다시 판단한다 */
    private static final double DIRECTION_MIN_MOVE_M = 10;

    /** 오래된 위치를 주기적으로 걸러내기 위한 타이머 (30초마다) */
    private static final long STALE_CHECK_MS = 30 * 1000L;
    private final android.os.Handler staleHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable staleChecker = new Runnable() {
        @Override
        public void run() {
            refreshStaleBuses();
            staleHandler.postDelayed(this, STALE_CHECK_MS);
        }
    };
    private final Map<String, BusInfo> busInfos = new HashMap<>();
    /** 버스마다 기사님 앱 [운행 시작]이 눌려 있는지 (control/{busId}/desired). 값이 없으면 모름 */
    private final Map<String, Boolean> controlOn = new HashMap<>();
    private final List<BusControl> controls = new ArrayList<>();
    /** Firebase에서 한 번이라도 응답을 받았는지 (그 전에는 "위치 확인 중"을 그대로 둔다) */
    private boolean firstDataReceived;

    /** 메인 순환 노선의 누적 거리 / 전체 길이 / 학교 정류장 위치(노선 위 거리) */
    private double[] loopCum;
    private double loopLength;
    private double schoolAlong;

    /** true = 한양여대 탭, false = 왕십리역 탭 */
    private boolean schoolSelected;

    // 정류장 줄 혼잡도 (혼잡도 투표 결과) → 시트의 이번 버스 ETA 옆에 표시
    private QueueRepository.Handle stationQueue, schoolQueue;
    private QueueRepository.Summary stationSummary, schoolSummary;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_route_detail);

        // 0. 정류장별 ETA 계산용 노선 정보
        loopCum = RouteProgressUtils.cumulativeMeters(RoutePoints.WANGSIMNI_ROUTE_1);
        loopLength = loopCum[loopCum.length - 1];
        schoolAlong = RouteProgressUtils.alongOfNearestPoint(SCHOOL_POSITION, RoutePoints.WANGSIMNI_ROUTE_1, loopCum);

        // 1. 상단 타이틀 (Figma 디자인에서는 숨겨져 있지만 코드에서 참조하므로 유지)
        ((android.widget.TextView) findViewById(R.id.tvTopBarTitle)).setText("왕십리역행 (순환)");

        // 2. 바텀시트 컨트롤러 연결 (이번 버스 / 다음 버스)
        sheetController = new RouteDetailSheetController(
                this,
                "한양여대",
                "왕십리역",
                "왕십리역"
        );
        sheetController.init();

        // 2-1. 지도 위 [왕십리역 | 한양여대] 토글: 처음엔 홈에서 넘겨준 값 또는 마지막으로 고른 탭
        schoolSelected = getIntent().getBooleanExtra(EXTRA_STOP_SCHOOL, MainActivity.lastStopIsSchool);
        applySelectedStop();
        DirectionTabs.setup(this, schoolSelected, selected -> {
            schoolSelected = selected;
            applySelectedStop();
        });

        // 3. 카카오 지도 연결
        mapView = findViewById(R.id.mapDetail);
        mapView.start(new MapLifeCycleCallback() {
            @Override
            public void onMapDestroy() {}

            @Override
            public void onMapError(Exception error) {
                android.util.Log.e("WangsimniActivity", "카카오맵 인증/실행 오류", error);
            }
        }, new KakaoMapReadyCallback() {
            @Override
            public void onMapReady(KakaoMap map) {
                kakaoMap = map;
                busHeading = new BusHeading(Arrays.asList(
                        RoutePoints.WANGSIMNI_ROUTE_1, RoutePoints.WANGSIMNI_ROUTE_2, RoutePoints.WANGSIMNI_ROUTE_3));
                markerStyler = new BusMarkerStyler(WangsimniActivity.this, kakaoMap, 36, true);

                // 노선 폴리라인 그리기 - 회색 보조 노선(2·3번)을 먼저 그려 배경으로 깔고,
                // 메인 노선(1번, 보라)을 마지막에 그려 항상 위로 보이게 함
                drawAreaPolygon(RoutePoints.WANGSIMNI_AREA);
                routePolyline2 = drawRoutePolyline(routePolyline2, RoutePoints.WANGSIMNI_ROUTE_2, ROUTE2_COLOR, ROUTE23_OUTLINE_COLOR, 4);
                routePolyline3 = drawRoutePolyline(routePolyline3, RoutePoints.WANGSIMNI_ROUTE_3, ROUTE3_COLOR, ROUTE23_OUTLINE_COLOR, 4);
                routePolyline = drawRoutePolyline(routePolyline, RoutePoints.WANGSIMNI_ROUTE_1, ROUTE1_COLOR, ROUTE1_OUTLINE_COLOR, 6);

                // 정류장 마커 (노선 위에 표시, 지금 고른 정류장 강조)
                stopMarkers = new StopMarkers(WangsimniActivity.this, kakaoMap);
                stopMarkers.add("station", "왕십리역", STATION_MARKER_POSITION);
                stopMarkers.add("school", "한양여대", SCHOOL_MARKER_POSITION);
                stopMarkers.setSelected(schoolSelected ? "school" : "station");

                // 카메라를 노선 전체가 화면에 다 들어오도록 자동으로 맞춤
                List<LatLng> allPoints = new ArrayList<>();
                allPoints.addAll(RoutePoints.WANGSIMNI_ROUTE_1);
                allPoints.addAll(RoutePoints.WANGSIMNI_ROUTE_2);
                allPoints.addAll(RoutePoints.WANGSIMNI_ROUTE_3);
                LatLng[] boundsPoints = allPoints.toArray(new LatLng[0]);
                int paddingPx = dpToPx(100); // 지도가 전체 화면이라 위 토글/아래 하단바에 노선이 가리지 않게 여백 넉넉히
                kakaoMap.moveCamera(CameraUpdateFactory.fitMapPoints(boundsPoints, paddingPx, 17));

                // 왕십리 1호차, 2호차 실시간 위치 동시 구독
                for (int i = 0; i < BUS_IDS.size(); i++) {
                    listenBusLocation(BUS_IDS.get(i), BUS_NODE_NAMES.get(i));
                }
                // 기사님 앱 [운행 시작] / [운행 종료] 상태도 같이 구독
                for (String busId : BUS_IDS) {
                    controls.add(BusControl.listen(busId, on -> {
                        controlOn.put(busId, on);
                        renderArrivals();
                    }));
                }
            }

            @Override
            public LatLng getPosition() {
                return LatLng.from(37.5565, 127.0423);
            }

            @Override
            public int getZoomLevel() {
                return 15;
            }
        });

        // 3-1. 운행 공지 배너 + 시간표 설정(소요시간) 구독
        NoticeBanner.attach(this, R.id.noticeBanner);
        ScheduleRepository.start();

        // 4. 뒤로가기 버튼
        ImageView btnBack = findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> finish());
    }

    /** 선택한 정류장에 맞게 진행률 바 라벨을 바꾸고 이번/다음 버스를 다시 계산 */
    private void applySelectedStop() {
        MainActivity.lastStopIsSchool = schoolSelected;
        if (stopMarkers != null) stopMarkers.setSelected(schoolSelected ? "school" : "station");
        if (schoolSelected) {
            sheetController.setArrivalStop("한양여대 정문 앞");
            sheetController.setStopLabels("왕십리역", "한양여대");
        } else {
            sheetController.setArrivalStop("왕십리역");
            sheetController.setStopLabels("한양여대", "왕십리역");
        }
        sheetController.showQueue(schoolSelected ? schoolSummary : stationSummary);
        renderArrivals();
    }

    // ───────────────────────── 이번 버스 / 다음 버스 ─────────────────────────

    /** 한 버스의 "선택한 정류장까지" 도착 정보 */
    private static class Arrival {
        final int etaMinutes;
        final float progress;

        Arrival(int etaMinutes, float progress) {
            this.etaMinutes = etaMinutes;
            this.progress = progress;
        }
    }

    /**
     * 고른 정류장의 이번/다음 버스 줄 표시 (계산은 BusBoard → ArrivalPlanner — 홈 화면도 똑같은 계산)
     *   - 그 정류장으로 달리는 중인 버스: 기사님 앱 토막 ETA
     *       왕십리역 탭 = 가는 길 버스만, 한양여대 탭 = 오는 길 버스만
     *   - 출발 전 버스: 시간표 출발 시각 + 토막 시간 합 → "N분 후"
     */
    private void renderArrivals() {
        if (!firstDataReceived) return;
        final String selectedStop = schoolSelected ? BusStatus.SCHOOL : BusStatus.STATION;
        List<BusBoard.Entry> entries = new ArrayList<>();
        for (String busId : BUS_IDS) {
            BusInfo info = busInfos.get(busId);
            // 위치가 아직 안 왔어도 [운행 시작]이 눌려 있으면 넣는다 (시간표 기반 ETA를 보여 주려고)
            if (info == null && !controlOn.containsKey(busId)) continue;
            BusStatus.Input in = info != null ? info.input : new BusStatus.Input();
            in.switchedOn = controlOn.get(busId);
            entries.add(new BusBoard.Entry(busId, in, null));
        }
        List<BusStatus> ranked = BusBoard.rank(entries, selectedStop, System.currentTimeMillis());
        sheetController.showStatus(false, BusBoard.at(ranked, 0));
        sheetController.showStatus(true, BusBoard.at(ranked, 1));

        // 지도 아이콘 말풍선: 이번 버스 = "이번 · N분"(보라 글씨 + 테두리 깜빡임), 다음 버스 = "다음 · N분"
        //   아래 실시간 도착 정보의 이번/다음 버스 줄과 같은 버스에 붙는다.
        //   ① 그 정류장으로 달리는 중인 버스 → 그 버스에 붙인다
        //   ② 아직 출발 전(시간표로 구한 줄)이라 어느 버스인지 모를 때 → 지도 위에 떠 있는 나머지 버스에 붙인다
        //      (예: 왕십리역 방면에서 다른 버스가 학교로 돌아가는 중 → 그 버스가 다음 버스)
        if (markerStyler != null) {
            final long now = System.currentTimeMillis();
            String[] owner = new String[2];
            String[] texts = new String[2];
            for (int i = 0; i < 2; i++) {
                BusStatus s = BusBoard.at(ranked, i);
                texts[i] = BusBoard.shortText(s);
                if (texts[i] != null && s.busId != null) owner[i] = s.busId;
            }
            for (int i = 0; i < 2; i++) {
                if (texts[i] == null || owner[i] != null) continue;
                for (String busId : BUS_IDS) {
                    if (busId.equals(owner[0]) || busId.equals(owner[1])) continue;
                    if (!onMap(busId, now)) continue;
                    if (!headsTo(busId, selectedStop)) continue;   // 반대 방향으로 가는 버스에는 붙이지 않음
                    owner[i] = busId;
                    break;
                }
            }
            for (int i = 0; i < 2; i++) {
                if (owner[i] != null) {
                    markerStyler.setRole(owner[i], i == 0 ? BusMarkerStyler.ROLE_FIRST : BusMarkerStyler.ROLE_SECOND, texts[i]);
                }
            }
            for (String busId : BUS_IDS) {
                if (!busId.equals(owner[0]) && !busId.equals(owner[1])) {
                    markerStyler.setRole(busId, BusMarkerStyler.ROLE_NONE, null);
                }
            }
        }
    }

    /**
     * 시간표로 구한 줄(어느 버스인지 모름)의 말풍선을 붙여도 되는 버스인지.
     *   왕십리역 방면 → 학교에서 대기 중인 버스만 (곧 왕십리역으로 출발할 버스)
     *   한양여대 방면 → 왕십리역으로 가는 중이거나 역에 도착한 버스만 (곧 학교로 돌아올 버스)
     *   학교로 돌아오는 버스가 "왕십리역 방면" 말풍선을 다는 일이 없게 한다. 맞는 버스가 없으면 말풍선을 달지 않는다.
     */
    private boolean headsTo(String busId, String stop) {
        BusInfo info = busInfos.get(busId);
        if (info == null) return false;
        String state = info.input.state;
        return BusStatus.STATION.equals(stop) ? "waiting".equals(state) : "outbound".equals(state);
    }

    /** 지도 위에 운행 중인 버스로 떠 있는지 (위치 살아 있음 + 차고지 아님 + [운행 종료] 아님) */
    private boolean onMap(String busId, long now) {
        BusInfo info = busInfos.get(busId);
        if (info == null || busMarkers.get(busId) == null) return false;
        BusStatus.Input in = info.input;
        return !Boolean.FALSE.equals(in.switchedOn)
                && BusStatus.isLive(in, now, BusFreshness.STALE_MS)
                && !BusStatus.atGarage(in);
    }

    /**
     * 버스 아이콘 전용 라벨 레이어.
     *   기본 레이어는 라벨끼리 겹치면 하나를 숨긴다(경쟁). 말풍선이 붙어 아이콘이 커지면
     *   정류장 라벨이나 다른 버스와 겹쳐서 "다음 버스" 말풍선이 가끔 사라졌다.
     *   → 경쟁하지 않는(CompetitionType.None) 레이어를 따로 만들어 항상 보이게 한다.
     */
    private LabelLayer busLayer() {
        LabelManager lm = kakaoMap.getLabelManager();
        LabelLayer layer = lm.getLayer(BUS_LAYER_ID);
        if (layer == null) {
            layer = lm.addLayer(LabelLayerOptions.from(BUS_LAYER_ID)
                    .setOrderingType(OrderingType.Rank)
                    .setCompetitionUnit(CompetitionUnit.IconAndText)
                    .setCompetitionType(CompetitionType.None)
                    .setZOrder(10001));
        }
        return layer != null ? layer : lm.getLayer();
    }

    private Arrival arrivalFor(BusInfo info) {
        if (info.alongMeters < 0 || loopLength <= 0) return null;

        double a = info.alongMeters;
        double s = schoolAlong;
        double l = loopLength;
        if (s <= 0 || s >= l) return null;
        double metersPerMin = (l - s) / schoolToStationMin(); // 시간표 기준 평균 속도

        // 진행 방향 기준 "앞으로 남은 거리"
        //   정방향: 왕십리역 → (마장역 쪽) → 한양여대 → (한양대역 쪽) → 왕십리역
        //   역방향: 왕십리역 → (한양대역 쪽) → 한양여대 → (마장역 쪽) → 왕십리역
        double distToStation, distToSchool, legToStation, legToSchool;
        if (!info.reverse) {
            distToStation = l - a;
            distToSchool = a < s ? s - a : (l - a) + s;
            legToStation = l - s; // 한양여대 → 왕십리역 구간 길이
            legToSchool = s;      // 왕십리역 → 한양여대 구간 길이
        } else {
            distToStation = a;
            distToSchool = a > s ? a - s : a + (l - s);
            legToStation = s;
            legToSchool = l - s;
        }

        // 왕십리역까지 남은 분: 기사님 앱 값 우선, 없으면 남은 거리로 추정
        double toStation = info.etaToStation != null ? info.etaToStation : distToStation / metersPerMin;

        double eta;
        float progress;
        if (schoolSelected) {
            eta = toStation + (distToSchool - distToStation) / metersPerMin;
            boolean schoolIsNext = distToSchool < distToStation;
            progress = schoolIsNext ? (float) (1 - distToSchool / legToSchool) : 0f;
        } else {
            eta = toStation;
            boolean stationIsNext = distToStation < distToSchool;
            progress = stationIsNext ? (float) (1 - distToStation / legToStation) : 0f;
        }
        progress = Math.max(0f, Math.min(1f, progress));
        return new Arrival((int) Math.max(0, Math.round(eta)), progress);
    }

    /** 오래된(운행 중이 아닌) 버스는 지도에서 숨기고, 다시 위치가 오면 보이게 한 뒤 이번/다음 버스 다시 계산 */
    private void refreshStaleBuses() {
        for (Map.Entry<String, BusInfo> entry : busInfos.entrySet()) {
            Label marker = busMarkers.get(entry.getKey());
            if (marker == null) continue;
            if (BusFreshness.isStale(entry.getValue().timestampMillis)) {
                marker.hide();
            } else {
                marker.show();
            }
        }
        renderArrivals();
    }

    // ───────────────────────── 지도 그리기 ─────────────────────────

    // 노선 폴리라인 그리기 (색 + 테두리색 + 두께를 각 노선마다 다르게 줄 수 있도록)
    private Polyline drawRoutePolyline(Polyline existingPolyline, List<LatLng> routePoints, int lineColor, int outlineColor, int lineWidthDp) {
        if (routePoints == null || routePoints.size() < 2 || kakaoMap == null) return existingPolyline;
        int lineWidthPx = dpToPx(lineWidthDp);

        MapPoints mapPoints = MapPoints.fromLatLng(routePoints);

        // PolylineStyle -> PolylineStyles -> PolylineStylesSet 순서로 감싸야 함
        PolylineStyle style = PolylineStyle.from(lineWidthPx, lineColor, dpToPx(2), outlineColor); // 흰 테두리
        PolylineStyles styles = PolylineStyles.from(style);
        PolylineStylesSet stylesSet = PolylineStylesSet.from(styles);

        if (existingPolyline == null) {
            // 최초 생성
            PolylineOptions options = PolylineOptions.from(mapPoints, stylesSet);
            return kakaoMap.getShapeManager().getLayer().addPolyline(options);
        } else {
            // 기존 폴리라인 스타일 + 좌표 갱신
            existingPolyline.changeStylesAndMapPoints(stylesSet, Arrays.asList(mapPoints));
            return existingPolyline;
        }
    }

    // 셔틀 운행 구역을 반투명 색으로 칠하기 (노선 폴리라인보다 먼저 호출해야 노선이 위에 보임)
    private void drawAreaPolygon(List<LatLng> areaPoints) {
        if (kakaoMap == null || areaPoints == null || areaPoints.size() < 3) return;
        int fillColor = Color.parseColor("#22A58CE6"); // 앞 2자리(22)가 투명도, 연보라 (숫자 클수록 진함)
        PolygonOptions options = PolygonOptions.from(MapPoints.fromLatLng(areaPoints), fillColor);
        areaPolygon = kakaoMap.getShapeManager().getLayer().addPolygon(options);
    }

    // dp 값을 기기 밀도에 맞는 px 값으로 변환 (라인 두께를 기기별로 동일하게 보이도록)
    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    // ───────────────────────── Firebase ─────────────────────────

    /** etaMinutes가 Firebase에 Int/Long/Double 어떤 타입으로 저장돼 있어도 안전하게 읽어온다.
     *  (getValue(Integer.class)로 바로 읽으면 저장 타입에 따라 DatabaseException이 나면서 앱이 죽을 수 있음) */
    private static Integer readEtaMinutes(DataSnapshot snapshot) {
        Object raw = snapshot.child("etaMinutes").getValue();
        if (raw instanceof Number) {
            return ((Number) raw).intValue();
        }
        return null;
    }

    // 각 버스(1호차, 2호차)의 Firebase 위치 구독 → 마커 이동 + 이번/다음 버스 다시 계산
    // RTDB 구조: bus_locations / 왕십리역 방면(DIRECTION) / 왕십리역 N호차(busNodeName) / {latitude, longitude, etaMinutes, ...}
    private void listenBusLocation(String busId, String busNodeName) {
        DatabaseReference busRef = FirebaseDatabase.getInstance()
                .getReference("bus_locations")
                .child(DIRECTION)
                .child(busNodeName);

        ValueEventListener listener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                try {
                    firstDataReceived = true;
                    if (!snapshot.exists()) {
                        // 기사님 앱이 측정을 끝내면 노드를 지운다 → 바로 "운행종료"
                        BusInfo gone = busInfos.get(busId);
                        if (gone != null) gone.input.present = false;
                        Label m = busMarkers.get(busId);
                        if (m != null) m.hide();
                        renderArrivals();
                        return;
                    }
                    Double latitude = snapshot.child("latitude").getValue(Double.class);
                    Double longitude = snapshot.child("longitude").getValue(Double.class);
                    Integer etaMinutes = readEtaMinutes(snapshot);
                    if (latitude == null || longitude == null || kakaoMap == null) return;

                    LatLng busPosition = LatLng.from(latitude, longitude);

                    // 1) 마커 갱신 (1·2호차 모두 동그란 보라 버스 아이콘, 기울이지 않고 위치만 이동)
                    int iconRes = R.drawable.ic_bus_marker_live;
                    double heading = busHeading.update(busId, busPosition);
                    Label existingMarker = busMarkers.get(busId);
                    if (existingMarker == null) {
                        // 최초 마커 생성 (처음부터 진행 방향 각도로)
                        LabelStyles styles = markerStyler.initialStyles(busId, iconRes, heading);
                        LabelLayer layer = busLayer();   // 경쟁 없는 버스 전용 레이어 (말풍선이 숨지 않게)
                        Label newMarker = layer.addLabel(LabelOptions.from(busPosition).setStyles(styles));
                        busMarkers.put(busId, newMarker);
                        markerStyler.rotate(busId, newMarker, iconRes, heading); // 동그란 아이콘: 테두리 깜빡임 시작
                    } else {
                        // 기존 마커 위치 이동 + 노선이 꺾이면 각도도 부드럽게 꺾기
                        existingMarker.moveTo(busPosition);
                        existingMarker.show();   // 운행 종료로 숨겼던 아이콘이 다시 운행하면 보이게
                        markerStyler.rotate(busId, existingMarker, iconRes, heading);
                    }

                    // 2) 노선 위 위치 + 왕십리역 ETA 저장 → 이번/다음 버스 다시 계산
                    BusInfo info = busInfos.get(busId);
                    if (info == null) {
                        info = new BusInfo();
                        busInfos.put(busId, info);
                    }
                    info.etaToStation = etaMinutes;
                    info.timestampMillis = BusFreshness.readTimestamp(snapshot);
                    BusBoard.readStatusInput(snapshot, info.input, latitude, longitude, info.timestampMillis);

                    double previousAlong = info.alongMeters;
                    info.alongMeters = RouteProgressUtils.projectAlong(
                            busPosition, RoutePoints.WANGSIMNI_ROUTE_1, loopCum, previousAlong);

                    // 정방향/역방향 판단: 노선 위에서 앞으로 갔는지 뒤로 갔는지 (순환 경계 넘는 경우 보정)
                    if (previousAlong >= 0) {
                        double moved = info.alongMeters - previousAlong;
                        if (moved > loopLength / 2) moved -= loopLength;
                        if (moved < -loopLength / 2) moved += loopLength;
                        if (Math.abs(moved) >= DIRECTION_MIN_MOVE_M) info.reverse = moved < 0;
                    }

                    refreshStaleBuses(); // 숨김/표시 + 이번/다음 버스 다시 계산
                } catch (Exception e) {
                    // 예상 못한 값(타입 불일치 등)이 와도 앱이 죽지 않고 로그만 남기도록 방어
                    android.util.Log.e("WangsimniActivity", busId + " 위치 데이터 처리 중 오류", e);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                android.util.Log.e("WangsimniActivity", busId + " 위치 구독 실패", error.toException());
            }
        };

        busRef.addValueEventListener(listener);

        // 메모리 해제용 저장
        busRefs.put(busId, busRef);
        busListeners.put(busId, listener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mapView != null) mapView.resume();
        staleHandler.removeCallbacks(staleChecker);
        staleHandler.postDelayed(staleChecker, STALE_CHECK_MS);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mapView != null) mapView.pause();
        staleHandler.removeCallbacks(staleChecker);
    }

    @Override
    protected void onStart() {
        super.onStart();
        // 두 정류장 줄 혼잡도를 실시간으로 받아서, 지금 고른 정류장 것만 칩에 표시
        stationQueue = QueueRepository.listen(QueueRepository.STATION, s -> {
            stationSummary = s;
            if (!schoolSelected) sheetController.showQueue(s);
        });
        schoolQueue = QueueRepository.listen(QueueRepository.SCHOOL, s -> {
            schoolSummary = s;
            if (schoolSelected) sheetController.showQueue(s);
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (stationQueue != null) stationQueue.stop();
        if (schoolQueue != null) schoolQueue.stop();
        stationQueue = null;
        schoolQueue = null;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // 모든 버스의 Firebase 리스너 해제 (메모리 누수 방지)
        for (String busId : BUS_IDS) {
            DatabaseReference ref = busRefs.get(busId);
            ValueEventListener listener = busListeners.get(busId);
            if (ref != null && listener != null) {
                ref.removeEventListener(listener);
            }
        }
        busRefs.clear();
        busListeners.clear();
        for (BusControl c : controls) c.stop();
        controls.clear();

        if (markerStyler != null) {
            markerStyler.release();
        }

        if (sheetController != null) {
            sheetController.onDestroy();
        }
    }
}