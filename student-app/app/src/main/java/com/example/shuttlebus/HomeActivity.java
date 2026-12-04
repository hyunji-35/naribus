package com.example.shuttlebus;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.shuttlebus.data.Notice;
import com.example.shuttlebus.data.NoticeRepository;
import com.example.shuttlebus.data.SampleSeeder;
import com.example.shuttlebus.data.ScheduleConfig;
import com.example.shuttlebus.data.ScheduleRepository;
import com.example.shuttlebus.data.Session;
import com.example.shuttlebus.data.StatsRecorder;
import com.example.shuttlebus.data.UserAccess;
import com.example.shuttlebus.lostitem.LostItemListActivity;
import com.example.shuttlebus.mypage.MyPageActivity;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.kakao.vectormap.LatLng;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * ▶ 홈 화면 (리디자인).
 *
 *   1) 인사말 + "한양여자대학교 셔틀버스" + 운행 상태 (운행 중 / 셔틀 위치 확인 중 / 운행 종료 / 운휴일)
 *   2) 메인 카드: 내 위치에서 더 가까운 정류장(왕십리역 / 한양여대 정문)에 먼저 오는 셔틀의 도착 시간
 *      + 다음 셔틀 + 진행 바("지금 여기!")
 *      위치 권한이 없거나 위치를 못 잡으면 왕십리역을 보여준다.
 *      [실시간 위치] → 지도 화면(그 정류장 탭), [혼잡도 투표] → 정류장 줄 혼잡도 투표 화면
 *   3) 다른 정류장: 메인 카드에 안 나온 정류장(지도 화면과 같은 방식으로 계산한 도착 시간) / 한양대·마장역(준비 중)
 *   4) 운행 공지: 관리자가 올린 공지 최근 2건 (누르면 전체 내용, 더보기 → 전체 목록)
 *   5) 배너: HomeBanners.java 의 목록을 4초마다 넘겨서 보여줌
 *
 * ▶ 도착 시간 계산은 지도 화면(WangsimniActivity)과 같은 기준이다.
 *   - 왕십리역: Firebase etaMinutes (기사님 앱이 올려주는 왕십리역까지 남은 분)
 *   - 한양여대: 왕십리역 ETA + (학교까지 남은 거리 - 왕십리역까지 남은 거리) ÷ 평균 속도
 *   - 노선을 반대로 도는 버스, 3분 넘게 위치가 안 올라온 버스도 지도 화면과 똑같이 처리한다.
 */
public class HomeActivity extends PhoneSizedActivity {

    private static final String TAG = "HomeActivity";

    // 지도 화면(WangsimniActivity)과 같은 RTDB 경로
    private static final String WANGSIMNI_DIRECTION = "왕십리역 방면";
    private static final String[] WANGSIMNI_NODES = {"왕십리역 1호차", "왕십리역 2호차"};
    /** 한양여대 위치 (지도 화면과 같은 값) */
    private static final LatLng SCHOOL_POSITION = LatLng.from(37.5589, 127.0497);

    /** 시계 · 운행 상태 · 도착 시간을 다시 계산하는 주기 */
    private static final long TICK_MS = 30 * 1000L;
    /** 배너가 넘어가는 간격 */
    private static final long BANNER_MS = 4000L;
    /** 내 위치(가까운 정류장)를 다시 확인하는 최소 간격 */
    private static final long LOCATE_INTERVAL_MS = 2 * 60 * 1000L;
    private static final String PREFS = "home_prefs";
    private static final String KEY_ASKED_LOCATION = "asked_location_permission";

    /** 노선 위에서 이만큼(m) 이상 움직여야 방향(정방향/역방향)을 다시 판단 */
    private static final double DIRECTION_MIN_MOVE_M = 10;

    /** 버스 한 대의 최신 정보 */
    private static class Bus {
        final String id;           // 지도 화면과 같은 버스 ID (wangsimni_bus_1 / wangsimni_bus_2)
        Integer etaToStation;      // 기사님 앱 etaMinutes (왕십리역까지 남은 분)
        Long timestampMillis;      // 위치를 올린 시각
        double along = -1;         // 노선 첫 점(왕십리역)부터 버스까지 거리(m)
        boolean reverse;           // 노선을 반대로 도는 중
        boolean hasData;           // 위치를 한 번이라도 받았는지 (지도 화면 busInfos 에 들어간 버스와 같은 기준)
        boolean controlKnown;      // [운행 시작]/[운행 종료] 값을 한 번이라도 받았는지
        final BusStatus.Input input = new BusStatus.Input(); // 상태 판단에 쓰는 기사님 앱 값

        Bus(String id) {
            this.id = id;
        }
    }

    /** 한 정류장 기준 도착 정보 */
    private static class Arrival {
        final int eta;
        final float progress;      // 그 정류장으로 가는 구간의 진행률 (다른 정류장을 먼저 들르면 0)

