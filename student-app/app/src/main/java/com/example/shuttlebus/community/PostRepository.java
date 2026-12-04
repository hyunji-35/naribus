package com.example.shuttlebus.community;

import android.util.Log;

import com.example.shuttlebus.data.AdminLog;
import com.example.shuttlebus.data.Session;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ▶ 커뮤니티 글 / 댓글 / 신고를 Firestore에서 읽고 쓰는 곳.
 *
 *   (변경) 예전에는 휴대폰 메모리 리스트였지만, 이제 모든 학생이 같은 글을 보도록 Firestore를 쓴다.
 *   ※ 복합 색인(index)이 필요 없도록 쿼리는 조건 하나만 쓰고, 정렬은 앱에서 한다.
 */
public final class PostRepository {

    public interface PostsListener {
        void onPosts(List<Post> posts);
    }

    public interface PostListener {
        /** post == null 이면 삭제된 글 */
        void onPost(Post post);
    }

    public interface CommentsListener {
        void onComments(List<Comment> comments);
    }

    private static final String TAG = "PostRepository";

    private PostRepository() {}

    private static com.google.firebase.firestore.CollectionReference posts() {
        return Session.db().collection("posts");
    }

    private static com.google.firebase.firestore.CollectionReference comments() {
        return Session.db().collection("comments");
    }

    // ───────────────────────── 글 목록 ─────────────────────────

    /** 전체 글을 최신순으로 실시간 구독 (숨긴 글 포함 — 학생 화면은 forBoard()로 걸러서 사용) */
    public static ListenerRegistration listenAll(PostsListener listener) {
        return posts().orderBy("createdAt", Query.Direction.DESCENDING)
                .addSnapshotListener((snap, e) -> {
                    if (e != null || snap == null) {
                        Log.w(TAG, "글 목록 불러오기 실패", e);
                        listener.onPosts(new ArrayList<>());
                        return;
                    }
                    listener.onPosts(toPosts(snap));
                });
    }

    /** 학생 게시판용: 숨긴 글 빼고, 고정 글을 맨 위로 */
    public static List<Post> forBoard(List<Post> all) {
        List<Post> pinned = new ArrayList<>();
        List<Post> normal = new ArrayList<>();
        for (Post p : all) {
            if (p.isHidden()) continue;
            if (p.isPinned()) pinned.add(p); else normal.add(p);
        }
        pinned.addAll(normal);
        return pinned;
    }

    private static List<Post> toPosts(QuerySnapshot snap) {
        List<Post> list = new ArrayList<>();
        for (DocumentSnapshot doc : snap.getDocuments()) list.add(Post.from(doc));
        return list;
    }

    /** 글 하나 실시간 구독 */
    public static ListenerRegistration listenPost(String postId, PostListener listener) {
        return posts().document(postId).addSnapshotListener((doc, e) -> {
            if (e != null) {
                Log.w(TAG, "글 불러오기 실패", e);
                return;
            }
            listener.onPost(doc != null && doc.exists() ? Post.from(doc) : null);
        });
    }

    /** 내가 쓴 글 (최신순) */
    public static void loadMyPosts(PostsListener listener) {
        String uid = Session.uid();
        if (uid == null) {
            listener.onPosts(new ArrayList<>());
            return;
        }
        posts().whereEqualTo("authorUid", uid).get()
                .addOnSuccessListener(snap -> {
                    List<Post> list = toPosts(snap);
                    Collections.sort(list, (a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt()));
                    listener.onPosts(list);
                })
                .addOnFailureListener(e -> listener.onPosts(new ArrayList<>()));
    }

    // ───────────────────────── 글 쓰기 / 좋아요 / 조회수 ─────────────────────────

    public static Task<DocumentReference> addPost(String category, String title, String content) {
        Map<String, Object> data = new HashMap<>();
        data.put("category", category);
        data.put("title", title);
        data.put("content", content);
        data.put("authorUid", Session.uid());
        data.put("authorName", Session.displayName());
        data.put("createdAt", FieldValue.serverTimestamp());
        data.put("viewCount", 0);
        data.put("likeCount", 0);
        data.put("likedBy", new ArrayList<String>());
        data.put("commentCount", 0);
        data.put("reportCount", 0);
        data.put("pinned", false);
        data.put("hidden", false);
        return posts().add(data);
    }

    public static void toggleLike(Post post) {
        String uid = Session.uid();
        if (uid == null) return;
        Map<String, Object> update = new HashMap<>();
        if (post.isLiked()) {
            update.put("likedBy", FieldValue.arrayRemove(uid));
            update.put("likeCount", FieldValue.increment(-1));
        } else {
            update.put("likedBy", FieldValue.arrayUnion(uid));
            update.put("likeCount", FieldValue.increment(1));
        }
        posts().document(post.getId()).update(update);
    }

    public static void increaseView(String postId) {
        posts().document(postId).update("viewCount", FieldValue.increment(1));
    }

    // ───────────────────────── 댓글 ─────────────────────────

