package com.example.shuttlebus;

import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.example.shuttlebus.community.Comment;
import com.example.shuttlebus.community.Post;
import com.example.shuttlebus.community.PostRepository;
import com.example.shuttlebus.data.Session;
import com.example.shuttlebus.data.UserAccess;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;

/**
 * ▶ 커뮤니티 글 상세.
 *   (변경) Firestore에서 글과 댓글을 실시간으로 받아온다.
 *   - 오른쪽 위: 남의 글이면 "신고", 내 글이면 "삭제"
 *   - 댓글 길게 누르기: 남의 댓글이면 "신고", 내 댓글이면 "삭제"
 *   - 관리자가 숨긴 글/댓글은 학생에게 보이지 않는다 (관리자 화면에서 열 때는 [숨김] 표시와 함께 보임)
 */
public class PostDetailActivity extends PhoneSizedActivity {

    public static final String EXTRA_POST_ID = "post_id";
    /** 관리자 화면에서 열었는지 (숨긴 글/댓글도 보여줌) */
    public static final String EXTRA_ADMIN_VIEW = "admin_view";

    private String postId;
    private boolean adminView;
    private Post post;

    private TextView tvCategoryTag, tvTitle, tvMeta, tvContent, btnPostMenu;
    private ArrayAdapter<String> commentAdapter;
    private final List<String> commentLines = new ArrayList<>();
    private final List<Comment> shownComments = new ArrayList<>();

