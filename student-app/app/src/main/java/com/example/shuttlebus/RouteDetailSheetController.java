package com.example.shuttlebus;

import android.content.Intent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

import com.example.shuttlebus.lostitem.LostItemListActivity;
import com.example.shuttlebus.mypage.MyPageActivity;

import java.util.List;

/**
 * ▶ 흰 카드(다음 정류장 + 도착 정보 + 진행률 바)만 담당하는 컨트롤러.
 *   상단바 / 지도(MapView, KakaoMap)는 전혀 건드리지 않는다.
 *
 * ▶ (변경) 1호차/2호차로 나누지 않고, 지도 위 [왕십리역 | 한양여대] 토글로 고른 정류장 기준으로
 *   먼저 도착하는 버스를 "이번 버스", 그 다음 버스를 "다음 버스" 줄에 보여준다.
 *   어떤 버스가 이번/다음인지와 ETA·진행률은 WangsimniActivity 가 계산해서 showArrival()로 넘겨준다.
 *   진행률 바 양끝 라벨은 setStopLabels()로 정류장을 바꿀 때마다 갱신한다.
 *
 * ▶ (변경) 줄마다 고른 정류장 기준 버스 상태를 보여 준다 (BusStatus): 운행종료 / 차고지 /
 *   왕십리역·한양여대 도착 / 왕십리역·한양여대 곧 도착 / N분 후 (주유중은 없앴다).
 *   아래 게이지는 그 버스가 지금 달리는 구간(가는 길 또는 오는 길)의 진행거리만큼 채우고,
 *   채운 색은 하늘색에서 시작해 많이 갈수록 보라색으로 바뀐다.
 */
public class RouteDetailSheetController {

    private AppCompatActivity activity;
    private String startStopName; // 진행률 바 왼쪽 끝 라벨 (예: "한양여대")
    private String midStopName;   // 진행률 바 가운데 라벨 (예: "마장역"). null이면 표시하지 않음
    private String endStopName;   // 진행률 바 오른쪽 끝 라벨 (예: "왕십리역")
    private String finalStopName; // "다음 정류장"에 표시할 최종 목적지 이름

    // 카드 뷰
    private View cardDetailSheet;
    private View peekContent;
    private BottomSheetBehavior<View> sheetBehavior;
    private View btnShowDetail; // 지도 위 [실시간 도착 정보] 버튼 (시트가 숨겨져 있을 때만 보임)
    private TextView tvNextStop, tvEta;
    private TextView tvProgressStart, tvProgressMid, tvProgressEnd;
    private View progressFill;
    private View progressDot;

    // ▼ 2호차 줄 (Figma: 1호차 / 2호차를 한 카드에 같이 표시)
    private TextView tvNextStop2, tvEta2;
    private TextView tvProgressStart2, tvProgressMid2, tvProgressEnd2;
    private View progressFill2;
    private View progressDot2;

    // ▼ 하단 네비게이션 탭
    private View navCommunity, navShuttleBus, navLostItem, navMyPage;
    private ImageView ivNavShuttleBus, ivNavCommunity, ivNavLostItem, ivNavMyPage;
    private TextView tvNavShuttleBus, tvNavCommunity, tvNavLostItem, tvNavMyPage;

    public RouteDetailSheetController(AppCompatActivity activity,
                                      String startStopName,
                                      String endStopName,
                                      List<String> stopNames, int currentStopIndex, String finalStopName) {
        this.activity = activity;
        this.startStopName = startStopName;
        this.endStopName = endStopName;
        this.finalStopName = finalStopName;
    }

    /**
     * WangsimniActivity에서 쓰는 간단한 생성자.
     * (예전에 자동 생성된 빈 생성자 때문에 activity가 null이 되어 앱이 죽었음 → 여기서 제대로 위임)
     */
    public RouteDetailSheetController(AppCompatActivity activity,
                                      String startStopName,
                                      String endStopName,
                                      String finalStopName) {
        this(activity, startStopName, endStopName, null, 0, finalStopName);
    }

