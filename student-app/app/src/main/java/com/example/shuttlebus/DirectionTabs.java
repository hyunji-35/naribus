package com.example.shuttlebus;

import android.app.Activity;
import android.graphics.Typeface;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

/**
 * ▶ 지도 화면 위쪽의 [왕십리역 | 한양여대] 알약 토글.
 *   "어느 정류장에서 셔틀을 기다리는지"를 고른다. (같은 셔틀 2대를 정류장 기준으로 다르게 보여줌)
 *   - 왕십리역: 왕십리역 셔틀 줄에서 학교로 가는 셔틀을 기다리는 사람용
 *   - 한양여대: 한양여대 정문 앞에서 왕십리역으로 가는 셔틀을 기다리는 사람용
 *
 *   (변경) 예전에는 누르면 다른 Activity로 바뀌었지만, 지금은 같은 화면에서 Listener 로 알려주기만 한다.
 */
public final class DirectionTabs {

    public interface Listener {
        /** @param schoolSelected true = 한양여대, false = 왕십리역 */
        void onStopSelected(boolean schoolSelected);
    }

    private DirectionTabs() {}

    public static void setup(Activity activity, boolean schoolSelected, Listener listener) {
        TextView tabWangsimni = activity.findViewById(R.id.tabWangsimni);
        TextView tabSchool = activity.findViewById(R.id.tabSchool);
        if (tabWangsimni == null || tabSchool == null) return;

        applyStyle(activity, tabWangsimni, !schoolSelected);
        applyStyle(activity, tabSchool, schoolSelected);

        tabWangsimni.setOnClickListener(v -> {
            applyStyle(activity, tabWangsimni, true);
            applyStyle(activity, tabSchool, false);
            listener.onStopSelected(false);
        });
        tabSchool.setOnClickListener(v -> {
            applyStyle(activity, tabWangsimni, false);
            applyStyle(activity, tabSchool, true);
            listener.onStopSelected(true);
        });
    }

    private static void applyStyle(Activity activity, TextView tab, boolean selected) {
        if (selected) {
            tab.setBackgroundResource(R.drawable.bg_direction_selected);
            tab.setTextColor(ContextCompat.getColor(activity, R.color.navy_header));
            tab.setTypeface(null, Typeface.BOLD);
        } else {
            tab.setBackgroundResource(0);
            tab.setTextColor(ContextCompat.getColor(activity, R.color.white));
            tab.setTypeface(null, Typeface.NORMAL);
        }
    }
}
