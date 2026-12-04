package com.example.shuttlebus.data;

import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Date;

/**
 * ▶ 운행 공지 한 건.
 *   notices/{id} : { type, title, body, active, endAt, createdAt, createdBy }
 *   - type  : "운행 중단" / "운행 지연" / "시간 변경" / "안내"
 *   - endAt : 이 시각이 지나면 학생 화면에서 자동으로 사라짐
 *   - active: 관리자가 "공지 내리기"를 누르면 false
 */
public class Notice {

    public static final String[] TYPES = {"운행 중단", "운행 지연", "시간 변경", "안내"};

    public final String id;
    public final String type;
    public final String title;
    public final String body;
    public final boolean active;
    public final Date endAt;
    public final Date createdAt;

    public Notice(String id, String type, String title, String body, boolean active, Date endAt, Date createdAt) {
        this.id = id;
        this.type = type;
        this.title = title;
        this.body = body;
        this.active = active;
        this.endAt = endAt;
        this.createdAt = createdAt;
    }

    public static Notice from(DocumentSnapshot doc) {
        return new Notice(
                doc.getId(),
                Session.str(doc, "type").isEmpty() ? "안내" : Session.str(doc, "type"),
                Session.str(doc, "title"),
                Session.str(doc, "body"),
                Session.bool(doc, "active"),
                Session.date(doc, "endAt"),
                Session.date(doc, "createdAt"));
    }

    /** 지금 학생 화면에 보여야 하는 공지인지 */
    public boolean isShowingNow() {
        return active && endAt.getTime() > System.currentTimeMillis();
    }
}
