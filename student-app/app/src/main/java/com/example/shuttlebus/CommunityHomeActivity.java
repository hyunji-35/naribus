package com.example.shuttlebus;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentTransaction;

import com.example.shuttlebus.community.CommunityFragment;
import com.example.shuttlebus.lostitem.LostItemListActivity;
import com.example.shuttlebus.mypage.MyPageActivity;

// 커뮤니티 탭 화면: CommunityFragment를 화면에 띄우고 하단 탭 이동을 처리한다.
public class CommunityHomeActivity extends PhoneSizedActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.community_activity_main);

        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        transaction.replace(R.id.fragmentContainer, new CommunityFragment());
        transaction.commit();

        // ▼ 하단 네비게이션 바: 탭마다 올바른 화면으로 이동하도록 수정
        // (전에는 4개 탭이 전부 finish()만 호출해서, "커뮤니티"를 눌러도 그냥 이 화면이 닫히고
        //  이전 화면(셔틀버스)이 나타나는 버그가 있었음)
        View navShuttleBus = findViewById(R.id.navShuttleBus);
        View navCommunity = findViewById(R.id.navCommunity);
        View navLostItem = findViewById(R.id.navLostItem);
        View navMyPage = findViewById(R.id.navMyPage);

        // 셔틀버스 탭: 셔틀버스 홈 화면으로 이동
        if (navShuttleBus != null) navShuttleBus.setOnClickListener(v -> NavRouter.goShuttle(this));
        // 홈 탭: 방면별 도착 정보 미리보기 화면으로 이동
        View navHome = findViewById(R.id.navHome);
        if (navHome != null) navHome.setOnClickListener(v -> NavRouter.goHome(this));
        // 커뮤니티 탭: 이미 커뮤니티 화면이므로 이동 없이 강조만 유지
        if (navCommunity != null) navCommunity.setOnClickListener(v -> { /* 현재 화면 */ });
        // 분실물 탭: 분실물 게시판 화면으로 이동
        if (navLostItem != null) {
            navLostItem.setOnClickListener(v -> {
                NavRouter.goTab(this, LostItemListActivity.class);
            });
        }
        // 마이페이지 탭: 마이페이지 화면으로 이동
        if (navMyPage != null) {
            navMyPage.setOnClickListener(v -> {
                NavRouter.goTab(this, MyPageActivity.class);
            });
        }

        // ▼ 이 화면은 "커뮤니티" 탭이 현재 화면이므로 파란색으로, 나머지는 회색으로 표시
        highlightCommunityTab();
    }

    private void highlightCommunityTab() {
        int activeColor = ContextCompat.getColor(this, R.color.navy_header);
        int inactiveColor = ContextCompat.getColor(this, R.color.nav_inactive);

        ImageView ivShuttleBus = findViewById(R.id.ivNavShuttleBus);
        ImageView ivCommunity = findViewById(R.id.ivNavCommunity);
        ImageView ivLostItem = findViewById(R.id.ivNavLostItem);
        ImageView ivMyPage = findViewById(R.id.ivNavMyPage);

        TextView tvShuttleBus = findViewById(R.id.tvNavShuttleBus);
        TextView tvCommunity = findViewById(R.id.tvNavCommunity);
        TextView tvLostItem = findViewById(R.id.tvNavLostItem);
        TextView tvMyPage = findViewById(R.id.tvNavMyPage);

        if (ivShuttleBus != null) ivShuttleBus.setColorFilter(inactiveColor);
        if (ivShuttleBus != null) ivShuttleBus.setBackgroundResource(0);
        if (ivLostItem != null) ivLostItem.setColorFilter(inactiveColor);
        if (ivLostItem != null) ivLostItem.setBackgroundResource(0);
        if (ivMyPage != null) ivMyPage.setColorFilter(inactiveColor);
        if (ivMyPage != null) ivMyPage.setBackgroundResource(0);
        if (ivCommunity != null) ivCommunity.setColorFilter(activeColor);
        if (ivCommunity != null) ivCommunity.setBackgroundResource(R.drawable.bg_nav_selected);

        if (tvShuttleBus != null) {
            tvShuttleBus.setTextColor(inactiveColor);
            tvShuttleBus.setTypeface(null, android.graphics.Typeface.NORMAL);
        }
        if (tvLostItem != null) tvLostItem.setTextColor(inactiveColor);
        if (tvMyPage != null) tvMyPage.setTextColor(inactiveColor);
        if (tvCommunity != null) {
            tvCommunity.setTextColor(activeColor);
            tvCommunity.setTypeface(null, android.graphics.Typeface.BOLD);
        }
    }
}
