package com.example.shuttlebus.admin;

import android.os.Bundle;

import com.example.shuttlebus.data.AdminLog;
import com.example.shuttlebus.data.Session;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ▶ 관리자 모드 > 사용자 · 관리자 관리.
 *   앱을 한 번이라도 연 학생(users 컬렉션)을 최근 접속 순으로 보여준다.
 *   - 관리자로 지정 / 관리자 해제 (admins/{uid} 문서를 만들거나 지움, 나 자신은 해제 불가)
 *   - 글쓰기 제한 / 제한 해제 (users/{uid}.banned) → 제한된 학생은 글·댓글·분실물을 못 올림
 *   - 탭: 전체 / 관리자·제한 (특별한 상태인 사용자만)
 */
public class AdminUsersActivity extends AdminListActivity {

    private static class User {
        String uid, name, studentId;
        Date lastSeen;
        boolean banned;
    }

    private ListenerRegistration usersReg, adminsReg;
    private final List<User> users = new ArrayList<>();
    private final Set<String> adminUids = new HashSet<>();
    private int tab = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupTopBar("사용자 · 관리자 관리");
        setupTabs("전체 사용자", "관리자 · 제한", index -> {
            tab = index;
            render();
        });

        usersReg = Session.db().collection("users").addSnapshotListener((snap, e) -> {
            users.clear();
            if (snap != null) {
                for (DocumentSnapshot doc : snap.getDocuments()) {
                    User u = new User();
                    u.uid = doc.getId();
                    u.name = Session.str(doc, "name");
                    u.studentId = Session.str(doc, "studentId");
                    u.lastSeen = Session.date(doc, "lastSeen");
                    u.banned = Session.bool(doc, "banned");
                    users.add(u);
                }
            }
            Collections.sort(users, (a, b) -> b.lastSeen.compareTo(a.lastSeen));
            render();
        });
        adminsReg = Session.db().collection("admins").addSnapshotListener((snap, e) -> {
            adminUids.clear();
            if (snap != null) for (DocumentSnapshot doc : snap.getDocuments()) adminUids.add(doc.getId());
            render();
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (usersReg != null) usersReg.remove();
        if (adminsReg != null) adminsReg.remove();
    }

    private void render() {
        List<AdminRow> rows = new ArrayList<>();
        for (User u : users) {
            boolean admin = adminUids.contains(u.uid);
            if (tab == 1 && !admin && !u.banned) continue;
            String badge = "";
            int style = AdminRow.BADGE_NONE;
            if (u.banned) {
                badge = "글쓰기 제한";
                style = AdminRow.BADGE_DANGER;
            } else if (admin) {
                badge = "관리자";
                style = AdminRow.BADGE_ACCENT;
            }
            String me = u.uid.equals(Session.uid()) ? " (나)" : "";
            rows.add(new AdminRow(
                    (u.name.isEmpty() ? "이름 없음" : u.name) + me,
                    "학번 " + (u.studentId.isEmpty() ? "-" : u.studentId),
                    "최근 접속 " + Session.timeAgo(u.lastSeen),
                    badge, style,
                    () -> showActions(u, admin)));
        }
        showRows(rows, tab == 0 ? "아직 사용자가 없어요" : "관리자나 제한된 사용자가 없어요");
    }

    private void showActions(User u, boolean admin) {
        boolean me = u.uid.equals(Session.uid());
        String name = u.name.isEmpty() ? u.studentId : u.name;
        List<String> items = new ArrayList<>();
        if (!me) items.add(admin ? "관리자 해제" : "관리자로 지정");
        if (!me) items.add(u.banned ? "글쓰기 제한 해제" : "글쓰기 제한");
        if (items.isEmpty()) {
            toast("내 계정은 여기서 바꿀 수 없어요");
            return;
        }
        choose(name, items.toArray(new String[0]), which -> {
            String action = items.get(which);
            switch (action) {
                case "관리자로 지정":
                    confirm("관리자 지정", name + " 님을 관리자로 지정할까요?\n공지 · 시간표 · 글 관리 권한이 생겨요.", "지정", () -> {
                        Map<String, Object> data = new HashMap<>();
                        data.put("name", u.name);
                        data.put("studentId", u.studentId);
                        data.put("addedBy", Session.uid());
                        data.put("addedAt", FieldValue.serverTimestamp());
                        Session.db().collection("admins").document(u.uid).set(data)
                                .addOnSuccessListener(x -> {
                                    AdminLog.write("관리자 지정", name);
                                    toast("관리자로 지정했어요");
                                });
                    });
                    break;
                case "관리자 해제":
                    confirm("관리자 해제", name + " 님의 관리자 권한을 해제할까요?", "해제", () ->
                            Session.db().collection("admins").document(u.uid).delete()
                                    .addOnSuccessListener(x -> {
                                        AdminLog.write("관리자 해제", name);
                                        toast("해제했어요");
                                    }));
                    break;
                case "글쓰기 제한":
                    confirm("글쓰기 제한", name + " 님이 글 · 댓글 · 분실물을 올리지 못하게 할까요?", "제한", () ->
                            setBanned(u, name, true));
                    break;
                default:
                    setBanned(u, name, false);
                    break;
            }
        });
    }

    private void setBanned(User u, String name, boolean banned) {
        Session.db().collection("users").document(u.uid).update("banned", banned)
                .addOnSuccessListener(x -> {
                    AdminLog.write(banned ? "글쓰기 제한" : "글쓰기 제한 해제", name);
                    toast(banned ? "글쓰기를 제한했어요" : "제한을 풀었어요");
                })
                .addOnFailureListener(e -> toast("바꾸지 못했어요"));
    }
}
