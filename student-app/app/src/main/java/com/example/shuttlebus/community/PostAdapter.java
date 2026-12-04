package com.example.shuttlebus.community;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.shuttlebus.R;

import java.util.ArrayList;
import java.util.List;

public class PostAdapter extends RecyclerView.Adapter<PostAdapter.PostViewHolder> {

    public interface OnPostClickListener {
        void onPostClick(Post post);
    }

    private final List<Post> postList = new ArrayList<>();
    private final OnPostClickListener listener;

    public PostAdapter(List<Post> posts, OnPostClickListener listener) {
        if (posts != null) postList.addAll(posts);
        this.listener = listener;
    }

    /** Firestore에서 새 목록이 오면 통째로 교체 */
    public void submit(List<Post> posts) {
        postList.clear();
        postList.addAll(posts);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public PostViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.community_item_post, parent, false);
        return new PostViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull PostViewHolder holder, int position) {
        Post post = postList.get(position);

        // 1. 태그 안에는 [운영], [정보], [자유]만 출력
        holder.tvCategoryTag.setText("[" + post.getCategory() + "]");

        // 2. 제목 (관리자가 상단 고정한 글은 📌 표시)
        holder.tvTitle.setText(post.isPinned() ? "📌 " + post.getTitle() : post.getTitle());
        holder.tvContent.setText(post.getContent());

        // 3. 메타 정보 및 댓글/좋아요
        holder.tvMeta.setText(post.getAuthorName() + " · " + post.getTimeAgo() + " | 조회 " + post.getViewCount());
        holder.tvComment.setText("💬 " + post.getCommentCount());
        holder.tvLike.setText((post.isLiked() ? "❤️" : "🤍") + " " + post.getLikeCount());

        // 좋아요 클릭 → Firestore 반영 (목록은 실시간 구독으로 자동 갱신)
        holder.tvLike.setOnClickListener(v -> PostRepository.toggleLike(post));

        // 게시글 전체 클릭
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onPostClick(post);
        });
    }

    @Override
    public int getItemCount() {
        return postList.size();
    }

    static class PostViewHolder extends RecyclerView.ViewHolder {
        TextView tvCategoryTag, tvTitle, tvContent, tvMeta, tvComment, tvLike;

        public PostViewHolder(@NonNull View itemView) {
            super(itemView);
            tvCategoryTag = itemView.findViewById(R.id.tvCategoryTag);
            tvTitle = itemView.findViewById(R.id.tvTitle);
            tvContent = itemView.findViewById(R.id.tvContent);
            tvMeta = itemView.findViewById(R.id.tvMeta);
            tvComment = itemView.findViewById(R.id.tvComment);
            tvLike = itemView.findViewById(R.id.tvLike);
        }
    }
}
