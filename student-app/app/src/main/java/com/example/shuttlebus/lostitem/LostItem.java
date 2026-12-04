package com.example.shuttlebus.lostitem;

import com.example.shuttlebus.data.Session;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Date;

/**
 * ▶ 분실물 한 건 (Firestore lostItems/{id}).
 *
 *   (변경) 예전에는 휴대폰 메모리에만 있었지만, 이제 Firestore에 저장되어 모든 학생이 같이 보고
 *   관리자가 상태(보관 중 / 주인 찾음 / 폐기)와 보관 위치를 관리할 수 있다.
 *
 *   lostItems/{id} : { title, shuttleBus, dateTime, location, description, photo(base64 JPEG),
 *                      postedDate, status, hidden, authorUid, authorName, createdAt }
 *   ※ 사진은 Firebase Storage(유료 요금제 필요) 대신 작게 줄인 JPEG을 문서 안에 글자(base64)로 저장한다.
 */
public class LostItem {

    public static final String STATUS_KEEPING = "보관 중";
    public static final String STATUS_RETURNED = "주인 찾음";
    public static final String STATUS_DISCARDED = "폐기";
    public static final String[] STATUSES = {STATUS_KEEPING, STATUS_RETURNED, STATUS_DISCARDED};

    private final String id;
    private final String title;
    private final String shuttleBus;
    private final String dateTime;
    private final String location;
    private final String description;
    private final String photo;
    private final String postedDate;
    private final String status;
    private final boolean hidden;
    private final String authorUid;
    private final String authorName;
    private final Date createdAt;

    private LostItem(String id, String title, String shuttleBus, String dateTime, String location,
                     String description, String photo, String postedDate, String status, boolean hidden,
                     String authorUid, String authorName, Date createdAt) {
        this.id = id;
        this.title = title;
        this.shuttleBus = shuttleBus;
        this.dateTime = dateTime;
        this.location = location;
        this.description = description;
        this.photo = photo;
        this.postedDate = postedDate;
        this.status = status;
        this.hidden = hidden;
        this.authorUid = authorUid;
        this.authorName = authorName;
        this.createdAt = createdAt;
    }

    public static LostItem from(DocumentSnapshot doc) {
        String status = Session.str(doc, "status");
        return new LostItem(
                doc.getId(),
                Session.str(doc, "title"),
                Session.str(doc, "shuttleBus"),
                Session.str(doc, "dateTime"),
                Session.str(doc, "location"),
                Session.str(doc, "description"),
                Session.str(doc, "photo"),
                Session.str(doc, "postedDate"),
                status.isEmpty() ? STATUS_KEEPING : status,
                Session.bool(doc, "hidden"),
                Session.str(doc, "authorUid"),
                Session.str(doc, "authorName"),
                Session.date(doc, "createdAt"));
    }

    public String getId() { return id; }
    public String getTitle() { return title; }
    public String getShuttleBus() { return shuttleBus; }
    public String getDateTime() { return dateTime; }
    public String getLocation() { return location; }
    public String getDescription() { return description; }
    /** base64 JPEG (없으면 빈 문자열) */
    public String getPhoto() { return photo; }
    public String getPostedDate() { return postedDate; }
    public String getStatus() { return status; }
    public boolean isHidden() { return hidden; }
    public String getAuthorUid() { return authorUid; }
    public String getAuthorName() { return authorName.isEmpty() ? "익명" : authorName; }
    public Date getCreatedAt() { return createdAt; }

    public boolean isMine() {
        String uid = Session.uid();
        return uid != null && uid.equals(authorUid);
    }
}
