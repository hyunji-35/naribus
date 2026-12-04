package com.example.shuttlebus.admin;

import android.os.Bundle;

import com.example.shuttlebus.data.Session;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.List;

/**
 * ▶ 관리자 모드 > 관리 기록.
 *   누가 · 언제 · 무엇을 바꿨는지 최근 200건을 보여준다 (adminLogs 컬렉션).
 */
public class AdminLogsActivity extends AdminListActivity {

    private ListenerRegistration reg;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupTopBar("관리 기록");
        reg = Session.db().collection("adminLogs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(200)
                .addSnapshotListener((snap, e) -> {
                    List<AdminRow> rows = new ArrayList<>();
                    if (snap != null) {
                        for (DocumentSnapshot doc : snap.getDocuments()) {
                            String admin = Session.str(doc, "adminName");
                            rows.add(new AdminRow(
                                    Session.str(doc, "action"),
                                    Session.str(doc, "target"),
                                    (admin.isEmpty() ? "관리자" : admin) + " · " + Session.dateTime(Session.date(doc, "createdAt")),
                                    "", AdminRow.BADGE_NONE, null));
                        }
                    }
                    showRows(rows, "아직 관리 기록이 없어요");
                });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (reg != null) reg.remove();
    }
}