    private ListenerRegistration postRegistration, commentsRegistration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_post_detail);

        postId = getIntent().getStringExtra(EXTRA_POST_ID);
        adminView = getIntent().getBooleanExtra(EXTRA_ADMIN_VIEW, false);
        if (postId == null) {
            finish();
            return;
        }

        // 1. 화면 요소 연결
        tvCategoryTag = findViewById(R.id.tvDetailCategoryTag);
        tvTitle = findViewById(R.id.tvDetailTitle);
        tvMeta = findViewById(R.id.tvDetailMeta);
        tvContent = findViewById(R.id.tvDetailContent);
        btnPostMenu = findViewById(R.id.btnPostMenu);
        ListView lvComments = findViewById(R.id.lvComments);
        EditText etComment = findViewById(R.id.etComment);
        Button btnAddComment = findViewById(R.id.btnAddComment);
        TextView btnBack = findViewById(R.id.btnBack);

        // 2. 뒤로가기
        btnBack.setOnClickListener(v -> finish());

        // 3. 댓글 목록
        commentAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, commentLines);
        lvComments.setAdapter(commentAdapter);
        lvComments.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position < shownComments.size()) showCommentMenu(shownComments.get(position));
            return true;
        });

        // 4. 댓글 등록 (글쓰기 제한된 계정은 막기)
        btnAddComment.setOnClickListener(v -> {
            String text = etComment.getText().toString().trim();
            if (text.isEmpty() || post == null) return;
            UserAccess.requireCanWrite(this, () -> {
                btnAddComment.setEnabled(false);
                PostRepository.addComment(post, text)
                        .addOnSuccessListener(x -> etComment.setText(""))
                        .addOnFailureListener(e -> Toast.makeText(this, "댓글을 등록하지 못했어요", Toast.LENGTH_SHORT).show())
                        .addOnCompleteListener(t -> btnAddComment.setEnabled(true));
            });
        });

        // 5. 글 / 댓글 실시간 구독 + 조회수 1 증가
        PostRepository.increaseView(postId);
        postRegistration = PostRepository.listenPost(postId, this::showPost);
        commentsRegistration = PostRepository.listenComments(postId, this::showComments);
    }

    private void showPost(Post p) {
        if (p == null) {
            Toast.makeText(this, "삭제된 글이에요", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (p.isHidden() && !adminView) {
            Toast.makeText(this, "관리자가 숨긴 글이에요", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        post = p;
        tvCategoryTag.setText("[" + p.getCategory() + "]");
        String title = p.getTitle();
        if (p.isPinned()) title = "📌 " + title;
        if (p.isHidden()) title = "[숨김] " + title;
        tvTitle.setText(title);
        tvMeta.setText(p.getAuthorName() + " · " + p.getTimeAgo() + " · 조회 " + p.getViewCount());
        tvContent.setText(p.getContent().isEmpty() ? "(내용 없음)" : p.getContent());

        // 오른쪽 위 버튼: 내 글이면 삭제, 남의 글이면 신고
        btnPostMenu.setText(p.isMine() ? "삭제" : "신고");
        btnPostMenu.setOnClickListener(v -> {
            if (post.isMine()) confirmDeletePost(); else chooseReason(reason -> reportPost(reason));
        });
    }

    private void showComments(List<Comment> comments) {
        shownComments.clear();
        commentLines.clear();
        for (Comment c : comments) {
            if (c.hidden && !adminView) continue;
            shownComments.add(c);
            String prefix = c.hidden ? "[숨김] " : "";
            commentLines.add(prefix + c.text + "\n" + c.displayName() + " · " + Session.timeAgo(c.createdAt));
        }
        commentAdapter.notifyDataSetChanged();
    }

    // ───────────────────────── 신고 / 삭제 ─────────────────────────

    private interface ReasonCallback {
        void onReason(String reason);
    }

    private void chooseReason(ReasonCallback callback) {
        new AlertDialog.Builder(this)
                .setTitle("신고 사유를 골라 주세요")
                .setItems(PostRepository.REPORT_REASONS, (d, which) -> callback.onReason(PostRepository.REPORT_REASONS[which]))
                .setNegativeButton("취소", null)
                .show();
    }

    private void reportPost(String reason) {
        if (post == null) return;
        PostRepository.reportPost(post, reason)
                .addOnSuccessListener(x -> Toast.makeText(this, "신고가 접수됐어요. 관리자가 확인할게요", Toast.LENGTH_SHORT).show())
                .addOnFailureListener(e -> Toast.makeText(this, "신고하지 못했어요. 잠시 후 다시 시도해 주세요", Toast.LENGTH_SHORT).show());
    }

    private void confirmDeletePost() {
        new AlertDialog.Builder(this)
                .setTitle("글 삭제")
                .setMessage("이 글을 삭제할까요?")
                .setNegativeButton("취소", null)
                .setPositiveButton("삭제", (d, w) -> PostRepository.deleteMyPost(post)
                        .addOnSuccessListener(x -> {
                            Toast.makeText(this, "삭제했어요", Toast.LENGTH_SHORT).show();
                            finish();
                        }))
                .show();
    }

    private void showCommentMenu(Comment comment) {
        // 관리자 화면에서 연 경우: 댓글 숨기기 / 숨김 해제 / 삭제
        if (adminView) {
            String[] adminItems = {comment.hidden ? "댓글 숨김 해제" : "댓글 숨기기", "댓글 삭제"};
            new AlertDialog.Builder(this)
                    .setTitle("관리자 메뉴")
                    .setItems(adminItems, (d, which) -> {
                        if (which == 0) {
                            PostRepository.setCommentHidden(comment.id, comment.text, !comment.hidden);
                        } else {
                            new AlertDialog.Builder(this)
                                    .setMessage("이 댓글을 삭제할까요? 되돌릴 수 없어요.")
                                    .setNegativeButton("취소", null)
                                    .setPositiveButton("삭제", (d2, w2) ->
                                            PostRepository.deleteComment(comment.id, comment.postId, comment.text))
                                    .show();
                        }
                    })
                    .show();
            return;
        }

        boolean mine = comment.authorUid.equals(Session.uid());
        String[] items = {mine ? "댓글 삭제" : "댓글 신고"};
        new AlertDialog.Builder(this)
                .setItems(items, (d, which) -> {
                    if (mine) {
                        new AlertDialog.Builder(this)
                                .setMessage("이 댓글을 삭제할까요?")
                                .setNegativeButton("취소", null)
                                .setPositiveButton("삭제", (d2, w2) -> PostRepository.deleteMyComment(comment))
                                .show();
                    } else {
                        chooseReason(reason -> PostRepository.reportComment(comment, reason)
                                .addOnSuccessListener(x -> Toast.makeText(this, "신고가 접수됐어요", Toast.LENGTH_SHORT).show()));
                    }
                })
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (postRegistration != null) postRegistration.remove();
        if (commentsRegistration != null) commentsRegistration.remove();
    }
}
