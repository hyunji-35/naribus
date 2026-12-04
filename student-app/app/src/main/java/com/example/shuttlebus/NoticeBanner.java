package com.example.shuttlebus;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.example.shuttlebus.data.Notice;
import com.example.shuttlebus.data.NoticeRepository;
import com.example.shuttlebus.data.Session;

import java.util.List;

/**
 * ▶ 홈 / 지도 화면 위쪽의 운행 공지 배너.
 *   관리자가 올린 공지 중 지금 유효한 최신 공지를 보여주고, 누르면 전체 내용을 팝업으로 보여준다.
 *   화면(Activity)이 켜져 있는 동안에만 공지를 듣고, 꺼지면 알아서 정리된다.
 */
public class NoticeBanner implements DefaultLifecycleObserver, NoticeRepository.Listener {

    private final AppCompatActivity activity;
    private final View banner;
    private final TextView tvType, tvText;
    private final ImageView chevron;
    private Notice shown;

    private NoticeBanner(AppCompatActivity activity, View banner) {
        this.activity = activity;
        this.banner = banner;
        this.tvType = banner.findViewById(R.id.noticeBannerType);
        this.tvText = banner.findViewById(R.id.noticeBannerText);
        this.chevron = banner.findViewById(R.id.noticeBannerChevron);
        banner.setOnClickListener(v -> showDetail());
    }

    /** 화면에 배너 연결 (onCreate에서 한 줄로 호출) */
    public static void attach(AppCompatActivity activity, int bannerViewId) {
        View banner = activity.findViewById(bannerViewId);
        if (banner == null) return;
        NoticeBanner nb = new NoticeBanner(activity, banner);
        NoticeRepository.start();
        activity.getLifecycle().addObserver(nb);
    }

    @Override
    public void onStart(@NonNull LifecycleOwner owner) {
        NoticeRepository.addListener(this);
    }

    @Override
    public void onStop(@NonNull LifecycleOwner owner) {
        NoticeRepository.removeListener(this);
    }

    @Override
    public void onNoticesChanged(List<Notice> all) {
        shown = NoticeRepository.latestShowing(all);
        if (shown == null) {
            banner.setVisibility(View.GONE);
            return;
        }
        int[] colors = colorsFor(shown.type); // {배경, 진한 색}
        banner.setBackgroundTintList(ColorStateList.valueOf(colors[0]));
        tvType.setBackgroundTintList(ColorStateList.valueOf(colors[1]));
        tvType.setText(shown.type);
        tvText.setText(shown.title);
        tvText.setTextColor(colors[1]);
        ImageViewCompat.setImageTintList(chevron, ColorStateList.valueOf(colors[1]));
        banner.setVisibility(View.VISIBLE);
    }

    private void showDetail() {
        if (shown == null) return;
        String message = (shown.body.isEmpty() ? "" : shown.body + "\n\n")
                + "게시 " + Session.dateTime(shown.createdAt) + "\n"
                + "표시 종료 " + Session.dateTime(shown.endAt);
        new AlertDialog.Builder(activity)
                .setTitle("[" + shown.type + "] " + shown.title)
                .setMessage(message)
                .setPositiveButton("확인", null)
                .show();
    }

    /** 공지 종류별 색: {배경색, 글자/알약 색} */
    static int[] colorsFor(String type) {
        switch (type) {
            case "운행 중단":
                return new int[]{Color.parseColor("#FCEBEB"), Color.parseColor("#A32D2D")};
            case "운행 지연":
                return new int[]{Color.parseColor("#FAEEDA"), Color.parseColor("#854F0B")};
            case "시간 변경":
                return new int[]{Color.parseColor("#EEEDFE"), Color.parseColor("#534AB7")};
            default:
                return new int[]{Color.parseColor("#F3F0FD"), Color.parseColor("#5B4FA8")};
        }
    }
}