    /** 이 글의 댓글을 실시간 구독 (오래된 순, 숨긴 댓글 포함) */
    public static ListenerRegistration listenComments(String postId, CommentsListener listener) {
        return comments().whereEqualTo("postId", postId).addSnapshotListener((snap, e) -> {
            if (e != null || snap == null) {
                Log.w(TAG, "댓글 불러오기 실패", e);
                listener.onComments(new ArrayList<>());
                return;
            }
            List<Comment> list = new ArrayList<>();
            for (DocumentSnapshot doc : snap.getDocuments()) list.add(Comment.from(doc));
            Collections.sort(list, (a, b) -> a.createdAt.compareTo(b.createdAt));
            listener.onComments(list);
        });
    }

    public static Task<Void> addComment(Post post, String text) {
        Map<String, Object> data = new HashMap<>();
        data.put("postId", post.getId());
        data.put("postTitle", post.getTitle());
        data.put("postCategory", post.getCategory());
        data.put("text", text);
        data.put("authorUid", Session.uid());
        data.put("authorName", Session.displayName());
        data.put("createdAt", FieldValue.serverTimestamp());
        data.put("hidden", false);

        WriteBatch batch = Session.db().batch();
        batch.set(comments().document(), data);
        batch.update(posts().document(post.getId()), "commentCount", FieldValue.increment(1));
        return batch.commit();
    }

    /** 내가 쓴 댓글 (최신순) */
    public static void loadMyComments(CommentsListener listener) {
        String uid = Session.uid();
        if (uid == null) {
            listener.onComments(new ArrayList<>());
            return;
        }
        comments().whereEqualTo("authorUid", uid).get()
                .addOnSuccessListener(snap -> {
                    List<Comment> list = new ArrayList<>();
                    for (DocumentSnapshot doc : snap.getDocuments()) list.add(Comment.from(doc));
                    Collections.sort(list, (a, b) -> b.createdAt.compareTo(a.createdAt));
                    listener.onComments(list);
                })
                .addOnFailureListener(e -> listener.onComments(new ArrayList<>()));
    }

    /** 내 댓글 삭제 (학생용, 관리 기록 없음) */
    public static Task<Void> deleteMyComment(Comment comment) {
        WriteBatch batch = Session.db().batch();
        batch.delete(comments().document(comment.id));
        batch.update(posts().document(comment.postId), "commentCount", FieldValue.increment(-1));
        return batch.commit();
    }

    /** 내 글 삭제 (학생용) */
    public static Task<Void> deleteMyPost(Post post) {
        return posts().document(post.getId()).delete();
    }

    // ───────────────────────── 신고 ─────────────────────────

    public static final String[] REPORT_REASONS = {"욕설 · 비방", "광고 · 도배", "개인정보 노출", "허위 정보", "기타"};

    /** 글 신고 */
    public static Task<Void> reportPost(Post post, String reason) {
        WriteBatch batch = Session.db().batch();
        batch.set(Session.db().collection("reports").document(), report("post", post.getId(), "",
                post.getTitle(), post.getAuthorName(), reason));
        batch.update(posts().document(post.getId()), "reportCount", FieldValue.increment(1));
        return batch.commit();
    }

    /** 댓글 신고 */
    public static Task<DocumentReference> reportComment(Comment comment, String reason) {
        return Session.db().collection("reports").add(report("comment", comment.postId, comment.id,
                comment.text, comment.displayName(), reason));
    }

    private static Map<String, Object> report(String type, String postId, String commentId,
                                              String targetText, String targetAuthor, String reason) {
        Map<String, Object> data = new HashMap<>();
        data.put("targetType", type);       // "post" / "comment"
        data.put("postId", postId);
        data.put("commentId", commentId);
        data.put("targetText", targetText);
        data.put("targetAuthor", targetAuthor);
        data.put("reason", reason);
        data.put("reporterUid", Session.uid());
        data.put("status", "open");         // "open" = 처리 대기, "resolved" = 처리 완료
        data.put("createdAt", FieldValue.serverTimestamp());
        return data;
    }

    // ───────────────────────── 관리자 전용 ─────────────────────────

    public static Task<Void> setHidden(Post post, boolean hidden) {
        AdminLog.write(hidden ? "글 숨김" : "글 숨김 해제", post.getTitle());
        return posts().document(post.getId()).update("hidden", hidden);
    }

    public static Task<Void> setPinned(Post post, boolean pinned) {
        AdminLog.write(pinned ? "글 상단 고정" : "글 고정 해제", post.getTitle());
        return posts().document(post.getId()).update("pinned", pinned);
    }

    /** 글 삭제 (그 글의 댓글도 함께 삭제) */
    public static void deletePost(String postId, String title) {
        AdminLog.write("글 삭제", title);
        comments().whereEqualTo("postId", postId).get().addOnSuccessListener(snap -> {
            WriteBatch batch = Session.db().batch();
            for (DocumentSnapshot doc : snap.getDocuments()) batch.delete(doc.getReference());
            batch.delete(posts().document(postId));
            batch.commit();
        });
    }

    public static Task<Void> setCommentHidden(String commentId, String text, boolean hidden) {
        AdminLog.write(hidden ? "댓글 숨김" : "댓글 숨김 해제", text);
        return comments().document(commentId).update("hidden", hidden);
    }

    public static Task<Void> deleteComment(String commentId, String postId, String text) {
        AdminLog.write("댓글 삭제", text);
        WriteBatch batch = Session.db().batch();
        batch.delete(comments().document(commentId));
        if (postId != null && !postId.isEmpty()) {
            batch.update(posts().document(postId), "commentCount", FieldValue.increment(-1));
        }
        return batch.commit();
    }
}
