package com.example.shuttlebus.admin;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.example.shuttlebus.R;
import com.example.shuttlebus.data.Notice;
import com.example.shuttlebus.data.NoticeRepository;
import com.example.shuttlebus.data.Session;
import com.example.shuttlebus.lostitem.LostItem;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.List;

/**
 * ▶ 관리자 모드 첫 화면.
 *   - 운행 공지 관리 (지금 보이는 공지 개수 표시)
 *   - 처리 대기: 신고 처리 대기 수 / 보관 중 분실물 수 (실시간)
 *   - 메뉴: 시간표·운휴일 / 커뮤니티 / 분실물 / 사용자·관리자 / 이용 통계 / 관리 기록
 */
public class AdminHomeActivity extends AdminBaseActivity {

    private TextView tvReportCount, tvLostCount, tvNoticeSummary;
    private ListenerRegistration reportsReg, lostReg;
    private final NoticeRepository.Listener noticeListener = this::showNoticeSummary;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_home);

        findViewById(R.id.adminBack).setOnClickListener(v -> finish());
        ((TextView) findViewById(R.id.adminHello)).setText(Session.displayName() + " 님, 오늘도 셔틀 관리 고마워요");

        tvReportCount = findViewById(R.id.adminReportCount);
        tvLostCount = findViewById(R.id.adminLostCount);
        tvNoticeSummary = findViewById(R.id.adminNoticeSummary);

        findViewById(R.id.adminNoticeCard).setOnClickListener(v -> open(AdminNoticesActivity.class));
        findViewById(R.id.adminReportBox).setOnClickListener(v -> open(AdminCommunityActivity.class));
        findViewById(R.id.adminLostBox).setOnClickListener(v -> open(AdminLostItemsActivity.class));

        buildMenu();

        // 처리 대기 숫자 (실시간)
        reportsReg = Session.db().collection("reports").whereEqualTo("status", "open")
                .addSnapshotListener((snap, e) -> tvReportCount.setText(snap != null ? String.valueOf(snap.size()) : "-"));
        lostReg = Session.db().collection("lostItems").whereEqualTo("status", LostItem.STATUS_KEEPING)
                .addSnapshotListener((snap, e) -> {
                    if (snap == null) {
                        tvLostCount.setText("-");
                        return;
                    }
                    int count = 0;
                    for (DocumentSnapshot doc : snap.getDocuments()) if (!Session.bool(doc, "hidden")) count++;
                    tvLostCount.setText(String.valueOf(count));
                });

        NoticeRepository.start();
        NoticeRepository.addListener(noticeListener);
    }

    private void showNoticeSummary(List<Notice> all) {
        int showing = 0;
        for (Notice n : all) if (n.isShowingNow()) showing++;
        tvNoticeSummary.setText(showing > 0
                ? "지금 학생 화면에 공지 " + showing + "건이 보이는 중"
                : "운행 중단 · 지연 · 시간 변경 알리기");
    }

    private void buildMenu() {
        LinearLayout menu = findViewById(R.id.adminMenu);
        addMenuRow(menu, R.drawable.ic_clock, "시간표 · 운휴일 관리", AdminScheduleActivity.class, false);
        addMenuRow(menu, R.drawable.ic_nav_community, "커뮤니티 관리", AdminCommunityActivity.class, true);
        addMenuRow(menu, R.drawable.ic_nav_lost, "분실물 관리", AdminLostItemsActivity.class, true);
        addMenuRow(menu, R.drawable.ic_nav_mypage, "사용자 · 관리자 관리", AdminUsersActivity.class, true);
        addMenuRow(menu, R.drawable.ic_admin_chart, "이용 통계", AdminStatsActivity.class, true);
        addMenuRow(menu, R.drawable.ic_admin_history, "관리 기록", AdminLogsActivity.class, true);
    }

    private void addMenuRow(LinearLayout menu, int iconRes, String label, Class<?> target, boolean divider) {
        if (divider) {
            View line = new View(this);
            line.setBackgroundColor(ContextCompat.getColor(this, R.color.divider));
            menu.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackgroundResource(android.R.color.transparent);
        row.setOnClickListener(v -> open(target));

        int purple = ContextCompat.getColor(this, R.color.dir_wangsimni);
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(purple));
        row.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(15);
        tv.setTextColor(ContextCompat.getColor(this, R.color.home_title));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(dp(12));
        row.addView(tv, lp);

        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.ic_back);
        chevron.setRotation(180);
        ImageViewCompat.setImageTintList(chevron, ColorStateList.valueOf(ContextCompat.getColor(this, R.color.home_chevron)));
        row.addView(chevron, new LinearLayout.LayoutParams(dp(14), dp(14)));

        menu.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private void open(Class<?> target) {
        startActivity(new Intent(this, target));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (reportsReg != null) reportsReg.remove();
        if (lostReg != null) lostReg.remove();
        NoticeRepository.removeListener(noticeListener);
    }
}
