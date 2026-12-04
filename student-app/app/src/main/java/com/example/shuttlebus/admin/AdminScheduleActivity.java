package com.example.shuttlebus.admin;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import com.example.shuttlebus.R;
import com.example.shuttlebus.data.AdminLog;
import com.example.shuttlebus.data.ScheduleConfig;
import com.example.shuttlebus.data.Session;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.firestore.SetOptions;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ▶ 관리자 모드 > 시간표 · 운휴일 관리 (Firestore config/schedule).
 *   운행 기간 / 운행 시간 / 토요일 운행 / 학교→왕십리역 소요시간 / 운휴일 / 노선별 학교 출발 시각
 *   저장하면 학생 앱의 홈("운행 중/운행 종료"), 시간표 화면, 지도 도착 시간 계산에 바로 반영된다.
 */
public class AdminScheduleActivity extends AdminBaseActivity {

    private static final Pattern TIME = Pattern.compile("(\\d{1,2})\\s*:\\s*(\\d{2})");

    private TextView tvSemesterStart, tvSemesterEnd, tvWeekdayStart, tvWeekdayEnd;
    private SwitchCompat swSaturday;
    private EditText etTravel, etWangsimni, etHanyang, etHanyangNote;
    private LinearLayout holidayList;
    private MaterialButton btnSave;

