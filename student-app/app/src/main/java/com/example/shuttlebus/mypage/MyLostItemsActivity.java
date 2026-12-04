package com.example.shuttlebus.mypage;

import com.example.shuttlebus.PhoneSizedActivity;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.shuttlebus.R;
import com.example.shuttlebus.lostitem.LostItemAdapter;
import com.example.shuttlebus.lostitem.LostItemDialog;
import com.example.shuttlebus.lostitem.LostItemRepository;

// ▼ 마이페이지 > 내 활동 > "분실물 등록 내역".
// (변경) Firestore에서 내가 등록한 분실물만 불러온다. 관리 상태(보관 중 / 주인 찾음 / 폐기)도 함께 보인다.
public class MyLostItemsActivity extends PhoneSizedActivity {

    private LostItemAdapter adapter;
    private TextView tvEmpty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_my_activity);

        ((TextView) findViewById(R.id.tvTopBarTitle)).setText("분실물 등록 내역");
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        // 탭은 필요 없으므로 숨김
        findViewById(R.id.layoutTabs).setVisibility(View.GONE);

        RecyclerView recyclerView = findViewById(R.id.recyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new LostItemAdapter(null, item ->
                LostItemDialog.newInstance(item).show(getSupportFragmentManager(), "LostItemDialog"));
        recyclerView.setAdapter(adapter);

        tvEmpty = findViewById(R.id.tvEmpty);
        tvEmpty.setText("불러오는 중…");
        tvEmpty.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        LostItemRepository.loadMine(items -> {
            adapter.submit(items);
            tvEmpty.setText("등록한 분실물이 없어요");
            tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        });
    }
}
