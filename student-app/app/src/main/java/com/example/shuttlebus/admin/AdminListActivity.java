package com.example.shuttlebus.admin;

import android.content.res.ColorStateList;
import android.graphics.Color;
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

import com.example.shuttlebus.R;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

/**
 * ▶ 관리자 목록 화면(activity_admin_list.xml)의 공통 부모.
 *   하위 화면은 setupTabs / setupAction 으로 필요한 부분만 켜고, showRows 로 목록을 채운다.
 */
public abstract class AdminListActivity extends AdminBaseActivity {

    public interface TabListener {
        void onTab(int index);
    }

    private final RowAdapter adapter = new RowAdapter();
    private TextView tvEmpty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_list);
        RecyclerView list = findViewById(R.id.adminList);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        tvEmpty = findViewById(R.id.adminEmpty);
    }

    /** 목록 채우기 (비어 있으면 emptyText 표시) */
    protected void showRows(List<AdminRow> rows, String emptyText) {
        adapter.submit(rows);
        tvEmpty.setText(emptyText);
        tvEmpty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** 위쪽 2칸 탭 켜기 */
    protected void setupTabs(String first, String second, TabListener listener) {
        View tabs = findViewById(R.id.adminTabs);
        TextView t1 = findViewById(R.id.adminTab1);
        TextView t2 = findViewById(R.id.adminTab2);
        tabs.setVisibility(View.VISIBLE);
        t1.setText(first);
        t2.setText(second);
        t1.setOnClickListener(v -> { styleTabs(t1, t2, 0); listener.onTab(0); });
        t2.setOnClickListener(v -> { styleTabs(t1, t2, 1); listener.onTab(1); });
        styleTabs(t1, t2, 0);
    }

    private void styleTabs(TextView t1, TextView t2, int selected) {
        TextView[] tabs = {t1, t2};
        for (int i = 0; i < tabs.length; i++) {
            boolean on = i == selected;
            tabs[i].setBackgroundResource(on ? R.drawable.bg_admin_tab_selected : 0);
            tabs[i].setTextColor(ContextCompat.getColor(this, on ? R.color.home_title : R.color.home_muted));
            tabs[i].setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    /** 위쪽 큰 버튼 켜기 */
    protected void setupAction(String text, Runnable onClick) {
        MaterialButton button = findViewById(R.id.adminAction);
        button.setText(text);
        button.setVisibility(View.VISIBLE);
        button.setOnClickListener(v -> onClick.run());
    }

    // ───────────────────────── 목록 어댑터 ─────────────────────────

    private class RowAdapter extends RecyclerView.Adapter<RowAdapter.VH> {
        private final List<AdminRow> rows = new ArrayList<>();

        void submit(List<AdminRow> newRows) {
            rows.clear();
            rows.addAll(newRows);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_admin_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            AdminRow row = rows.get(position);
            h.title.setText(row.title);
            setOrHide(h.subtitle, row.subtitle);
            setOrHide(h.meta, row.meta);
            if (row.badge == null || row.badge.isEmpty() || row.badgeStyle == AdminRow.BADGE_NONE) {
                h.badge.setVisibility(View.GONE);
            } else {
                int[] c = badgeColors(row.badgeStyle);
                h.badge.setText(row.badge);
                h.badge.setBackgroundTintList(ColorStateList.valueOf(c[0]));
                h.badge.setTextColor(c[1]);
                h.badge.setVisibility(View.VISIBLE);
            }
            h.itemView.setOnClickListener(v -> {
                if (row.onClick != null) row.onClick.run();
            });
        }

        private void setOrHide(TextView tv, String text) {
            if (text == null || text.isEmpty()) {
                tv.setVisibility(View.GONE);
            } else {
                tv.setText(text);
                tv.setVisibility(View.VISIBLE);
            }
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final TextView title, subtitle, meta, badge;

            VH(@NonNull View v) {
                super(v);
                title = v.findViewById(R.id.adminRowTitle);
                subtitle = v.findViewById(R.id.adminRowSubtitle);
                meta = v.findViewById(R.id.adminRowMeta);
                badge = v.findViewById(R.id.adminRowBadge);
            }
        }
    }

    /** 배지 색: {배경, 글자} */
    static int[] badgeColors(int style) {
        switch (style) {
            case AdminRow.BADGE_DANGER:
                return new int[]{Color.parseColor("#FCEBEB"), Color.parseColor("#A32D2D")};
            case AdminRow.BADGE_WARN:
                return new int[]{Color.parseColor("#FAEEDA"), Color.parseColor("#854F0B")};
            case AdminRow.BADGE_OK:
                return new int[]{Color.parseColor("#E1F5EE"), Color.parseColor("#0F6E56")};
            case AdminRow.BADGE_NEUTRAL:
                return new int[]{Color.parseColor("#F1EFE8"), Color.parseColor("#5F5E5A")};
            default:
                return new int[]{Color.parseColor("#EEEDFE"), Color.parseColor("#3C3489")};
        }
    }
}