    private ScheduleConfig config = new ScheduleConfig();
    private final List<String> holidays = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_schedule);
        setupTopBar("시간표 · 운휴일 관리");

        tvSemesterStart = findViewById(R.id.adminSemesterStart);
        tvSemesterEnd = findViewById(R.id.adminSemesterEnd);
        tvWeekdayStart = findViewById(R.id.adminWeekdayStart);
        tvWeekdayEnd = findViewById(R.id.adminWeekdayEnd);
        swSaturday = findViewById(R.id.adminSaturday);
        etTravel = findViewById(R.id.adminTravelMin);
        etWangsimni = findViewById(R.id.adminWangsimniTimes);
        etHanyang = findViewById(R.id.adminHanyangTimes);
        etHanyangNote = findViewById(R.id.adminHanyangNote);
        holidayList = findViewById(R.id.adminHolidayList);
        btnSave = findViewById(R.id.adminSaveSchedule);

        tvSemesterStart.setOnClickListener(v -> pickDate(tvSemesterStart));
        tvSemesterEnd.setOnClickListener(v -> pickDate(tvSemesterEnd));
        tvWeekdayStart.setOnClickListener(v -> pickTime(tvWeekdayStart));
        tvWeekdayEnd.setOnClickListener(v -> pickTime(tvWeekdayEnd));
        findViewById(R.id.adminAddHoliday).setOnClickListener(v -> addHoliday());
        btnSave.setOnClickListener(v -> save());

        btnSave.setEnabled(false);
        btnSave.setText("불러오는 중…");
        Session.db().collection("config").document("schedule").get()
                .addOnSuccessListener(doc -> fill(ScheduleConfig.from(doc)))
                .addOnFailureListener(e -> fill(new ScheduleConfig()));
    }

    private void fill(ScheduleConfig c) {
        config = c;
        tvSemesterStart.setText(c.semesterStart);
        tvSemesterEnd.setText(c.semesterEnd);
        tvWeekdayStart.setText(c.weekdayStart);
        tvWeekdayEnd.setText(c.weekdayEnd);
        swSaturday.setChecked(c.saturdayService);
        etTravel.setText(String.valueOf(c.schoolToStationMin));
        etWangsimni.setText(TextUtils.join(", ", c.wangsimniTimes));
        etHanyang.setText(TextUtils.join(", ", c.hanyangTimes));
        etHanyangNote.setText(c.hanyangNote);
        holidays.clear();
        holidays.addAll(c.holidays);
        renderHolidays();
        btnSave.setEnabled(true);
        btnSave.setText("저장하기");
    }

    // ───────────────────────── 운휴일 ─────────────────────────

    private void renderHolidays() {
        Collections.sort(holidays);
        holidayList.removeAllViews();
        if (holidays.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("등록된 운휴일이 없어요");
            empty.setTextColor(ContextCompat.getColor(this, R.color.home_muted));
            empty.setTextSize(13);
            holidayList.addView(empty);
            return;
        }
        for (String day : new ArrayList<>(holidays)) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.bg_admin_field);
            row.setPadding(dp(14), 0, dp(6), 0);

            TextView tv = new TextView(this);
            tv.setText(day.replace('-', '.') + " (" + weekday(day) + ")");
            tv.setTextColor(ContextCompat.getColor(this, R.color.home_title));
            tv.setTextSize(14);
            row.addView(tv, new LinearLayout.LayoutParams(0, dp(44), 1f));
            tv.setGravity(Gravity.CENTER_VERTICAL);

            TextView remove = new TextView(this);
            remove.setText("삭제");
            remove.setTextColor(0xFFA32D2D);
            remove.setTextSize(13);
            remove.setPadding(dp(10), dp(10), dp(10), dp(10));
            remove.setOnClickListener(v -> {
                holidays.remove(day);
                renderHolidays();
            });
            row.addView(remove);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(6);
            holidayList.addView(row, lp);
        }
    }

    private void addHoliday() {
        Calendar c = Calendar.getInstance();
        new DatePickerDialog(this, (dp, y, m, d) -> {
            String day = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d);
            if (!holidays.contains(day)) holidays.add(day);
            renderHolidays();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private static String weekday(String ymd) {
        try {
            String[] p = ymd.split("-");
            Calendar c = Calendar.getInstance();
            c.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
            return new String[]{"일", "월", "화", "수", "목", "금", "토"}[c.get(Calendar.DAY_OF_WEEK) - 1];
        } catch (Exception e) {
            return "";
        }
    }

    // ───────────────────────── 날짜 / 시각 고르기 ─────────────────────────

    private void pickDate(TextView target) {
        Calendar c = Calendar.getInstance();
        try {
            String[] p = target.getText().toString().split("-");
            c.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
        } catch (Exception ignored) {
        }
        new DatePickerDialog(this, (dp, y, m, d) ->
                target.setText(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)),
                c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void pickTime(TextView target) {
        int minutes = ScheduleConfig.toMinutes(target.getText().toString(), 8 * 60);
        new TimePickerDialog(this, (tp, h, m) ->
                target.setText(String.format(Locale.US, "%02d:%02d", h, m)),
                minutes / 60, minutes % 60, true).show();
    }

    // ───────────────────────── 저장 ─────────────────────────

    /** "8:00, 08:10\n8:20" → ["08:00", "08:10", "08:20"] (중복 제거 + 정렬). 형식이 틀린 칸이 있으면 null */
    private static List<String> parseTimes(String raw) {
        List<String> out = new ArrayList<>();
        String[] parts = raw.split("[,\\n\\s]+");
        for (String part : parts) {
            if (part.trim().isEmpty()) continue;
            Matcher m = TIME.matcher(part.trim());
            if (!m.matches()) return null;
            int h = Integer.parseInt(m.group(1));
            int min = Integer.parseInt(m.group(2));
            if (h > 23 || min > 59) return null;
            String t = String.format(Locale.US, "%02d:%02d", h, min);
            if (!out.contains(t)) out.add(t);
        }
        Collections.sort(out);
        return out;
    }

    private void save() {
        String start = tvSemesterStart.getText().toString();
        String end = tvSemesterEnd.getText().toString();
        if (start.compareTo(end) > 0) {
            toast("운행 기간의 시작이 끝보다 늦어요");
            return;
        }
        if (ScheduleConfig.toMinutes(tvWeekdayStart.getText().toString(), 0)
                >= ScheduleConfig.toMinutes(tvWeekdayEnd.getText().toString(), 0)) {
            toast("첫차 시각이 막차 시각보다 늦어요");
            return;
        }
        int travel;
        try {
            travel = Integer.parseInt(etTravel.getText().toString().trim());
        } catch (NumberFormatException e) {
            travel = 0;
        }
        if (travel < 1 || travel > 60) {
            etTravel.setError("1 ~ 60분 사이로 입력해 주세요");
            return;
        }
        List<String> wangsimni = parseTimes(etWangsimni.getText().toString());
        if (wangsimni == null) {
            etWangsimni.setError("시각 형식을 확인해 주세요 (예: 08:00, 08:10)");
            return;
        }
        List<String> hanyang = parseTimes(etHanyang.getText().toString());
        if (hanyang == null) {
            etHanyang.setError("시각 형식을 확인해 주세요 (예: 08:00, 08:05)");
            return;
        }

        config.semesterStart = start;
        config.semesterEnd = end;
        config.weekdayStart = tvWeekdayStart.getText().toString();
        config.weekdayEnd = tvWeekdayEnd.getText().toString();
        config.saturdayService = swSaturday.isChecked();
        config.schoolToStationMin = travel;
        config.holidays = new ArrayList<>(holidays);
        config.wangsimniTimes = wangsimni;
        config.hanyangTimes = hanyang;
        config.hanyangNote = etHanyangNote.getText().toString().trim();

        btnSave.setEnabled(false);
        Session.db().collection("config").document("schedule").set(config.toMap(), SetOptions.merge())
                .addOnSuccessListener(x -> {
                    AdminLog.write("시간표 · 운휴일 수정", start + " ~ " + end + ", 운휴일 " + holidays.size() + "일");
                    toast("저장했어요. 학생 앱에 바로 반영돼요");
                    finish();
                })
                .addOnFailureListener(e -> {
                    btnSave.setEnabled(true);
                    toast("저장하지 못했어요");
                });
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