    /**
     * 진행률 바 가운데에 경유 정류장(예: 마장역) 라벨을 하나 더 보여주는 생성자.
     * 한양대역행 화면에서 "한양여대 - 마장역 - 한양대역"으로 표시할 때 사용한다.
     */
    public RouteDetailSheetController(AppCompatActivity activity,
                                      String startStopName,
                                      String midStopName,
                                      String endStopName,
                                      String finalStopName) {
        this(activity, startStopName, endStopName, null, 0, finalStopName);
        this.midStopName = midStopName;
    }

    /** Activity의 onCreate에서 setContentView(R.layout.activity_route_detail) 다음에 호출 */
    public void init() {
        bindViews();
        applyStaticTexts();
        setupClickListeners();
        setupBottomSheet();
        // Firebase에서 실제 위치가 오기 전까지 보여줄 초기 상태(진행률 0)
        setProgress(progressFill, progressDot, 0f);
        setProgress(progressFill2, progressDot2, 0f);
    }

    /** Activity의 onDestroy에서 호출 (지금은 정리할 리스너가 없지만 향후 확장 대비로 남겨둠) */
    public void onDestroy() {
        // no-op
    }

    private void bindViews() {
        cardDetailSheet = activity.findViewById(R.id.cardDetailSheet);
        peekContent = activity.findViewById(R.id.peekContent);
        tvNextStop = activity.findViewById(R.id.tvNextStop);
        tvEta = activity.findViewById(R.id.tvEta);
        tvProgressStart = activity.findViewById(R.id.tvProgressStart);
        tvProgressMid = activity.findViewById(R.id.tvProgressMid);
        tvProgressEnd = activity.findViewById(R.id.tvProgressEnd);
        progressFill = activity.findViewById(R.id.progressFill);
        progressDot = activity.findViewById(R.id.progressDot);

        tvNextStop2 = activity.findViewById(R.id.tvNextStop2);
        tvEta2 = activity.findViewById(R.id.tvEta2);
        tvProgressStart2 = activity.findViewById(R.id.tvProgressStart2);
        tvProgressMid2 = activity.findViewById(R.id.tvProgressMid2);
        tvProgressEnd2 = activity.findViewById(R.id.tvProgressEnd2);
        progressFill2 = activity.findViewById(R.id.progressFill2);
        progressDot2 = activity.findViewById(R.id.progressDot2);

        navCommunity = activity.findViewById(R.id.navCommunity);
        navShuttleBus = activity.findViewById(R.id.navShuttleBus);
        navLostItem = activity.findViewById(R.id.navLostItem);
        navMyPage = activity.findViewById(R.id.navMyPage);

        ivNavShuttleBus = activity.findViewById(R.id.ivNavShuttleBus);
        ivNavCommunity = activity.findViewById(R.id.ivNavCommunity);
        ivNavLostItem = activity.findViewById(R.id.ivNavLostItem);
        ivNavMyPage = activity.findViewById(R.id.ivNavMyPage);

        tvNavShuttleBus = activity.findViewById(R.id.tvNavShuttleBus);
        tvNavCommunity = activity.findViewById(R.id.tvNavCommunity);
        tvNavLostItem = activity.findViewById(R.id.tvNavLostItem);
        tvNavMyPage = activity.findViewById(R.id.tvNavMyPage);
    }

    private void applyStaticTexts() {
        tvNextStop.setText("이번 버스");
        tvProgressStart.setText(startStopName);
        tvProgressEnd.setText(endStopName);
        if (tvNextStop2 != null) tvNextStop2.setText("다음 버스");
        if (tvProgressStart2 != null) tvProgressStart2.setText(startStopName);
        if (tvProgressEnd2 != null) tvProgressEnd2.setText(endStopName);

        // ▼ 가운데 경유 정류장 라벨 (midStopName이 있을 때만 보이게)
        if (midStopName != null) {
            if (tvProgressMid != null) {
                tvProgressMid.setText(midStopName);
                tvProgressMid.setVisibility(View.VISIBLE);
            }
            if (tvProgressMid2 != null) {
                tvProgressMid2.setText(midStopName);
                tvProgressMid2.setVisibility(View.VISIBLE);
            }
        }
    }

    /** "이번 버스" ETA 옆 정류장 줄 혼잡도 칩 (summary 가 null 이거나 투표 0명이면 숨김) */
    public void showQueue(com.example.shuttlebus.data.QueueRepository.Summary summary) {
        com.example.shuttlebus.data.QueueRepository.bindChip(activity.findViewById(R.id.tvQueueChip), summary);
    }

