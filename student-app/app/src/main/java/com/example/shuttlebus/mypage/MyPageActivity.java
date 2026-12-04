package com.example.shuttlebus.mypage;

import com.example.shuttlebus.PhoneSizedActivity;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.example.shuttlebus.CommunityHomeActivity;
import com.example.shuttlebus.LoginActivity;
import com.example.shuttlebus.NavRouter;
import com.example.shuttlebus.R;
import com.example.shuttlebus.admin.AdminHomeActivity;
import com.example.shuttlebus.data.UserAccess;
import com.example.shuttlebus.lostitem.LostItemListActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

// ▼ 마이페이지 화면 (마이페이지 전용 mypage 패키지로 분리).
// community/lostitem 패키지와 동일한 방식으로, 상단바(top_bar.xml) / 하단 네비게이션 바
// (bottom_nav_bar.xml)는 다른 화면들과 동일한 공통 레이아웃을 그대로 <include> 해서 사용한다.
public class MyPageActivity extends PhoneSizedActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mypage);

        // ▼ 상단바(공통 top_bar.xml) 제목 + 뒤로가기 연결
        TextView tvTopBarTitle = findViewById(R.id.tvTopBarTitle);
        if (tvTopBarTitle != null) tvTopBarTitle.setText("마이페이지");

        View btnBack = findViewById(R.id.btnBack);
        if (btnBack != null) btnBack.setVisibility(View.GONE); // Figma: 탭 화면엔 뒤로가기 없음
        if (btnBack != null) btnBack.setOnClickListener(v -> finish());

        loadProfile();
        setupMyActivity();
        setupAdminMode();
        setupLogout();
        setupBottomNav();
    }

    // ▼ 로그인한 사용자의 이름/학번을 Firebase에서 읽어 프로필 카드에 표시
    private void loadProfile() {
        TextView tvUserName = findViewById(R.id.tvUserName);
        TextView tvUserInfo = findViewById(R.id.tvUserInfo);
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            tvUserName.setText("로그인이 필요해요");
            tvUserInfo.setText("");
            return;
        }

        // 학번 = 로그인 이메일에서 @shuttlebus.app 을 뗀 부분
        String email = user.getEmail() != null ? user.getEmail() : "";
        String studentId = email.replace("@shuttlebus.app", "");

        // 이름 = 등록할 때 넣은 displayName
        String name = user.getDisplayName();
        tvUserName.setText(name != null && !name.isEmpty() ? name : "이름 없음");
        tvUserInfo.setText(studentId);
    }

    // ▼ 내 활동: 실제로 쓴 글/댓글, 등록한 분실물 목록 화면으로 이동
    private void setupMyActivity() {
        View rowMyPosts = findViewById(R.id.rowMyPosts);
        if (rowMyPosts != null) {
            rowMyPosts.setOnClickListener(v -> startActivity(new Intent(this, MyPostsActivity.class)));
        }
        View rowLostItemHistory = findViewById(R.id.rowLostItemHistory);
        if (rowLostItemHistory != null) {
            rowLostItemHistory.setOnClickListener(v -> startActivity(new Intent(this, MyLostItemsActivity.class)));
        }
    }

    // ▼ 관리자 모드: 관리자 명단(Firestore admins/{uid})에 있는 계정에만 버튼이 보이고, 누르면 관리자 모드로 이동
    private void setupAdminMode() {
        View rowAdminMode = findViewById(R.id.rowAdminMode);
        View divider = findViewById(R.id.dividerAdminMode);
        if (rowAdminMode == null) return;
        rowAdminMode.setOnClickListener(v -> startActivity(new Intent(this, AdminHomeActivity.class)));
        UserAccess.isAdmin(isAdmin -> {
            rowAdminMode.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
            if (divider != null) divider.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        });
    }

    // ▼ 로그아웃: 확인 팝업 → Firebase 로그아웃 → 로그인 화면으로 이동
    private void setupLogout() {
        View rowLogout = findViewById(R.id.rowLogout);
        if (rowLogout == null) return;

        rowLogout.setOnClickListener(v ->
                new AlertDialog.Builder(this)
                        .setTitle("로그아웃")
                        .setMessage("로그아웃 할까요?")
                        .setNegativeButton("취소", null)
                        .setPositiveButton("로그아웃", (dialog, which) -> logout())
                        .show());
    }

    private void logout() {
        // 1) Firebase 로그인 상태 해제
        FirebaseAuth.getInstance().signOut();

        // 2) 저장해둔 비밀번호 삭제 (아이디 저장은 유지) → 폰을 남이 집어도 한 번에 로그인 못 하게
        SharedPreferences prefs = getSharedPreferences("login_prefs", MODE_PRIVATE);
        prefs.edit().putBoolean("savePwd", false).remove("pwd").apply();

        // 3) 로그인 화면으로 이동 + 이전 화면 기록을 전부 지워서 뒤로가기로 못 돌아오게 함
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    // ▼ 하단 네비게이션 바: 4개 탭이 각자 올바른 화면으로 이동하고, 눌린 탭(마이페이지)만 파란색으로 강조되도록 연결
    private void setupBottomNav() {
        View navShuttleBus = findViewById(R.id.navShuttleBus);
        View navCommunity = findViewById(R.id.navCommunity);
        View navLostItem = findViewById(R.id.navLostItem);
        View navMyPage = findViewById(R.id.navMyPage);

        if (navShuttleBus != null) navShuttleBus.setOnClickListener(v -> NavRouter.goShuttle(this));
        // 홈 탭: 방면별 도착 정보 미리보기 화면으로 이동
        View navHome = findViewById(R.id.navHome);
        if (navHome != null) navHome.setOnClickListener(v -> NavRouter.goHome(this));
        if (navCommunity != null) {
            navCommunity.setOnClickListener(v -> {
                NavRouter.goTab(this, CommunityHomeActivity.class);
            });
        }
        if (navLostItem != null) {
            navLostItem.setOnClickListener(v -> {
                NavRouter.goTab(this, LostItemListActivity.class);
            });
        }
        // navMyPage: 이미 마이페이지이므로 이동 없이 강조만 유지
        if (navMyPage != null) navMyPage.setOnClickListener(v -> { /* 현재 화면 */ });

        highlightMyPageTab();
    }

    private void highlightMyPageTab() {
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
        if (ivCommunity != null) ivCommunity.setColorFilter(inactiveColor);
        if (ivCommunity != null) ivCommunity.setBackgroundResource(0);
        if (ivLostItem != null) ivLostItem.setColorFilter(inactiveColor);
        if (ivLostItem != null) ivLostItem.setBackgroundResource(0);
        if (ivMyPage != null) ivMyPage.setColorFilter(activeColor);
        if (ivMyPage != null) ivMyPage.setBackgroundResource(R.drawable.bg_nav_selected);

        if (tvShuttleBus != null) {
            tvShuttleBus.setTextColor(inactiveColor);
            tvShuttleBus.setTypeface(null, android.graphics.Typeface.NORMAL);
        }
        if (tvCommunity != null) tvCommunity.setTextColor(inactiveColor);
        if (tvLostItem != null) tvLostItem.setTextColor(inactiveColor);
        if (tvMyPage != null) {
            tvMyPage.setTextColor(activeColor);
            tvMyPage.setTypeface(null, android.graphics.Typeface.BOLD);
        }
    }
}