        Arrival(int eta, float progress) {
            this.eta = eta;
            this.progress = progress;
        }
    }

    private final Bus[] buses = {new Bus("wangsimni_bus_1"), new Bus("wangsimni_bus_2")};
    /** Firebase에서 한 번이라도 응답을 받았는지 (그 전에는 "위치 확인 중"을 그대로 둔다) */
    private boolean firstDataReceived;

    /** 메인 카드 정류장: false = 왕십리역(기본), true = 한양여대 정문 */
    private boolean mainIsSchool = false;
    /** 위치로 정해졌는지 (배지에 "내 근처" 표시) */
    private boolean mainByLocation = false;
    private long lastLocateAt = 0;
    private boolean locating = false;

    /** 위치 권한 요청 결과 → 허용하면 바로 가까운 정류장 찾기 */
    private final ActivityResultLauncher<String[]> locationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (NearestStop.hasPermission(this)) {
                    lastLocateAt = 0;
                    locateNearestStop();
                }
            });
    private double[] loopCum;
    private double loopLength, schoolAlong;

    // 화면
    private TextView tvGreeting, tvStatus;
    private TextView tvMainBadge, tvMainStop;
    private TextView tvMainEta, tvMainEtaUnit, tvMainSub, tvStripBubble, tvStripStart, tvStripEnd;
    private View strip, stripFill, stripBus;
    private View cardSchool, cardHanyang;
    private WeatherEffectView weatherEffect;
    private LinearLayout noticeList;
    private ImageView bannerImage, bannerEmblem;
    private View bannerText;
    private TextView bannerTitle, bannerSub;
    private LinearLayout bannerDots;
    private int bannerIndex = 0;

    private List<Notice> notices = new ArrayList<>();

    private final List<DatabaseReference> refs = new ArrayList<>();
    private final List<ValueEventListener> listeners = new ArrayList<>();
    /** 기사님 앱 [운행 시작] / [운행 종료] 구독 */
    private final List<BusControl> controls = new ArrayList<>();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            render();
            handler.postDelayed(this, TICK_MS);
        }
    };
    private final Runnable bannerTicker = new Runnable() {
        @Override
        public void run() {
            if (HomeBanners.BANNERS.size() > 1) {
                showBanner((bannerIndex + 1) % HomeBanners.BANNERS.size(), true);
                handler.postDelayed(this, BANNER_MS);
            }
        }
    };

    /** 관리자가 시간표·운휴일을 바꾸면 운행 상태 / 소요시간을 바로 다시 계산 */
    private final ScheduleRepository.Listener scheduleListener = config -> {
        if (tvStatus != null) render();
    };
    private final NoticeRepository.Listener noticeListener = all -> {
        notices = all;
        renderNotices();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        // 맨 위 상태바(시계·배터리 줄)를 홈 배경색(흰색)과 맞추기
        getWindow().setStatusBarColor(Color.WHITE);

        // 도착 시간 계산용 노선 정보 (지도 화면과 같은 노선)
        loopCum = RouteProgressUtils.cumulativeMeters(RoutePoints.WANGSIMNI_ROUTE_1);
        loopLength = loopCum[loopCum.length - 1];
        schoolAlong = RouteProgressUtils.alongOfNearestPoint(SCHOOL_POSITION, RoutePoints.WANGSIMNI_ROUTE_1, loopCum);

        bindViews();
        setupClicks();
        setupBottomNav();
        setupBanner();
        setupWeatherCard();
        listenBuses();

        // ▼ 관리자 모드와 연결되는 부분
        //   - 운행 공지 / 시간표·운휴일 설정 실시간 구독
        //   - 사용자 목록(관리자 화면)에 내 정보 기록 + 이용 통계(접속 수) 기록
        NoticeRepository.start();
        NoticeRepository.addListener(noticeListener);
        ScheduleRepository.start();
        ScheduleRepository.addListener(scheduleListener);
        UserAccess.touchMyProfile();
        StatsRecorder.recordAppOpen();

        //   - 관리자 계정이면: 원래 예시 글(커뮤니티 3개 + 분실물 6개)을 Firestore에 한 번만 넣기
        UserAccess.isAdmin(isAdmin -> {
            if (isAdmin) SampleSeeder.seedIfNeeded(this);
        });

        render();
    }

    private void bindViews() {
        tvGreeting = findViewById(R.id.tvHomeGreeting);
        tvStatus = findViewById(R.id.tvHomeStatus);
        tvMainBadge = findViewById(R.id.homeMainBadge);
        tvMainStop = findViewById(R.id.homeMainStop);
        tvMainEta = findViewById(R.id.homeMainEta);
        tvMainEtaUnit = findViewById(R.id.homeMainEtaUnit);
        tvMainSub = findViewById(R.id.homeMainSub);
        strip = findViewById(R.id.homeStrip);
        stripFill = findViewById(R.id.homeStripFill);
        stripBus = findViewById(R.id.homeStripBus);
        tvStripBubble = findViewById(R.id.homeStripBubble);
        tvStripStart = findViewById(R.id.homeStripStartLabel);
        tvStripEnd = findViewById(R.id.homeStripEndLabel);
        cardSchool = findViewById(R.id.homeCardSchool);
        weatherEffect = findViewById(R.id.homeWeatherEffect);
        cardHanyang = findViewById(R.id.homeCardHanyang);
        noticeList = findViewById(R.id.homeNoticeList);
        bannerImage = findViewById(R.id.homeBannerImage);
        bannerEmblem = findViewById(R.id.homeBannerEmblem);
        bannerText = findViewById(R.id.homeBannerText);
        bannerTitle = findViewById(R.id.homeBannerTitle);
        bannerSub = findViewById(R.id.homeBannerSub);
        bannerDots = findViewById(R.id.homeBannerDots);

        // 작은 카드: cardSchool 자리는 "메인 카드에 안 나온 정류장" (render()에서 글자/색을 정함)
        setupStopCard(cardHanyang, "한양대·마장역", Color.parseColor("#E84E8A"));
        showStopEta(cardHanyang, null, "준비 중");
        ((TextView) cardHanyang.findViewById(R.id.stopSub)).setText("운행 정보 준비 중");
    }

    private void setupClicks() {
        View.OnClickListener openMain = v -> openMap(mainIsSchool);
        findViewById(R.id.homeMainCard).setOnClickListener(openMain);
        findViewById(R.id.homeBtnLive).setOnClickListener(openMain);
        // [혼잡도 투표] → 왕십리역 / 한양여대 정문 정류장 줄 투표 화면
        findViewById(R.id.homeBtnQueue).setOnClickListener(v ->
                startActivity(new Intent(this, QueueVoteActivity.class)));
        findViewById(R.id.homeAllTimetable).setOnClickListener(v -> openTimetable());
        cardSchool.setOnClickListener(v -> openMap(!mainIsSchool));
        cardHanyang.setOnClickListener(v ->
                Toast.makeText(this, "한양대·마장역 셔틀 정보는 준비 중이에요", Toast.LENGTH_SHORT).show());
        findViewById(R.id.homeNoticeMore).setOnClickListener(v -> showAllNotices());
    }

    private void openMap(boolean schoolTab) {
        Intent intent = new Intent(this, WangsimniActivity.class);
        intent.putExtra(WangsimniActivity.EXTRA_STOP_SCHOOL, schoolTab);
        startActivity(intent);
    }

    private void openTimetable() {
        startActivity(new Intent(this, TimetableActivity.class));
    }

    // ───────────────────────── Firebase: 버스 위치 ─────────────────────────

    private void listenBuses() {
        for (int i = 0; i < WANGSIMNI_NODES.length; i++) {
            final Bus bus = buses[i];
            final String node = WANGSIMNI_NODES[i];
            DatabaseReference ref = FirebaseDatabase.getInstance()
                    .getReference("bus_locations")
                    .child(WANGSIMNI_DIRECTION)
                    .child(node);

            ValueEventListener listener = new ValueEventListener() {
                @Override
                public void onDataChange(@NonNull DataSnapshot snapshot) {
                    // ▼ 지도 화면(WangsimniActivity)과 똑같이 읽는다
                    firstDataReceived = true;
                    if (!snapshot.exists()) {
                        // 기사님 앱이 측정을 끝내면 노드를 지운다 → 바로 "운행종료"
                        if (bus.hasData) bus.input.present = false;
                        render();
                        return;
                    }
                    Object lat = snapshot.child("latitude").getValue();
                    Object lng = snapshot.child("longitude").getValue();
                    if (!(lat instanceof Number) || !(lng instanceof Number)) return;
                    double la = ((Number) lat).doubleValue();
                    double lo = ((Number) lng).doubleValue();

                    Object eta = snapshot.child("etaMinutes").getValue();
                    bus.etaToStation = eta instanceof Number ? ((Number) eta).intValue() : null;
                    bus.timestampMillis = BusFreshness.readTimestamp(snapshot);
                    BusBoard.readStatusInput(snapshot, bus.input, la, lo, bus.timestampMillis);
                    bus.hasData = true;

                    LatLng pos = LatLng.from(la, lo);
                    double previous = bus.along;
                    bus.along = RouteProgressUtils.projectAlong(pos, RoutePoints.WANGSIMNI_ROUTE_1, loopCum, previous);
                    // 정방향 / 역방향 판단 (지도 화면과 같은 방식)
                    if (previous >= 0) {
                        double moved = bus.along - previous;
                        if (moved > loopLength / 2) moved -= loopLength;
                        if (moved < -loopLength / 2) moved += loopLength;
                        if (Math.abs(moved) >= DIRECTION_MIN_MOVE_M) bus.reverse = moved < 0;
                    }
                    render();
                }

                @Override
                public void onCancelled(@NonNull DatabaseError error) {
                    Log.e(TAG, node + " 구독 실패", error.toException());
                }
            };
            ref.addValueEventListener(listener);
            refs.add(ref);
            listeners.add(listener);

            // [운행 시작]이 눌려 있으면 위치가 오기 전에도 시간표 기반 ETA, [운행 종료]면 운행종료
            controls.add(BusControl.listen(bus.id, on -> {
                bus.input.switchedOn = on;
                bus.controlKnown = true;
                render();
            }));
        }
    }

    /** 한 버스의 정류장별 도착 정보 (지도 화면 WangsimniActivity.arrivalFor 와 같은 계산) */
    private Arrival arrivalFor(Bus bus, boolean toSchool) {
        double a = bus.along, s = schoolAlong, l = loopLength;
        if (s <= 0 || s >= l) return null;
        double metersPerMin = (l - s) / Math.max(1, ScheduleRepository.current().schoolToStationMin);

        double distToStation, distToSchool, legToStation, legToSchool;
        if (!bus.reverse) {
            distToStation = l - a;
            distToSchool = a < s ? s - a : (l - a) + s;
            legToStation = l - s;
            legToSchool = s;
        } else {
            distToStation = a;
            distToSchool = a > s ? a - s : a + (l - s);
            legToStation = s;
            legToSchool = l - s;
        }
        double toStation = bus.etaToStation != null ? bus.etaToStation : distToStation / metersPerMin;

        double eta;
        float progress;
        if (toSchool) {
            eta = toStation + (distToSchool - distToStation) / metersPerMin;
            progress = distToSchool < distToStation ? (float) (1 - distToSchool / legToSchool) : 0f;
        } else {
            eta = toStation;
            progress = distToStation < distToSchool ? (float) (1 - distToStation / legToStation) : 0f;
        }
        return new Arrival((int) Math.max(0, Math.round(eta)), Math.max(0f, Math.min(1f, progress)));
    }

    /**
     * 정류장 기준 이번/다음 버스 상태 — 지도 화면 "실시간 도착 정보"와 같은 계산(BusBoard)
     * [0] = 이번 버스, [1] = 다음 버스
     */
    private List<BusStatus> ranked(boolean toSchool) {
        return BusBoard.rank(entries(), toSchool ? BusStatus.SCHOOL : BusStatus.STATION, System.currentTimeMillis());
    }

    /** 위치를 한 번이라도 받은 버스 (지도 화면 busInfos 와 같은 기준) */
    private List<BusBoard.Entry> entries() {
        List<BusBoard.Entry> entries = new ArrayList<>();
        for (Bus bus : buses) {
            if (bus.hasData || bus.controlKnown) entries.add(new BusBoard.Entry(bus.id, bus.input, null));
        }
        return entries;
    }

    /** "다음 셔틀 …" 뒤에 붙일 글자 (N분 후 / 08:04 도착 예정 / 도착 / 곧 도착) */
    private static String nextText(BusStatus s) {
        if (s.kind == BusStatus.Kind.ARRIVED) return "도착";
        if (s.kind == BusStatus.Kind.SOON) return "곧 도착";
        return s.text();
    }

    // ───────────────────────── 화면 그리기 ─────────────────────────

    private void render() {
        Calendar now = Calendar.getInstance();
        // ▼ 지도 화면 "실시간 도착 정보"와 같은 계산 (BusBoard)
        List<BusStatus> main = ranked(mainIsSchool);
        List<BusStatus> other = ranked(!mainIsSchool);
        BusStatus first = BusBoard.at(main, 0);
        BusStatus second = BusBoard.at(main, 1);
        int running = BusBoard.liveCount(entries(), now.getTimeInMillis());   // 실제로 위치가 살아 있는 버스

        // 1) 인사말 + 운행 상태
        int hour = now.get(Calendar.HOUR_OF_DAY);
        tvGreeting.setText(hour >= 5 && hour < 11 ? "좋은 아침이에요!"
                : hour < 17 && hour >= 11 ? "좋은 오후예요!"
                : hour < 22 && hour >= 17 ? "좋은 저녁이에요!"
                : "오늘도 수고 많았어요!");

        ScheduleConfig schedule = ScheduleRepository.current();
        String status;
        if (running > 0) {
            status = "운행 중";
        } else if (schedule.isHoliday(now)) {
            status = "오늘은 운행하지 않아요";
        } else if (schedule.isOperating(now)) {
            status = "셔틀 위치 확인 중";
        } else {
            status = "운행 종료";
        }
        String time = new SimpleDateFormat("a h:mm", Locale.KOREAN).format(now.getTime());
        tvStatus.setText(time + " · " + status);

        // 2) 메인 카드: 내 근처 정류장 (기본 왕십리역)
        String route = mainIsSchool ? "정문에서 왕십리역 가는 셔틀" : "왕십리역에서 학교 가는 셔틀";
        tvMainBadge.setText(mainByLocation ? "내 근처 · " + route : route);
        tvMainStop.setText(mainIsSchool ? "한양여대 정문" : "왕십리역 정류장");
        // 진행 바 기본 라벨 (버스가 달리는 구간을 알면 renderStrip 에서 그 구간으로 바뀜 — 지도 화면과 같음)
        tvStripStart.setText(mainIsSchool ? "왕십리역" : "한양여대");
        tvStripEnd.setText(mainIsSchool ? "한양여대" : "왕십리역");

        // 이번 버스: 지도 화면과 같은 글자 (N분 후 / 곧 도착 / 도착 / 차고지 / 운행종료)
        if (!firstDataReceived) {
            tvMainEta.setText("위치 확인 중");
            tvMainEta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
            tvMainEtaUnit.setVisibility(View.GONE);
        } else if (first.kind == BusStatus.Kind.ETA && first.minutes <= BusStatus.MAX_MINUTES_TEXT) {
            tvMainEta.setText(String.valueOf(first.minutes));
            tvMainEta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 52);
            tvMainEtaUnit.setVisibility(View.VISIBLE);
        } else {
            tvMainEta.setText(first.text());
            tvMainEta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
            tvMainEtaUnit.setVisibility(View.GONE);
        }
        if (!firstDataReceived || !BusBoard.isRunning(first)) {
            tvMainSub.setText(schedule.isOperating(now) ? "기사님이 운행을 시작하면 도착 정보가 나와요" : "지금은 운행 시간이 아니에요");
        } else {
            // 이번 버스가 아직 출발 전이면 시간표 출발 시각, 달리는 중이면 운행 대수
            String lead = first.scheduled
                    ? BusStatus.clock(first.departAtMillis) + " " + (mainIsSchool ? "왕십리역" : "학교") + " 출발 예정"
                    : "운행 중 셔틀 " + running + "대";
            tvMainSub.setText(lead + (BusBoard.isRunning(second) ? " · 다음 셔틀 " + nextText(second) : ""));
        }
        renderStrip(firstDataReceived ? first : null);

        // 3) 작은 카드: 메인 카드에 안 나온 정류장 (지도 화면에서 그 정류장 탭을 고른 것과 같은 결과)
        boolean otherIsSchool = !mainIsSchool;
        setupStopCard(cardSchool, otherIsSchool ? "한양여대 정문" : "왕십리역",
                Color.parseColor(otherIsSchool ? "#1D9E75" : "#7D4FE3"));
        String otherDir = otherIsSchool ? "왕십리역행" : "학교행";
        BusStatus o1 = BusBoard.at(other, 0);
        BusStatus o2 = BusBoard.at(other, 1);
        showStopStatus(cardSchool, firstDataReceived ? o1 : null);
        ((TextView) cardSchool.findViewById(R.id.stopSub)).setText(
                !firstDataReceived || !BusBoard.isRunning(o1) ? otherDir + " 탑승"
                        : otherDir + (BusBoard.isRunning(o2) ? " · 다음 " + nextText(o2) : ""));
    }

    /**
     * 진행 바: 지도 화면 "실시간 도착 정보" 게이지와 같은 값
     *   - 진행률 = 그 버스가 지금 달리는 구간(한양여대 → 왕십리역 또는 왕십리역 → 한양여대)에서 달린 비율
     *   - 양끝 라벨 = 그 구간의 정류장
     */
    private void renderStrip(BusStatus first) {
        if (first == null || !BusBoard.isRunning(first)) {
            stripBus.setVisibility(View.INVISIBLE);
            setFill(0f);
            return;
        }
        if (first.fromStop != null) tvStripStart.setText(first.fromStop);
        if (first.toStop != null) tvStripEnd.setText(first.toStop);

        boolean arriving = first.kind == BusStatus.Kind.SOON || first.kind == BusStatus.Kind.ARRIVED;
        String bubble;
        if (first.kind == BusStatus.Kind.SOON) {
            bubble = "곧 도착!";
        } else if (first.kind == BusStatus.Kind.ARRIVED) {
            bubble = "도착!";
        } else if (first.scheduled) {
            bubble = BusStatus.clock(first.departAtMillis) + " 출발 예정";   // 아직 출발 전 (게이지 0)
        } else {
            bubble = "지금 여기!";
        }
        tvStripBubble.setText(bubble);
        tvStripStart.setTypeface(null, Typeface.NORMAL);
        tvStripEnd.setTypeface(null, arriving ? Typeface.BOLD : Typeface.NORMAL);
        float p = first.progress;
        strip.post(() -> {
            int inset = dp(7);
            int trackWidth = strip.getWidth() - inset * 2;
            if (trackWidth <= 0) return;
            setFill(p);
            float center = inset + trackWidth * p;
            float x = center - stripBus.getWidth() / 2f;
            x = Math.max(0, Math.min(strip.getWidth() - stripBus.getWidth(), x));
            stripBus.setTranslationX(x);
            stripBus.setVisibility(View.VISIBLE);
        });
    }

    private void setFill(float ratio) {
        strip.post(() -> {
            int trackWidth = strip.getWidth() - dp(14);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) stripFill.getLayoutParams();
            lp.width = Math.max(0, Math.round(trackWidth * ratio));
            stripFill.setLayoutParams(lp);
        });
    }

    private void setupStopCard(View card, String title, int dotColor) {
        ((TextView) card.findViewById(R.id.stopTitle)).setText(title);
        card.findViewById(R.id.stopDot).setBackgroundTintList(ColorStateList.valueOf(dotColor));
    }

    /** 작은 카드: 지도 화면과 같은 상태 글자 (N → 숫자 + "분 후 도착", 그 밖에는 상태 글자). null = 아직 데이터 없음 */
    private void showStopStatus(View card, BusStatus st) {
        TextView tv = card.findViewById(R.id.stopEta);
        TextView unit = card.findViewById(R.id.stopEtaUnit);
        if (st != null && st.kind == BusStatus.Kind.ETA && st.minutes <= BusStatus.MAX_MINUTES_TEXT) {
            tv.setText(String.valueOf(st.minutes));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
            unit.setVisibility(View.VISIBLE);
        } else {
            tv.setText(st == null ? "위치 확인 중" : st.text());
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            unit.setVisibility(View.GONE);
        }
    }

    /** 작은 카드 ETA: 숫자 + "분 후 도착" / "곧 도착" / emptyText */
    private void showStopEta(View card, Integer eta, String emptyText) {
        TextView tv = card.findViewById(R.id.stopEta);
        TextView unit = card.findViewById(R.id.stopEtaUnit);
        if (eta == null) {
            tv.setText(emptyText);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            unit.setVisibility(View.GONE);
        } else if (eta <= 1) {
            tv.setText("곧 도착");
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            unit.setVisibility(View.GONE);
        } else {
            tv.setText(String.valueOf(eta));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
            unit.setVisibility(View.VISIBLE);
        }
    }

    // ───────────────────────── 내 위치 → 가까운 정류장 ─────────────────────────

    /**
     * 위치 권한이 있으면 가까운 정류장을 찾고,
     * 없으면 처음 한 번만 "왜 필요한지" 안내 후 권한을 물어본다 (거절하면 다시 묻지 않고 왕십리역으로 표시).
     */
    private void checkLocationAndLocate() {
        if (NearestStop.hasPermission(this)) {
            locateNearestStop();
            return;
        }
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (prefs.getBoolean(KEY_ASKED_LOCATION, false)) return;
        prefs.edit().putBoolean(KEY_ASKED_LOCATION, true).apply();
        new AlertDialog.Builder(this)
                .setTitle("가까운 정류장 보여주기")
                .setMessage("지금 있는 곳에서 더 가까운 정류장(왕십리역 / 한양여대 정문)의 셔틀 도착 시간을 홈 화면에 먼저 보여 드릴게요.\n\n"
                        + "위치는 홈 화면을 열 때만 잠깐 확인하고, 저장하거나 다른 곳에 보내지 않아요.")
                .setPositiveButton("허용하기", (d, w) -> locationPermission.launch(new String[]{
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION}))
                .setNegativeButton("나중에", null)
                .show();
    }

    private void locateNearestStop() {
        long now = System.currentTimeMillis();
        if (locating || now - lastLocateAt < LOCATE_INTERVAL_MS) return;
        locating = true;
        lastLocateAt = now;
        NearestStop.locate(this, schoolIsNearest -> {
            locating = false;
            if (isFinishing() || isDestroyed()) return;
            if (schoolIsNearest == null) return; // 위치를 못 잡으면 지금 보여주는 정류장 그대로
            mainIsSchool = schoolIsNearest;
            mainByLocation = true;
            render();
        });
    }

    // ───────────────────────── 운행 공지 ─────────────────────────

    private void renderNotices() {
        noticeList.removeAllViews();
        List<Notice> showing = new ArrayList<>();
        for (Notice n : notices) if (n.isShowingNow()) showing.add(n);

        if (showing.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("지금 등록된 운행 공지가 없어요");
            empty.setTextSize(13);
            empty.setTextColor(ContextCompat.getColor(this, R.color.home_muted));
            empty.setPadding(0, dp(6), 0, dp(2));
            noticeList.addView(empty);
            return;
        }
        for (int i = 0; i < Math.min(2, showing.size()); i++) {
            noticeList.addView(noticeRow(showing.get(i)));
        }
    }

    private View noticeRow(Notice n) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(7), 0, dp(7));
        row.setOnClickListener(v -> showNoticeDetail(n));

        // 24시간 안에 올라온 공지는 "N" 표시
        boolean isNew = System.currentTimeMillis() - n.createdAt.getTime() < 24L * 60 * 60 * 1000;
        TextView badge = new TextView(this);
        badge.setText("N");
        badge.setTextSize(10);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setTextColor(Color.WHITE);
        badge.setGravity(Gravity.CENTER);
        badge.setBackgroundResource(R.drawable.bg_home_new_badge);
        badge.setVisibility(isNew ? View.VISIBLE : View.INVISIBLE);
        row.addView(badge, new LinearLayout.LayoutParams(dp(18), dp(18)));

        TextView date = new TextView(this);
        date.setText(new SimpleDateFormat("MM.dd(E)", Locale.KOREAN).format(n.createdAt));
        date.setTextSize(13);
        date.setTextColor(ContextCompat.getColor(this, R.color.home_muted));
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dateLp.setMarginStart(dp(8));
        row.addView(date, dateLp);

        TextView title = new TextView(this);
        title.setText("[" + n.type + "] " + n.title);
        title.setTextSize(13);
        title.setTextColor(ContextCompat.getColor(this, R.color.home_title));
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(dp(12));
        row.addView(title, tp);
        return row;
    }

    private void showNoticeDetail(Notice n) {
        String message = (n.body.isEmpty() ? "" : n.body + "\n\n")
                + "게시 " + Session.dateTime(n.createdAt) + "\n"
                + "표시 종료 " + Session.dateTime(n.endAt);
        new AlertDialog.Builder(this)
                .setTitle("[" + n.type + "] " + n.title)
                .setMessage(message)
                .setPositiveButton("확인", null)
                .show();
    }

    /** 더보기: 최근 공지 최대 20건 (지난 공지 포함) */
    private void showAllNotices() {
        if (notices.isEmpty()) {
            Toast.makeText(this, "아직 올라온 공지가 없어요", Toast.LENGTH_SHORT).show();
            return;
        }
        List<Notice> recent = notices.subList(0, Math.min(20, notices.size()));
        String[] items = new String[recent.size()];
        for (int i = 0; i < recent.size(); i++) {
            Notice n = recent.get(i);
            items[i] = new SimpleDateFormat("MM.dd", Locale.KOREAN).format(n.createdAt)
                    + "  [" + n.type + "] " + n.title + (n.isShowingNow() ? "" : "  (종료)");
        }
        new AlertDialog.Builder(this)
                .setTitle("운행 공지")
                .setItems(items, (d, which) -> showNoticeDetail(recent.get(which)))
                .setNegativeButton("닫기", null)
                .show();
    }

    // ───────────────────────── 날씨 효과 ─────────────────────────

    /** 메인 카드: 날씨 효과가 둥근 모서리 밖으로 나가지 않게 자르기 */
    private void setupWeatherCard() {
        View card = findViewById(R.id.homeMainCard);
        float radius = dp(24);
        card.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        card.setClipToOutline(true);
    }

    /**
     * 지금 날씨 / 계절에 맞는 효과 고르기
     *  - 눈이 오면 눈, 비가 오면 비 (날씨가 우선)
     *  - 눈·비가 아니고 가을(9~11월)이면 낙엽
     *  - 그 밖에는 효과 없음
     */
    private void refreshWeatherEffect() {
        WeatherRepository.load(sky -> {
            if (isFinishing()) return;
            WeatherEffectView.Effect effect;
            if (sky == WeatherRepository.Sky.SNOW) {
                effect = WeatherEffectView.Effect.SNOW;
            } else if (sky == WeatherRepository.Sky.RAIN) {
                effect = WeatherEffectView.Effect.RAIN;
            } else {
                int month = Calendar.getInstance().get(Calendar.MONTH) + 1;
                effect = month >= 9 && month <= 11 ? WeatherEffectView.Effect.LEAVES : WeatherEffectView.Effect.NONE;
            }
            weatherEffect.setEffect(effect);
        });
    }

    // ───────────────────────── 배너 ─────────────────────────

    private void setupBanner() {
        List<HomeBanners.Banner> banners = HomeBanners.BANNERS;
        View container = findViewById(R.id.homeBanner);
        if (banners.isEmpty()) {
            container.setVisibility(View.GONE);
            return;
        }
        // 둥근 모서리로 이미지 자르기
        float radius = dp(20);
        container.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        container.setClipToOutline(true);
        container.setOnClickListener(v -> openBannerLink(banners.get(bannerIndex)));

        // 아래 점 (2장 이상일 때만)
        bannerDots.removeAllViews();
        if (banners.size() > 1) {
            for (int i = 0; i < banners.size(); i++) {
                View dot = new View(this);
                dot.setBackgroundResource(R.drawable.bg_home_banner_dot);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(6), dp(6));
                lp.setMarginStart(dp(3));
                lp.setMarginEnd(dp(3));
                bannerDots.addView(dot, lp);
            }
        }
        showBanner(0, false);
    }

    private void showBanner(int index, boolean animate) {
        bannerIndex = index;
        HomeBanners.Banner b = HomeBanners.BANNERS.get(index);
        Runnable apply = () -> {
            if (b.imageRes != 0) {
                bannerImage.setImageResource(b.imageRes);
                bannerText.setVisibility(View.GONE);
                bannerEmblem.setVisibility(View.GONE);
            } else {
                bannerImage.setImageDrawable(null);
                bannerTitle.setText(b.title);
                bannerSub.setText(b.subtitle);
                bannerText.setVisibility(View.VISIBLE);
                bannerEmblem.setVisibility(View.VISIBLE);
            }
            bannerImage.setContentDescription(b.title);
            for (int i = 0; i < bannerDots.getChildCount(); i++) {
                bannerDots.getChildAt(i).setAlpha(i == index ? 1f : 0.3f);
            }
        };
        View container = findViewById(R.id.homeBanner);
        if (!animate) {
            apply.run();
            return;
        }
        container.animate().alpha(0f).setDuration(180).withEndAction(() -> {
            apply.run();
            container.animate().alpha(1f).setDuration(220).start();
        }).start();
    }

    private void openBannerLink(HomeBanners.Banner b) {
        if (b.link == null || b.link.isEmpty()) return;
        if (HomeBanners.LINK_TIMETABLE.equals(b.link)) {
            openTimetable();
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(b.link)));
        } catch (Exception e) {
            Toast.makeText(this, "링크를 열 수 없어요", Toast.LENGTH_SHORT).show();
        }
    }

    // ───────────────────────── 하단바 ─────────────────────────

    private void setupBottomNav() {
        View navShuttleBus = findViewById(R.id.navShuttleBus);
        View navCommunity = findViewById(R.id.navCommunity);
        View navHome = findViewById(R.id.navHome);
        View navLostItem = findViewById(R.id.navLostItem);
        View navMyPage = findViewById(R.id.navMyPage);

        // 셔틀버스 탭: 지도 화면 (마지막으로 고른 정류장 탭, 뒤로가기 시 이 홈 화면으로 돌아옴)
        if (navShuttleBus != null) navShuttleBus.setOnClickListener(v -> NavRouter.goShuttle(this));
        if (navCommunity != null) navCommunity.setOnClickListener(v -> NavRouter.goTab(this, CommunityHomeActivity.class));
        // 홈 탭: 이미 홈 화면이므로 이동 없음
        if (navHome != null) navHome.setOnClickListener(v -> { /* 현재 화면 */ });
        if (navLostItem != null) navLostItem.setOnClickListener(v -> NavRouter.goTab(this, LostItemListActivity.class));
        if (navMyPage != null) navMyPage.setOnClickListener(v -> NavRouter.goTab(this, MyPageActivity.class));

        highlightHomeTab();
    }

    /** 홈 탭만 강조(남보라 아이콘·글자 + 회색 원 배경), 나머지는 회색 */
    private void highlightHomeTab() {
        int activeColor = ContextCompat.getColor(this, R.color.navy_header);
        int inactiveColor = ContextCompat.getColor(this, R.color.nav_inactive);

        int[] iconIds = {R.id.ivNavShuttleBus, R.id.ivNavCommunity, R.id.ivNavHome, R.id.ivNavLostItem, R.id.ivNavMyPage};
        for (int id : iconIds) {
            ImageView icon = findViewById(id);
            if (icon == null) continue;
            boolean active = id == R.id.ivNavHome;
            icon.setColorFilter(active ? activeColor : inactiveColor);
            icon.setBackgroundResource(active ? R.drawable.bg_nav_selected : 0);
        }
        // 아이콘 아래 글자도 같은 색으로 (홈만 진하게)
        int[] labelIds = {R.id.tvNavShuttleBus, R.id.tvNavCommunity, R.id.tvNavHome, R.id.tvNavLostItem, R.id.tvNavMyPage};
        for (int id : labelIds) {
            TextView label = findViewById(id);
            if (label == null) continue;
            boolean active = id == R.id.tvNavHome;
            label.setTextColor(active ? activeColor : inactiveColor);
            label.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // ───────────────────────── 생명주기 ─────────────────────────

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(ticker);
        handler.post(ticker); // 즉시 한 번 그리고 30초마다 시계/운행 상태/도착 시간 갱신
        handler.removeCallbacks(bannerTicker);
        handler.postDelayed(bannerTicker, BANNER_MS);
        refreshWeatherEffect(); // 30분 안에 받아 온 날씨는 다시 묻지 않음
        checkLocationAndLocate(); // 가까운 정류장 (2분 안에 확인했으면 다시 안 함)
        weatherEffect.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(bannerTicker);
        weatherEffect.stop(); // 화면이 안 보일 때는 애니메이션 멈춤
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ScheduleRepository.removeListener(scheduleListener);
        NoticeRepository.removeListener(noticeListener);
        handler.removeCallbacksAndMessages(null);
        for (int i = 0; i < refs.size(); i++) {
            refs.get(i).removeEventListener(listeners.get(i));
        }
        refs.clear();
        listeners.clear();
        for (BusControl c : controls) c.stop();
        controls.clear();
    }
}