    /** 시트 맨 위 "도착 : OO" 문구 바꾸기 (예: "왕십리역", "한양여대 정문 앞") */
    public void setArrivalStop(String stopName) {
        TextView tvArrivalStop = activity.findViewById(R.id.tvArrivalStop);
        if (tvArrivalStop != null) tvArrivalStop.setText("도착 : " + stopName);
    }

    /** 진행률 바 양끝 라벨 바꾸기 (예: 왕십리역 선택 → "한양여대" ~ "왕십리역") */
    public void setStopLabels(String fromStop, String toStop) {
        startStopName = fromStop;
        endStopName = toStop;
        tvProgressStart.setText(fromStop);
        tvProgressEnd.setText(toStop);
        if (tvProgressStart2 != null) tvProgressStart2.setText(fromStop);
        if (tvProgressEnd2 != null) tvProgressEnd2.setText(toStop);
    }

    /**
     * ▶ "이번 버스"(nextRow = false) 또는 "다음 버스"(nextRow = true) 줄을 갱신한다.
     * @param etaMinutes 선택한 정류장까지 남은 분 (null = 위치 정보 없음 → "위치 확인 중")
     * @param progress   선택한 정류장으로 가는 구간의 진행률 0~1
     */
    /** 게이지 색: 보라색 한 가지 (예전: 하늘색 → 보라색 그라데이션) */
    private static final int GAUGE_START = android.graphics.Color.parseColor("#7D4FE3");
    private static final int GAUGE_END = android.graphics.Color.parseColor("#7D4FE3");

    /**
     * ▶ "이번 버스"(nextRow = false) 또는 "다음 버스"(nextRow = true) 줄에 버스 상태를 보여 준다.
     *   글자: BusStatus.text(), 게이지: status.progress (그 버스가 달리는 구간 기준), 양끝 라벨: 그 구간의 정류장.
     */
    public void showStatus(boolean nextRow, BusStatus status) {
        TextView eta = nextRow ? tvEta2 : tvEta;
        if (eta == null) return;
        if (status == null) status = BusStatus.ended();
        eta.setText(status.text());
        int color;
        float size = 20;
        switch (status.kind) {
            case ENDED:
            case GARAGE:
                color = ContextCompat.getColor(activity, R.color.text_gray);
                size = 17;
                break;
            case ARRIVED:
            case SOON:
                color = ContextCompat.getColor(activity, R.color.navy_header);
                break;
            default:
                color = ContextCompat.getColor(activity, R.color.text_primary);
        }
        eta.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, size);
        eta.setTextColor(color);
        eta.setTypeface(null, android.graphics.Typeface.BOLD);

        // 게이지 양끝 라벨: 버스가 달리는 구간. 모르면(운행종료·차고지) 고른 정류장 기준 라벨
        String from = status.fromStop != null ? status.fromStop : startStopName;
        String to = status.toStop != null ? status.toStop : endStopName;
        TextView start = nextRow ? tvProgressStart2 : tvProgressStart;
        TextView end = nextRow ? tvProgressEnd2 : tvProgressEnd;
        if (start != null) start.setText(from);
        if (end != null) end.setText(to);

