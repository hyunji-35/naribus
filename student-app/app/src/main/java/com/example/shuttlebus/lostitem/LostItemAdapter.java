package com.example.shuttlebus.lostitem;

import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.shuttlebus.R;

import java.util.ArrayList;
import java.util.List;

public class LostItemAdapter extends RecyclerView.Adapter<LostItemAdapter.LostItemViewHolder> {

    public interface OnItemClickListener {
        void onItemClick(LostItem item);
    }

    private final List<LostItem> itemList = new ArrayList<>();
    private final OnItemClickListener listener;

    public LostItemAdapter(List<LostItem> items, OnItemClickListener listener) {
        if (items != null) itemList.addAll(items);
        this.listener = listener;
    }

    /** Firestore에서 새 목록이 오면 통째로 교체 */
    public void submit(List<LostItem> items) {
        itemList.clear();
        itemList.addAll(items);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public LostItemViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.lost_item, parent, false);
        return new LostItemViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull LostItemViewHolder holder, int position) {
        LostItem item = itemList.get(position);

        holder.itemTitle.setText(item.isHidden() ? "[숨김] " + item.getTitle() : item.getTitle());
        holder.itemBus.setText(item.getShuttleBus());
        // 등록일 옆에 관리 상태 표시 (보관 중 / 주인 찾음 / 폐기)
        holder.itemDate.setText(item.getPostedDate() + " · " + item.getStatus());

        Bitmap photo = PhotoCodec.decode(item.getId(), item.getPhoto());
        if (photo != null) {
            holder.itemPhoto.setImageBitmap(photo);
        } else {
            holder.itemPhoto.setImageDrawable(null);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onItemClick(item);
        });
    }

    @Override
    public int getItemCount() {
        return itemList.size();
    }

    static class LostItemViewHolder extends RecyclerView.ViewHolder {
        ImageView itemPhoto;
        TextView itemTitle, itemBus, itemDate;

        LostItemViewHolder(@NonNull View itemView) {
            super(itemView);
            itemPhoto = itemView.findViewById(R.id.itemPhoto);
            itemTitle = itemView.findViewById(R.id.itemTitle);
            itemBus = itemView.findViewById(R.id.itemBus);
            itemDate = itemView.findViewById(R.id.itemDate);
        }
    }
}
