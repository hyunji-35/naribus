package com.example.shuttlebus.admin;

import android.content.Intent;
import android.os.Bundle;

import com.example.shuttlebus.PostDetailActivity;
import com.example.shuttlebus.community.Post;
import com.example.shuttlebus.community.PostRepository;
import com.example.shuttlebus.data.AdminLog;
import com.example.shuttlebus.data.Session;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ▶ 관리자 모드 > 커뮤니티 관리.
 *   [신고 처리] 학생들이 신고한 글/댓글을 대상별로 묶어서 보여준다.
 *              → 글 보기 / 숨기기 / 삭제 / 문제 없음(신고 닫기). 처리하면 그 대상의 신고가 모두 "처리 완료"가 된다.
 *   [전체 글]  숨긴 글까지 전부 보여준다 → 글 보기 / 상단 고정 / 숨기기 / 삭제
 *   댓글 관리는 "글 보기"로 들어가서 댓글을 길게 누르면 숨기기 / 삭제할 수 있다.
 */
public class AdminCommunityActivity extends AdminListActivity {

    private int tab = 0;
    private ListenerRegistration reportsReg, postsReg;
    private List<ReportGroup> reportGroups = new ArrayList<>();
    private List<Post> posts = new ArrayList<>();

    /** 같은 글/댓글에 들어온 신고들을 하나로 묶은 것 */
    private static class ReportGroup {
        String type;       // "post" / "comment"
        String postId;
        String commentId;
        String targetText;
        String targetAuthor;
        Date latest = new Date(0);
        final List<String> reasons = new ArrayList<>();
        final List<String> reportIds = new ArrayList<>();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupTopBar("커뮤니티 관리");
        setupTabs("신고 처리", "전체 글", index -> {
            tab = index;
            render();
        });

