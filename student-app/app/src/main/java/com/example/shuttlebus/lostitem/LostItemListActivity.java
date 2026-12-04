package com.example.shuttlebus.lostitem;

import com.example.shuttlebus.PhoneSizedActivity;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.shuttlebus.CommunityHomeActivity;
import com.example.shuttlebus.NavRouter;
import com.example.shuttlebus.R;
import com.example.shuttlebus.data.UserAccess;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.firebase.firestore.ListenerRegistration;


// ▼ lost_item 프로젝트의 LostItemList를 shuttlebus 앱(분실물 게시판 탭)으로 옮겨온 화면.
// 목록/등록/상세 팝업 로직은 그대로 유지하고, 앱 전체와 통일된 상단바 + 하단 네비게이션 바만 새로 연결했다.
public class LostItemListActivity extends PhoneSizedActivity {

    private RecyclerView recyclerView;
    private LostItemAdapter adapter;
    private ListenerRegistration itemsRegistration; // (변경) Firestore 실시간 구독

    private ActivityResultLauncher<Intent> registerLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.lost_item_list);

        // ▼ 상단바(공통 top_bar.xml) 제목 + 뒤로가기 연결
        TextView tvTopBarTitle = findViewById(R.id.tvTopBarTitle);
        if (tvTopBarTitle != null) tvTopBarTitle.setText("분실물 센터");

        View btnBack = findViewById(R.id.btnBack);
        if (btnBack != null) btnBack.setVisibility(View.GONE); // Figma: 탭 화면엔 뒤로가기 없음
        if (btnBack != null) btnBack.setOnClickListener(v -> finish());

        recyclerView = findViewById(R.id.recyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        adapter = new LostItemAdapter(null, this::showItemDetail);
        recyclerView.setAdapter(adapter);
        // 모든 학생이 등록한 분실물 (관리자가 숨긴 글 제외)
        itemsRegistration = LostItemRepository.listenAll(all -> adapter.submit(LostItemRepository.visibleOnly(all)));

        registerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                this::handleRegisterResult
        );

        FloatingActionButton fab = findViewById(R.id.fab);
        fab.setOnClickListener(v -> UserAccess.requireCanWrite(this, () -> {
            Intent intent = new Intent(LostItemListActivity.this, LostItemRegisterActivity.class);
            registerLauncher.launch(intent);
        }));

        setupBottomNav();
    }

    // 등록 화면이 Firestore에 바로 저장하고, 목록은 실시간 구독으로 자동 갱신 → 맨 위로 스크롤만
    private void handleRegisterResult(ActivityResult result) {
        if (result.getResultCode() == RESULT_OK) {
            recyclerView.scrollToPosition(0);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (itemsRegistration != null) itemsRegistration.remove();
    }

    private void showItemDetail(LostItem item) {
        LostItemDialog dialog = LostItemDialog.newInstance(item);
        dialog.show(getSupportFragmentManager(), "LostItemDialog");
    }

    // ▼ 하단 네비게이션 바: 4개 탭이 각자 올바른 화면으로 이동하고, 눌린 탭만 파란색으로 강조되도록 연결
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
        // navLostItem: 이미 분실물 화면이므로 이동 없이 강조만 유지
        if (navMyPage != null) {
            navMyPage.setOnClickListener(v -> {
                NavRouter.goTab(this, com.example.shuttlebus.mypage.MyPageActivity.class);
            });
        }

        highlightLostItemTab();
    }

    private void highlightLostItemTab() {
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
        if (ivMyPage != null) ivMyPage.setColorFilter(inactiveColor);
        if (ivMyPage != null) ivMyPage.setBackgroundResource(0);
        if (ivLostItem != null) ivLostItem.setColorFilter(activeColor);
        if (ivLostItem != null) ivLostItem.setBackgroundResource(R.drawable.bg_nav_selected);

        if (tvShuttleBus != null) tvShuttleBus.setTextColor(inactiveColor);
        if (tvCommunity != null) tvCommunity.setTextColor(inactiveColor);
        if (tvMyPage != null) tvMyPage.setTextColor(inactiveColor);
        if (tvLostItem != null) {
            tvLostItem.setTextColor(activeColor);
            tvLostItem.setTypeface(null, android.graphics.Typeface.BOLD);
        }
    }
}
