package com.example.shuttlebus.mypage;

import com.example.shuttlebus.PhoneSizedActivity;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.shuttlebus.PostDetailActivity;
import com.example.shuttlebus.R;
import com.example.shuttlebus.community.Comment;
import com.example.shuttlebus.community.PostAdapter;
import com.example.shuttlebus.community.PostRepository;

import java.util.List;

// ▼ 마이페이지 > 내 활동 > "내가 쓴 글 / 댓글".
// (변경) Firestore에서 내 uid로 쓴 글 / 댓글을 불러온다.
public class MyPostsActivity extends PhoneSizedActivity {

    private RecyclerView recyclerView;
    private TextView tvEmpty, tabPosts, tabComments;
    private boolean showComments = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_my_activity);

        ((TextView) findViewById(R.id.tvTopBarTitle)).setText("내가 쓴 글 / 댓글");
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        recyclerView = findViewById(R.id.recyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        tvEmpty = findViewById(R.id.tvEmpty);
        tabPosts = findViewById(R.id.tabPosts);
        tabComments = findViewById(R.id.tabComments);

        tabPosts.setOnClickListener(v -> { showComments = false; render(); });
        tabComments.setOnClickListener(v -> { showComments = true; render(); });
    }

    // 상세 화면에서 댓글을 달거나 지우고 돌아오면 바로 반영되도록 매번 다시 불러온다
    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        styleTab(tabPosts, !showComments);
        styleTab(tabComments, showComments);
        tvEmpty.setText("불러오는 중…");
        tvEmpty.setVisibility(View.VISIBLE);

        if (showComments) {
            PostRepository.loadMyComments(comments -> {
                if (!showComments) return;
                recyclerView.setAdapter(new CommentAdapter(comments));
                tvEmpty.setText("내가 쓴 댓글이 없어요");
                tvEmpty.setVisibility(comments.isEmpty() ? View.VISIBLE : View.GONE);
            });
        } else {
            PostRepository.loadMyPosts(posts -> {
                if (showComments) return;
                recyclerView.setAdapter(new PostAdapter(posts, post -> openPost(post.getId())));
                tvEmpty.setText("내가 쓴 글이 없어요");
                tvEmpty.setVisibility(posts.isEmpty() ? View.VISIBLE : View.GONE);
            });
        }
    }

    private void styleTab(TextView tab, boolean active) {
        tab.setTextColor(ContextCompat.getColor(this, active ? R.color.navy_header : R.color.text_gray));
        tab.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
    }

    private void openPost(String postId) {
        Intent intent = new Intent(this, PostDetailActivity.class);
        intent.putExtra(PostDetailActivity.EXTRA_POST_ID, postId);
        startActivity(intent);
    }

    private class CommentAdapter extends RecyclerView.Adapter<CommentAdapter.VH> {
        private final List<Comment> list;
        CommentAdapter(List<Comment> list) { this.list = list; }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_my_comment, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Comment c = list.get(position);
            h.comment.setText(c.hidden ? "[관리자가 숨김] " + c.text : c.text);
            h.post.setText("[" + c.postCategory + "] " + c.postTitle);
            h.itemView.setOnClickListener(v -> openPost(c.postId));
        }

        @Override
        public int getItemCount() { return list.size(); }

        class VH extends RecyclerView.ViewHolder {
            final TextView comment, post;
            VH(@NonNull View v) {
                super(v);
                comment = v.findViewById(R.id.tvMyComment);
                post = v.findViewById(R.id.tvMyCommentPost);
            }
        }
    }
}