        reportsReg = Session.db().collection("reports").whereEqualTo("status", "open")
                .addSnapshotListener((snap, e) -> {
                    reportGroups = snap != null ? group(snap.getDocuments()) : new ArrayList<>();
                    render();
                });
        postsReg = PostRepository.listenAll(all -> {
            posts = all;
            render();
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (reportsReg != null) reportsReg.remove();
        if (postsReg != null) postsReg.remove();
    }

    private List<ReportGroup> group(List<DocumentSnapshot> docs) {
        Map<String, ReportGroup> map = new LinkedHashMap<>();
        for (DocumentSnapshot doc : docs) {
            String type = Session.str(doc, "targetType");
            String key = type + "|" + Session.str(doc, "postId") + "|" + Session.str(doc, "commentId");
            ReportGroup g = map.get(key);
            if (g == null) {
                g = new ReportGroup();
                g.type = type;
                g.postId = Session.str(doc, "postId");
                g.commentId = Session.str(doc, "commentId");
                g.targetText = Session.str(doc, "targetText");
                g.targetAuthor = Session.str(doc, "targetAuthor");
                map.put(key, g);
            }
            g.reasons.add(Session.str(doc, "reason"));
            g.reportIds.add(doc.getId());
            Date at = Session.date(doc, "createdAt");
            if (at.after(g.latest)) g.latest = at;
        }
        List<ReportGroup> list = new ArrayList<>(map.values());
        // 신고가 많은 순 → 최근 순
        list.sort((a, b) -> a.reportIds.size() != b.reportIds.size()
                ? b.reportIds.size() - a.reportIds.size()
                : b.latest.compareTo(a.latest));
        return list;
    }

    private void render() {
        List<AdminRow> rows = new ArrayList<>();
        if (tab == 0) {
            for (ReportGroup g : reportGroups) {
                boolean isPost = "post".equals(g.type);
                String reason = g.reasons.isEmpty() ? "" : g.reasons.get(0)
                        + (g.reasons.size() > 1 ? " 외 " + (g.reasons.size() - 1) + "건" : "");
                rows.add(new AdminRow(
                        (isPost ? "[글] " : "[댓글] ") + g.targetText,
                        "사유: " + reason,
                        "작성자 " + (g.targetAuthor.isEmpty() ? "익명" : g.targetAuthor) + " · 최근 신고 " + Session.timeAgo(g.latest),
                        "신고 " + g.reportIds.size(), AdminRow.BADGE_DANGER,
                        () -> showReportActions(g)));
            }
            showRows(rows, "처리할 신고가 없어요");
        } else {
            for (Post p : posts) {
                String badge = "";
                int style = AdminRow.BADGE_NONE;
                if (p.isHidden()) {
                    badge = "숨김";
                    style = AdminRow.BADGE_WARN;
                } else if (p.isPinned()) {
                    badge = "고정";
                    style = AdminRow.BADGE_ACCENT;
                } else if (p.getReportCount() > 0) {
                    badge = "신고 " + p.getReportCount();
                    style = AdminRow.BADGE_DANGER;
                }
                rows.add(new AdminRow(
                        "[" + p.getCategory() + "] " + p.getTitle(),
                        p.getContent(),
                        p.getAuthorName() + " · " + p.getTimeAgo() + " · 조회 " + p.getViewCount() + " · 댓글 " + p.getCommentCount(),
                        badge, style,
                        () -> showPostActions(p)));
            }
            showRows(rows, "아직 올라온 글이 없어요");
        }
    }

    // ───────────────────────── 신고 처리 ─────────────────────────

    private void showReportActions(ReportGroup g) {
        boolean isPost = "post".equals(g.type);
        String[] items = isPost
                ? new String[]{"글 보기", "글 숨기기", "글 삭제", "문제 없음 (신고 닫기)"}
                : new String[]{"댓글이 달린 글 보기", "댓글 숨기기", "댓글 삭제", "문제 없음 (신고 닫기)"};
        choose(g.targetText, items, which -> {
            if (which == 0) {
                openPost(g.postId);
            } else if (which == 1) {
                if (isPost) {
                    Session.db().collection("posts").document(g.postId).update("hidden", true)
                            .addOnSuccessListener(x -> {
                                AdminLog.write("신고된 글 숨김", g.targetText);
                                resolve(g, "숨김");
                            })
                            .addOnFailureListener(e -> toast("이미 삭제된 글이에요"));
                } else {
                    PostRepository.setCommentHidden(g.commentId, g.targetText, true)
                            .addOnSuccessListener(x -> resolve(g, "숨김"))
                            .addOnFailureListener(e -> toast("이미 삭제된 댓글이에요"));
                }
            } else if (which == 2) {
                confirm(isPost ? "글 삭제" : "댓글 삭제", "삭제하면 되돌릴 수 없어요. 삭제할까요?", "삭제", () -> {
                    if (isPost) {
                        PostRepository.deletePost(g.postId, g.targetText);
                    } else {
                        PostRepository.deleteComment(g.commentId, g.postId, g.targetText);
                    }
                    resolve(g, "삭제");
                });
            } else {
                AdminLog.write("신고 닫기 (문제 없음)", g.targetText);
                resolve(g, "문제 없음");
            }
        });
    }

    /** 이 대상에 들어온 신고를 모두 처리 완료로 */
    private void resolve(ReportGroup g, String action) {
        WriteBatch batch = Session.db().batch();
        for (String id : g.reportIds) {
            Map<String, Object> update = new java.util.HashMap<>();
            update.put("status", "resolved");
            update.put("action", action);
            update.put("resolvedBy", Session.uid());
            update.put("resolvedAt", FieldValue.serverTimestamp());
            batch.update(Session.db().collection("reports").document(id), update);
        }
        batch.commit().addOnSuccessListener(x -> toast("처리했어요 (" + action + ")"));
    }

    // ───────────────────────── 전체 글 ─────────────────────────

    private void showPostActions(Post p) {
        String[] items = {"글 보기", p.isPinned() ? "상단 고정 해제" : "상단 고정", p.isHidden() ? "숨김 해제" : "숨기기", "삭제"};
        choose(p.getTitle(), items, which -> {
            if (which == 0) {
                openPost(p.getId());
            } else if (which == 1) {
                PostRepository.setPinned(p, !p.isPinned()).addOnSuccessListener(x -> toast("반영했어요"));
            } else if (which == 2) {
                PostRepository.setHidden(p, !p.isHidden()).addOnSuccessListener(x -> toast("반영했어요"));
            } else {
                confirm("글 삭제", "이 글과 댓글을 모두 삭제할까요? 되돌릴 수 없어요.", "삭제", () -> {
                    PostRepository.deletePost(p.getId(), p.getTitle());
                    toast("삭제했어요");
                });
            }
        });
    }

    private void openPost(String postId) {
        Intent intent = new Intent(this, PostDetailActivity.class);
        intent.putExtra(PostDetailActivity.EXTRA_POST_ID, postId);
        intent.putExtra(PostDetailActivity.EXTRA_ADMIN_VIEW, true);
        startActivity(intent);
    }
}
