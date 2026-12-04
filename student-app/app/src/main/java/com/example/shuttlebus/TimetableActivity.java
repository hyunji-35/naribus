package com.example.shuttlebus;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.shuttlebus.data.ScheduleConfig;
import com.example.shuttlebus.data.ScheduleRepository;
import com.example.shuttlebus.lostitem.LostItemListActivity;
import com.example.shuttlebus.mypage.MyPageActivity;

import java.util.Calendar;
import java.util.List;

/**
 * ▶ 셔틀버스 시간표 화면.
 *   (변경) 관리자 모드의 "시간표 · 운휴일 관리" 데이터(config/schedule)로 그린다.
 *   - 운행 기간 / 운행 시간 / 토요일 운행 여부 / 오늘 운휴일 안내
 *   - 노선별 학교 출발 시각 (다음 출발 시각은 보라색으로 강조)
 *   - 원본 시간표 이미지는 버튼을 누르면 펼쳐진다
 */
public class TimetableActivity extends PhoneSizedActivity {

    private static final int CHIPS_PER_ROW = 5;

    private TextView tvInfo;
    private LinearLayout sections;
    private final ScheduleRepository.Listener scheduleListener = this::render;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_timetable);

        findViewById(R.id.btnTimetableBack).setOnClickListener(v -> finish());

        tvInfo = findViewById(R.id.tvTimetableInfo);
        sections = findViewById(R.id.timetableSections);

        // 원본 이미지 펼치기 / 접기
        View image = findViewById(R.id.ivTimetable);
        TextView btnImage = findViewById(R.id.btnShowTimetableImage);
        btnImage.setOnClickListener(v -> {
            boolean show = image.getVisibility() != View.VISIBLE;
            image.setVisibility(show ? View.VISIBLE : View.GONE);
            btnImage.setText(show ? "원본 시간표 이미지 접기" : "원본 시간표 이미지 보기");
        });

        ScheduleRepository.start();
        ScheduleRepository.addListener(scheduleListener);

        // 하단바
        View navShuttle = findViewById(R.id.navShuttleBus);
        View navCommunity = findViewById(R.id.navCommunity);
        View navLost = findViewById(R.id.navLostItem);

        if (navShuttle != null) navShuttle.setOnClickListener(v -> finish());
        if (navCommunity != null) navCommunity.setOnClickListener(v ->
                NavRouter.goTab(this, CommunityHomeActivity.class));
        if (navLost != null) navLost.setOnClickListener(v ->
                NavRouter.goTab(this, LostItemListActivity.class));

        // 홈 탭: 방면별 도착 정보 미리보기 화면으로 이동
        View navHome = findViewById(R.id.navHome);
        if (navHome != null) navHome.setOnClickListener(v -> NavRouter.goHome(this));

        // 마이페이지 탭
        View navMyPage = findViewById(R.id.navMyPage);
        if (navMyPage != null) navMyPage.setOnClickListener(v ->
                NavRouter.goTab(this, MyPageActivity.class));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ScheduleRepository.removeListener(scheduleListener);
    }

    private void render(ScheduleConfig c) {
        Calendar now = Calendar.getInstance();

        // 1) 운행 정보 안내
        StringBuilder info = new StringBuilder();
        info.append("운행 기간 ").append(pretty(c.semesterStart)).append(" ~ ").append(pretty(c.semesterEnd)).append('\n');
        info.append("평일 ").append(c.weekdayStart).append(" ~ ").append(c.weekdayEnd)
                .append(c.saturdayService ? " · 토요일 운행" : " · 토요일 운행 안 함");
        if (c.isHoliday(now)) info.append("\n오늘은 운휴일이라 셔틀이 운행하지 않아요");
        tvInfo.setText(info.toString());

        // 2) 노선별 출발 시각
        sections.removeAllViews();
        boolean today = c.isServiceDay(now);
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        addSection("왕십리역 경유 · 학교 출발", null, c.wangsimniTimes, today, nowMin);
        addSection("한양대역 · 마장역 경유 · 학교 출발", c.hanyangNote, c.hanyangTimes, today, nowMin);
    }

    private void addSection(String title, String note, List<String> times, boolean today, int nowMin) {
        TextView tvTitle = text(title, 16, R.color.home_title, true);
        tvTitle.setPadding(0, dp(24), 0, 0);
        sections.addView(tvTitle);
        if (note != null && !note.isEmpty()) {
            TextView tvNote = text(note, 12, R.color.home_muted, false);
            tvNote.setPadding(0, dp(2), 0, 0);
            sections.addView(tvNote);
        }
        if (times.isEmpty()) {
            TextView empty = text("등록된 시간이 없어요", 13, R.color.home_muted, false);
            empty.setPadding(0, dp(8), 0, 0);
            sections.addView(empty);
            return;
        }

        // 오늘 운행하는 날이면, 지금 이후 첫 출발 시각을 강조
        int nextIndex = -1;
        if (today) {
            for (int i = 0; i < times.size(); i++) {
                if (ScheduleConfig.toMinutes(times.get(i), -1) >= nowMin) {
                    nextIndex = i;
                    break;
                }
            }
        }

        LinearLayout row = null;
        for (int i = 0; i < times.size(); i++) {
            if (i % CHIPS_PER_ROW == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rp.topMargin = dp(8);
                sections.addView(row, rp);
            }
            boolean next = i == nextIndex;
            TextView chip = text(times.get(i), 14, next ? R.color.white : R.color.home_title, next);
            chip.setGravity(Gravity.CENTER);
            chip.setBackgroundResource(next ? R.drawable.bg_time_chip_next : R.drawable.bg_time_chip);
            chip.setPadding(0, dp(9), 0, dp(9));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            cp.setMarginEnd(i % CHIPS_PER_ROW == CHIPS_PER_ROW - 1 ? 0 : dp(6));
            row.addView(chip, cp);
        }
        // 마지막 줄 빈칸 채우기 (칸 너비를 맞추기 위해)
        int remain = times.size() % CHIPS_PER_ROW;
        if (remain != 0 && row != null) {
            for (int i = remain; i < CHIPS_PER_ROW; i++) {
                View spacer = new View(this);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 1f);
                sp.setMarginEnd(i == CHIPS_PER_ROW - 1 ? 0 : dp(6));
                row.addView(spacer, sp);
            }
        }
    }

    private TextView text(String value, int sp, int colorRes, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextSize(sp);
        tv.setTextColor(ContextCompat.getColor(this, colorRes));
        if (bold) tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    /** "2026-09-01" → "2026.09.01" */
    private static String pretty(String ymd) {
        return ymd == null || ymd.isEmpty() ? "-" : ymd.replace('-', '.');
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