        View fill = nextRow ? progressFill2 : progressFill;
        paintGauge(fill, status.progress);
        setProgress(fill, nextRow ? progressDot2 : progressDot, status.progress);
    }

    /** 채운 부분을 하늘색 → (진행률만큼 섞은) 보라색 그라데이션으로 칠한다. 많이 갈수록 끝이 보라색에 가까워진다 */
    private void paintGauge(View fill, float progress) {
        if (fill == null) return;
        float p = Math.max(0f, Math.min(1f, progress));
        int endColor = mix(GAUGE_START, GAUGE_END, p);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{GAUGE_START, endColor});
        g.setCornerRadius(dpToPx(4));
        fill.setBackground(g);
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(android.graphics.Color.red(a) + (android.graphics.Color.red(b) - android.graphics.Color.red(a)) * t);
        int gr = Math.round(android.graphics.Color.green(a) + (android.graphics.Color.green(b) - android.graphics.Color.green(a)) * t);
        int bl = Math.round(android.graphics.Color.blue(a) + (android.graphics.Color.blue(b) - android.graphics.Color.blue(a)) * t);
        return android.graphics.Color.rgb(r, gr, bl);
    }

    /** (예전 방식) 분만 받아서 보여 준다. 지금은 showStatus()를 쓴다 */
    public void showArrival(boolean nextRow, Integer etaMinutes, float progress) {
        TextView eta = nextRow ? tvEta2 : tvEta;
        if (eta == null) return;
        if (etaMinutes == null) {
            // 정보 없음: 조금 작은 회색 글씨
            eta.setText("위치 확인 중");
            eta.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
            eta.setTextColor(ContextCompat.getColor(activity, R.color.text_gray));
        } else {
            // 도착 시간: 가장 크게 (곧 도착이면 남보라로 강조)
            boolean arriving = etaMinutes <= 1;
            eta.setText(arriving ? "곧 도착" : etaMinutes + "분");
            eta.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20);
            eta.setTextColor(ContextCompat.getColor(activity, arriving ? R.color.navy_header : R.color.text_primary));
        }
        eta.setTypeface(null, android.graphics.Typeface.BOLD);
        setProgress(nextRow ? progressFill2 : progressFill,
                nextRow ? progressDot2 : progressDot,
                etaMinutes == null ? 0f : progress);
    }

    private void setProgress(View progressFill, View progressDot, float ratio) {
        if (progressFill == null || progressDot == null) return;
        float clamped = Math.max(0f, Math.min(1f, ratio));
        progressFill.post(() -> {
            View track = (View) progressFill.getParent();
            int trackWidth = track.getWidth();
            if (trackWidth <= 0) return;

            FrameLayout.LayoutParams fillParams = (FrameLayout.LayoutParams) progressFill.getLayoutParams();
            fillParams.width = (int) (trackWidth * clamped);
            progressFill.setLayoutParams(fillParams);

            // 진행 위치를 나타내는 점을 fill 끝 지점으로 이동
            int dotWidth = progressDot.getWidth() > 0
                    ? progressDot.getWidth()
                    : dpToPx(14);
            FrameLayout.LayoutParams dotParams = (FrameLayout.LayoutParams) progressDot.getLayoutParams();
            dotParams.leftMargin = Math.max(0, (int) (trackWidth * clamped) - dotWidth / 2);
            progressDot.setLayoutParams(dotParams);
        });
    }

    private int dpToPx(int dp) {
        return (int) (dp * activity.getResources().getDisplayMetrics().density);
    }

    /**
     * ▶ 바텀시트(cardDetailSheet)를 BottomSheetBehavior로 제어한다.
     *   (변경) 지도 화면에 들어가면 시트는 숨겨져 있고(STATE_HIDDEN) 지도가 화면 전체를 채운다.
     *   하단바 위의 [실시간 도착 정보] 버튼을 누르면 시트가 올라오고(STATE_EXPANDED),
     *   아래로 끌거나 맨 위 핸들 줄을 탭하거나 뒤로가기를 누르면 다시 숨겨지면서 버튼이 나타난다.
     */
    private void setupBottomSheet() {
        sheetBehavior = BottomSheetBehavior.from(cardDetailSheet);
        sheetBehavior.setHideable(true);
        sheetBehavior.setSkipCollapsed(true); // 펼침 ↔ 숨김 두 상태만 사용
        sheetBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);

        // 상세 정보 버튼: 누르면 시트 열기
        btnShowDetail = activity.findViewById(R.id.btnShowDetail);
        if (btnShowDetail != null) {
            btnShowDetail.setOnClickListener(v ->
                    sheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED));
        }

        // 시트가 열려 있을 때 뒤로가기 → 화면을 닫지 않고 시트만 숨기기
        final OnBackPressedCallback closeSheetOnBack = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                sheetBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);
            }
        };
        activity.getOnBackPressedDispatcher().addCallback(activity, closeSheetOnBack);

        // 시트 상태에 따라 버튼 보이기/숨기기
        sheetBehavior.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
            @Override
            public void onStateChanged(@NonNull View bottomSheet, int newState) {
                boolean hidden = newState == BottomSheetBehavior.STATE_HIDDEN;
                closeSheetOnBack.setEnabled(!hidden);
                setDetailButtonVisible(hidden);
            }

            @Override
            public void onSlide(@NonNull View bottomSheet, float slideOffset) {
                // no-op
            }
        });

        // 핸들 줄을 탭하면 시트 숨기기 (오른쪽 위 시간표 버튼은 자체 클릭이 우선)
        final View handleRow = activity.findViewById(R.id.sheetHandleRow);
        if (handleRow != null) {
            handleRow.setOnClickListener(v -> sheetBehavior.setState(BottomSheetBehavior.STATE_HIDDEN));
        }
    }

    /** 상세 정보 버튼을 부드럽게 보이기/숨기기 */
    private void setDetailButtonVisible(boolean visible) {
        if (btnShowDetail == null) return;
        btnShowDetail.animate().cancel();
        if (visible) {
            btnShowDetail.setVisibility(View.VISIBLE);
            btnShowDetail.setAlpha(0f);
            btnShowDetail.animate().alpha(1f).setDuration(150).start();
        } else {
            btnShowDetail.setVisibility(View.GONE);
        }
    }

    private void setupClickListeners() {
        // ▼ 시트 오른쪽 위 "시간표" 버튼 → 시간표 화면
        View btnTimetable = activity.findViewById(R.id.btnTimetable);
        if (btnTimetable != null) {
            btnTimetable.setOnClickListener(v ->
                    activity.startActivity(new Intent(activity, TimetableActivity.class)));
        }

        // ▼ 하단바 "커뮤니티" 탭 클릭 시 파란색 강조 + 커뮤니티 화면으로 이동
        if (navCommunity != null) {
            navCommunity.setOnClickListener(v -> {
                setActiveNavItem(ivNavCommunity, tvNavCommunity);
                NavRouter.goTab(activity, CommunityHomeActivity.class);
            });
        }

        // ▼ 하단바 "분실물" 탭 클릭 시 파란색 강조 + 분실물 게시판 화면으로 이동
        if (navLostItem != null) {
            navLostItem.setOnClickListener(v -> {
                setActiveNavItem(ivNavLostItem, tvNavLostItem);
                NavRouter.goTab(activity, LostItemListActivity.class);
            });
        }
        // ▼ 하단바 "마이페이지" 탭 클릭 시 강조 + 마이페이지 화면으로 이동
        if (navMyPage != null) {
            navMyPage.setOnClickListener(v -> {
                setActiveNavItem(ivNavMyPage, tvNavMyPage);
                NavRouter.goTab(activity, MyPageActivity.class);
            });
        }
        // ▼ "홈" 탭: 방면별 도착 정보 미리보기 화면으로 이동
        View navHome = activity.findViewById(R.id.navHome);
        if (navHome != null) {
            navHome.setOnClickListener(v -> NavRouter.goHome(activity));
        }
        // ▼ "셔틀버스"는 이미 이 화면이 셔틀버스 화면이므로 이동 없이 강조만 처리
        if (navShuttleBus != null) {
            navShuttleBus.setOnClickListener(v -> setActiveNavItem(ivNavShuttleBus, tvNavShuttleBus));
        }
    }

    /** ▼ 클릭한 하단 네비 탭만 파란색(navy_header)으로 강조하고 나머지는 회색(text_secondary)으로 되돌린다. */
    private void setActiveNavItem(ImageView activeIcon, TextView activeLabel) {
        int activeColor = ContextCompat.getColor(activity, R.color.navy_header);
        int inactiveColor = ContextCompat.getColor(activity, R.color.nav_inactive);

        ImageView[] icons = {ivNavShuttleBus, ivNavCommunity, ivNavLostItem, ivNavMyPage};
        TextView[] labels = {tvNavShuttleBus, tvNavCommunity, tvNavLostItem, tvNavMyPage};

        for (ImageView icon : icons) {
            if (icon != null) {
                icon.setColorFilter(icon == activeIcon ? activeColor : inactiveColor);
                icon.setBackgroundResource(icon == activeIcon ? R.drawable.bg_nav_selected : 0);
            }
        }
        for (TextView label : labels) {
            if (label != null) {
                label.setTextColor(label == activeLabel ? activeColor : inactiveColor);
                label.setTypeface(null, label == activeLabel ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            }
        }
    }
}