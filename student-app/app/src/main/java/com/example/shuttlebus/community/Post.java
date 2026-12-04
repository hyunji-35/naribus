package com.example.shuttlebus.community;

import com.example.shuttlebus.data.Session;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * ▶ 커뮤니티 글 한 건 (Firestore posts/{id}).
 *
 *   (변경) 예전에는 휴대폰 메모리에만 있던 글이라 다른 학생에게 안 보이고 앱을 끄면 사라졌다.
 *   이제 Firestore에 저장되어 모든 학생이 같이 보고, 관리자가 숨김/고정/삭제할 수 있다.
 *
 *   posts/{id} : { category, title, content, authorUid, authorName, createdAt,
 *                  viewCount, likeCount, likedBy[], commentCount, reportCount, pinned, hidden }
 */
public class Post {

    private final String id;
    private final String category;
    private final String title;
    private final String content;
    private final String authorUid;
    private final String authorName;
    private final Date createdAt;
    private final long viewCount;
    private final long likeCount;
    private final long commentCount;
    private final long reportCount;
    private final List<String> likedBy;
    private final boolean pinned;
    private final boolean hidden;

    private Post(String id, String category, String title, String content, String authorUid, String authorName,
                 Date createdAt, long viewCount, long likeCount, long commentCount, long reportCount,
                 List<String> likedBy, boolean pinned, boolean hidden) {
        this.id = id;
        this.category = category;
        this.title = title;
        this.content = content;
        this.authorUid = authorUid;
        this.authorName = authorName;
        this.createdAt = createdAt;
        this.viewCount = viewCount;
        this.likeCount = likeCount;
        this.commentCount = commentCount;
        this.reportCount = reportCount;
        this.likedBy = likedBy;
        this.pinned = pinned;
        this.hidden = hidden;
    }

    @SuppressWarnings("unchecked")
    public static Post from(DocumentSnapshot doc) {
        List<String> liked = new ArrayList<>();
        Object raw = doc.get("likedBy");
        if (raw instanceof List) {
            for (Object o : (List<Object>) raw) if (o != null) liked.add(o.toString());
        }
        String category = Session.str(doc, "category");
        return new Post(
                doc.getId(),
                category.isEmpty() ? "자유" : category,
                Session.str(doc, "title"),
                Session.str(doc, "content"),
                Session.str(doc, "authorUid"),
                Session.str(doc, "authorName"),
                Session.date(doc, "createdAt"),
                Session.num(doc, "viewCount"),
                Session.num(doc, "likeCount"),
                Session.num(doc, "commentCount"),
                Session.num(doc, "reportCount"),
                liked,
                Session.bool(doc, "pinned"),
                Session.bool(doc, "hidden"));
    }

    public String getId() { return id; }
    public String getCategory() { return category; }
    public String getTitle() { return title; }
    public String getContent() { return content; }
    public String getAuthorUid() { return authorUid; }
    public String getAuthorName() { return authorName.isEmpty() ? "익명" : authorName; }
    public Date getCreatedAt() { return createdAt; }
    public String getTimeAgo() { return Session.timeAgo(createdAt); }
    public long getViewCount() { return viewCount; }
    public long getLikeCount() { return likeCount; }
    public long getCommentCount() { return commentCount; }
    public long getReportCount() { return reportCount; }
    public boolean isPinned() { return pinned; }
    public boolean isHidden() { return hidden; }

    /** 내가 좋아요를 눌렀는지 */
    public boolean isLiked() {
        String uid = Session.uid();
        return uid != null && likedBy.contains(uid);
    }

    /** 내가 쓴 글인지 */
    public boolean isMine() {
        String uid = Session.uid();
        return uid != null && uid.equals(authorUid);
    }
}
