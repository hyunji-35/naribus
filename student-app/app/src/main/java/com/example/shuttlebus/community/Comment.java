package com.example.shuttlebus.community;

import com.example.shuttlebus.data.Session;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Date;

/**
 * ▶ 커뮤니티 댓글 한 건 (Firestore comments/{id}).
 *   comments/{id} : { postId, postTitle, postCategory, text, authorUid, authorName, createdAt, hidden }
 *   (글 제목/카테고리를 같이 저장해 두면 마이페이지 "내가 쓴 댓글"에서 글을 다시 안 읽어도 된다)
 */
public class Comment {

    public final String id;
    public final String postId;
    public final String postTitle;
    public final String postCategory;
    public final String text;
    public final String authorUid;
    public final String authorName;
    public final Date createdAt;
    public final boolean hidden;

    private Comment(String id, String postId, String postTitle, String postCategory, String text,
                    String authorUid, String authorName, Date createdAt, boolean hidden) {
        this.id = id;
        this.postId = postId;
        this.postTitle = postTitle;
        this.postCategory = postCategory;
        this.text = text;
        this.authorUid = authorUid;
        this.authorName = authorName;
        this.createdAt = createdAt;
        this.hidden = hidden;
    }

    public static Comment from(DocumentSnapshot doc) {
        return new Comment(
                doc.getId(),
                Session.str(doc, "postId"),
                Session.str(doc, "postTitle"),
                Session.str(doc, "postCategory"),
                Session.str(doc, "text"),
                Session.str(doc, "authorUid"),
                Session.str(doc, "authorName"),
                Session.date(doc, "createdAt"),
                Session.bool(doc, "hidden"));
    }

    public String displayName() {
        return authorName.isEmpty() ? "익명" : authorName;
    }
}
