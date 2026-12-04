package com.example.shuttlebus.community;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.shuttlebus.PostDetailActivity;
import com.example.shuttlebus.R;
import com.example.shuttlebus.WritePostActivity;
import com.example.shuttlebus.data.Notice;
import com.example.shuttlebus.data.NoticeRepository;
import com.example.shuttlebus.data.UserAccess;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.List;

public class CommunityFragment extends Fragment {

    private boolean isTimetableOpen = false;
    private PostAdapter postAdapter;
    private ActivityResultLauncher<Intent> writePostLauncher;
    private RecyclerView rvPosts;

    // ▼ (변경) 글 목록과 공지는 Firestore에서 실시간으로 받아온다
    private ListenerRegistration postsRegistration;
    private TextView tvNotice;
    private final NoticeRepository.Listener noticeListener = this::showNotice;

    public CommunityFragment() {
        // 필수 빈 생성자
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 새 글쓰기: 글은 WritePostActivity가 Firestore에 바로 저장하고,
        // 목록은 실시간 구독으로 자동 갱신되므로 여기서는 맨 위로 스크롤만 한다.
        writePostLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == android.app.Activity.RESULT_OK && rvPosts != null) {
                        rvPosts.scrollToPosition(0);
                    }
                }
        );
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_community, container, false);

        // ▼ 상단바 통일: 공통 top_bar.xml의 제목/뒤로가기 버튼 연결
        TextView tvTopBarTitle = view.findViewById(R.id.tvTopBarTitle);
        if (tvTopBarTitle != null) {
            tvTopBarTitle.setText("커뮤니티");
        }

        View btnBack = view.findViewById(R.id.btnBack);
        if (btnBack != null) btnBack.setVisibility(View.GONE); // Figma: 탭 화면엔 뒤로가기 없음
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> {
                if (getActivity() != null) {
                    getActivity().finish();
                }
            });
        }

        // 1. 더보기/접기 토글
        View timetableContainer = view.findViewById(R.id.timetableContainer);
        TextView tvToggle = view.findViewById(R.id.tvToggle);
        tvToggle.setOnClickListener(v -> {
            isTimetableOpen = !isTimetableOpen;
            timetableContainer.setVisibility(isTimetableOpen ? View.VISIBLE : View.GONE);
            tvToggle.setText(isTimetableOpen ? "접기" : "더보기");
        });

        // 2~3. 게시글 목록 (Firestore 실시간 구독, 숨긴 글 제외 + 고정 글 맨 위)
        rvPosts = view.findViewById(R.id.rvPosts);
        rvPosts.setLayoutManager(new LinearLayoutManager(getContext()));
        postAdapter = new PostAdapter(null, post -> {
            Intent intent = new Intent(getActivity(), PostDetailActivity.class);
            intent.putExtra(PostDetailActivity.EXTRA_POST_ID, post.getId());
            startActivity(intent);
        });
        rvPosts.setAdapter(postAdapter);
        postsRegistration = PostRepository.listenAll(all -> postAdapter.submit(PostRepository.forBoard(all)));

        // 4. 새 글쓰기 버튼 (글쓰기 제한된 계정은 막기)
        view.findViewById(R.id.fabWrite).setOnClickListener(v -> {
            if (getActivity() == null) return;
            UserAccess.requireCanWrite(getActivity(), () ->
                    writePostLauncher.launch(new Intent(getActivity(), WritePostActivity.class)));
        });

        // 4-1. 공지사항 줄: 관리자가 올린 최신 운행 공지
        tvNotice = view.findViewById(R.id.tvNotice);
        NoticeRepository.start();
        NoticeRepository.addListener(noticeListener);

        // 5. 시간표 채우기
        TableLayout tableA = view.findViewById(R.id.tableRouteA);
        TableLayout tableB = view.findViewById(R.id.tableRouteB);
        buildTimetable(tableA, tableB);

        // 6. 하단 안내 문구
        TextView tvFootnote = view.findViewById(R.id.tvFootnote);
        tvFootnote.setText(TimetableData.NOTICE_FOOTNOTE);

        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (postAdapter != null) {
            postAdapter.notifyDataSetChanged(); // "N분 전" 표시 갱신
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (postsRegistration != null) postsRegistration.remove();
        postsRegistration = null;
        NoticeRepository.removeListener(noticeListener);
    }

    /** 공지사항 줄: 지금 보여야 하는 최신 공지 (없으면 안내 문구) */
    private void showNotice(List<Notice> all) {
        if (tvNotice == null) return;
        Notice latest = NoticeRepository.latestShowing(all);
        tvNotice.setText(latest != null ? "[" + latest.type + "] " + latest.title : "등록된 운행 공지가 없어요");
    }

    private void buildTimetable(TableLayout tableA, TableLayout tableB) {
        tableA.addView(makeHeaderRow(new String[]{"학교출발", "한양대역도착", "마장역도착"}));
        for (String[] row : TimetableData.ROUTE_A) {
            tableA.addView(makeDataRow(row));
        }

        tableB.addView(makeHeaderRow(new String[]{"학교출발", "왕십리역도착"}));
        for (String[] row : TimetableData.ROUTE_B_MORNING) {
            tableB.addView(makeDataRow(row));
        }
        tableB.addView(makeNoticeRow("운행단축(운행안함)", 2));
        for (String[] row : TimetableData.ROUTE_B_AFTERNOON) {
            tableB.addView(makeDataRow(row));
        }
    }

    private TableRow makeHeaderRow(String[] labels) {
        TableRow row = new TableRow(getContext());
        row.setBackgroundColor(Color.parseColor("#E0E0E0"));
        for (String label : labels) {
            row.addView(makeCell(label, true));
        }
        return row;
    }

    private TableRow makeDataRow(String[] values) {
        TableRow row = new TableRow(getContext());
        for (String value : values) {
            row.addView(makeCell(value, false));
        }
        return row;
    }

    private TableRow makeNoticeRow(String text, int columnCount) {
        TableRow row = new TableRow(getContext());
        TextView cell = (TextView) makeCell(text, false);
        cell.setTextColor(Color.parseColor("#D32F2F"));
        TableRow.LayoutParams params = new TableRow.LayoutParams();
        params.span = columnCount;
        cell.setLayoutParams(params);
        row.addView(cell);
        return row;
    }

    private View makeCell(String text, boolean isHeader) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(16, 12, 16, 12);
        if (isHeader) {
            tv.setTypeface(null, Typeface.BOLD);
        } else {
            tv.setTextColor(Color.parseColor("#1565C0"));
        }
        return tv;
    }
}