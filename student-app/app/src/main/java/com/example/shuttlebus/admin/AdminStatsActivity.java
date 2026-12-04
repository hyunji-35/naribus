package com.example.shuttlebus.admin;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.shuttlebus.R;
import com.example.shuttlebus.data.Session;
import com.example.shuttlebus.data.StatsRecorder;
import com.example.shuttlebus.lostitem.LostItem;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * ▶ 관리자 모드 > 이용 통계.
 *   - 요약: 전체 사용자 / 오늘 접속 / 커뮤니티 글 / 보관 중 분실물
 *   - 최근 7일 접속 수 막대그래프
 *   - 오늘 시간대별(07~23시) 접속 수 막대그래프
 *   접속 수는 StatsRecorder 가 학생이 앱을 켤 때마다 stats/{날짜} 에 기록한다.
 */
public class AdminStatsActivity extends AdminBaseActivity {

    private static final String[] WEEKDAYS = {"일", "월", "화", "수", "목", "금", "토"};

    private TextView tvUsers, tvToday, tvPosts, tvLost;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_stats);
        setupTopBar("이용 통계");

        LinearLayout row1 = findViewById(R.id.statSummaryRow1);
        LinearLayout row2 = findViewById(R.id.statSummaryRow2);
        tvUsers = addMetric(row1, "전체 사용자", true);
        tvToday = addMetric(row1, "오늘 접속", false);
        tvPosts = addMetric(row2, "커뮤니티 글", true);
        tvLost = addMetric(row2, "보관 중 분실물", false);

        loadSummary();
        loadWeek();
    }

    // ───────────────────────── 요약 숫자 ─────────────────────────

    private void loadSummary() {
        Session.db().collection("users").get()
                .addOnSuccessListener(s -> tvUsers.setText(s.size() + "명"));
        Session.db().collection("posts").get()
                .addOnSuccessListener(s -> tvPosts.setText(s.size() + "개"));
        Session.db().collection("lostItems").whereEqualTo("status", LostItem.STATUS_KEEPING).get()
                .addOnSuccessListener(s -> {
                    int count = 0;
                    for (DocumentSnapshot d : s.getDocuments()) if (!Session.bool(d, "hidden")) count++;
                    tvLost.setText(count + "건");
                });
    }

    private TextView addMetric(LinearLayout row, String label, boolean first) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_admin_row);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextSize(12);
        tvLabel.setTextColor(ContextCompat.getColor(this, R.color.home_muted));
        box.addView(tvLabel);

        TextView tvValue = new TextView(this);
        tvValue.setText("-");
        tvValue.setTextSize(22);
        tvValue.setTypeface(null, Typeface.BOLD);
        tvValue.setTextColor(ContextCompat.getColor(this, R.color.home_title));
        box.addView(tvValue);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (first) lp.setMarginEnd(dp(5)); else lp.setMarginStart(dp(5));
        row.addView(box, lp);
        return tvValue;
    }

    // ───────────────────────── 최근 7일 + 오늘 시간대별 ─────────────────────────

    private void loadWeek() {
        List<Calendar> days = new ArrayList<>();
        List<Task<DocumentSnapshot>> tasks = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DAY_OF_YEAR, -i);
            days.add(c);
            tasks.add(Session.db().collection("stats").document(StatsRecorder.dayKey(c.getTime())).get());
        }
        Tasks.whenAllComplete(tasks).addOnCompleteListener(done -> {
            List<String> labels = new ArrayList<>();
            List<Long> values = new ArrayList<>();
            DocumentSnapshot today = null;
            for (int i = 0; i < tasks.size(); i++) {
                Calendar c = days.get(i);
                labels.add((c.get(Calendar.MONTH) + 1) + "/" + c.get(Calendar.DAY_OF_MONTH)
                        + "(" + WEEKDAYS[c.get(Calendar.DAY_OF_WEEK) - 1] + ")");
                Task<DocumentSnapshot> t = tasks.get(i);
                DocumentSnapshot doc = t.isSuccessful() ? t.getResult() : null;
                values.add(doc != null && doc.exists() ? Session.num(doc, "opens") : 0L);
                if (i == tasks.size() - 1) today = doc;
            }
            tvToday.setText(values.get(values.size() - 1) + "회");
            drawBars(findViewById(R.id.statWeekBars), labels, values);

            List<String> hourLabels = new ArrayList<>();
            List<Long> hourValues = new ArrayList<>();
            for (int h = 7; h <= 23; h++) {
                hourLabels.add(h + "시");
                hourValues.add(today != null && today.exists() ? Session.num(today, StatsRecorder.hourKey(h)) : 0L);
            }
            drawBars(findViewById(R.id.statHourBars), hourLabels, hourValues);
        });
    }

    /** 가로 막대그래프: [라벨] ████░░░░ 숫자 */
    private void drawBars(LinearLayout container, List<String> labels, List<Long> values) {
        container.removeAllViews();
        long max = 1;
        for (long v : values) max = Math.max(max, v);
        for (int i = 0; i < labels.size(); i++) {
            long v = values.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            TextView label = new TextView(this);
            label.setText(labels.get(i));
            label.setTextSize(12);
            label.setTextColor(ContextCompat.getColor(this, R.color.home_muted));
            row.addView(label, new LinearLayout.LayoutParams(dp(68), LinearLayout.LayoutParams.WRAP_CONTENT));

            // 막대 영역: 채운 부분(weight = 값) + 빈 부분(weight = 최대값 - 값)
            LinearLayout track = new LinearLayout(this);
            track.setOrientation(LinearLayout.HORIZONTAL);
            View fill = new View(this);
            fill.setBackgroundResource(R.drawable.bg_progress_gradient);
            track.addView(fill, new LinearLayout.LayoutParams(0, dp(10), v));
            View rest = new View(this);
            track.addView(rest, new LinearLayout.LayoutParams(0, dp(10), max - v));
            row.addView(track, new LinearLayout.LayoutParams(0, dp(10), 1f));

            TextView value = new TextView(this);
            value.setText(String.valueOf(v));
            value.setTextSize(12);
            value.setGravity(Gravity.END);
            value.setTextColor(ContextCompat.getColor(this, R.color.home_title));
            row.addView(value, new LinearLayout.LayoutParams(dp(40), LinearLayout.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(26));
            container.addView(row, lp);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
