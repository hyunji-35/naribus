package com.example.shuttlebus.admin;

import android.os.Bundle;

import com.example.shuttlebus.lostitem.LostItem;
import com.example.shuttlebus.lostitem.LostItemDialog;
import com.example.shuttlebus.lostitem.LostItemRepository;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;

/**
 * ▶ 관리자 모드 > 분실물 관리.
 *   - 분실물을 누르면: 상세 보기 / 상태 바꾸기(보관 중 · 주인 찾음 · 폐기) / 보관 위치 수정 / 숨기기 / 삭제
 *   - 위쪽 버튼: 등록한 지 30일 지난 분실물 한 번에 숨기기 (정리)
 */
public class AdminLostItemsActivity extends AdminListActivity {

    private static final int CLEANUP_DAYS = 30;

    private ListenerRegistration reg;
    private List<LostItem> items = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupTopBar("분실물 관리");
        setupAction(CLEANUP_DAYS + "일 지난 분실물 정리", () ->
                confirm("오래된 분실물 정리",
                        "등록한 지 " + CLEANUP_DAYS + "일이 지난 분실물을 학생 화면에서 숨길까요?\n(삭제가 아니라 숨김이라 나중에 다시 보이게 할 수 있어요)",
                        "정리하기",
                        () -> {
                            int count = LostItemRepository.hideOlderThan(items, CLEANUP_DAYS);
                            toast(count > 0 ? count + "건을 숨겼어요" : "정리할 분실물이 없어요");
                        }));
        reg = LostItemRepository.listenAll(all -> {
            items = all;
            render();
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (reg != null) reg.remove();
    }

    private void render() {
        List<AdminRow> rows = new ArrayList<>();
        for (LostItem item : items) {
            String badge;
            int style;
            if (item.isHidden()) {
                badge = "숨김 · " + item.getStatus();
                style = AdminRow.BADGE_NEUTRAL;
            } else if (LostItem.STATUS_RETURNED.equals(item.getStatus())) {
                badge = item.getStatus();
                style = AdminRow.BADGE_OK;
            } else if (LostItem.STATUS_DISCARDED.equals(item.getStatus())) {
                badge = item.getStatus();
                style = AdminRow.BADGE_NEUTRAL;
            } else {
                badge = item.getStatus();
                style = AdminRow.BADGE_WARN;
            }
            rows.add(new AdminRow(
                    item.getTitle(),
                    item.getShuttleBus() + " · 보관: " + item.getLocation(),
                    "등록 " + item.getPostedDate() + " · " + item.getAuthorName(),
                    badge, style,
                    () -> showActions(item)));
        }
        showRows(rows, "등록된 분실물이 없어요");
    }

    private void showActions(LostItem item) {
        String[] actions = {"상세 보기", "상태 바꾸기", "보관 위치 수정", item.isHidden() ? "숨김 해제" : "숨기기", "삭제"};
        choose(item.getTitle(), actions, which -> {
            if (which == 0) {
                LostItemDialog.newInstance(item).show(getSupportFragmentManager(), "LostItemDialog");
            } else if (which == 1) {
                choose("상태 바꾸기", LostItem.STATUSES, s ->
                        LostItemRepository.setStatus(item, LostItem.STATUSES[s])
                                .addOnSuccessListener(x -> toast("'" + LostItem.STATUSES[s] + "'(으)로 바꿨어요")));
            } else if (which == 2) {
                askText("보관 위치 수정", item.getLocation(), "예: 도서관 분실물 센터", text ->
                        LostItemRepository.setLocation(item, text).addOnSuccessListener(x -> toast("수정했어요")));
            } else if (which == 3) {
                LostItemRepository.setHidden(item, !item.isHidden()).addOnSuccessListener(x -> toast("반영했어요"));
            } else {
                confirm("분실물 삭제", "이 분실물 글을 삭제할까요? 되돌릴 수 없어요.", "삭제", () ->
                        LostItemRepository.delete(item).addOnSuccessListener(x -> toast("삭제했어요")));
            }
        });
    }
}
