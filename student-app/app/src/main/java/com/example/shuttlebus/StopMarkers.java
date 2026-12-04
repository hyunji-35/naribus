package com.example.shuttlebus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.DisplayMetrics;
import android.util.TypedValue;

import com.kakao.vectormap.KakaoMap;
import com.kakao.vectormap.LatLng;
import com.kakao.vectormap.label.Label;
import com.kakao.vectormap.label.LabelOptions;
import com.kakao.vectormap.label.LabelStyle;
import com.kakao.vectormap.label.LabelStyles;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ▶ 지도 위 정류장 마커 (왕십리역 / 한양여대).
 *
 *   노선(보라 선 + 흰 테두리)과 어울리도록
 *   - 정류장 점: 흰 테두리 → 보라 링 → 흰 속 (지하철 노선도의 역 표시 느낌)
 *   - 이름표: 점 아래 알약 모양
 *   위쪽 [왕십리역 | 한양여대] 토글에서 고른 정류장은 점이 조금 커지고 이름표가 보라색으로 강조된다.
 *
 *   ※ 카카오맵 API는 이 프로젝트에서 이미 쓰고 있는 것만 사용 (LabelStyle.from(Bitmap), addLabel, changeStyles)
 */
public class StopMarkers {

    private static final int PURPLE = Color.parseColor("#7D4FE3");      // 노선색과 같은 보라
    private static final int NAME_DARK = Color.parseColor("#3C3489");   // 기본 이름표 글자 (진한 남보라)
    private static final int PILL_STROKE = Color.parseColor("#E4DEFA"); // 기본 이름표 테두리 (연보라)
    private static final int SHADOW = Color.parseColor("#33000000");    // 은은한 그림자

    private final Context context;
    private final KakaoMap kakaoMap;
    private final DisplayMetrics metrics;

    private final Map<String, String> names = new LinkedHashMap<>();     // key → 정류장 이름
    private final Map<String, Label> labels = new HashMap<>();           // key → 지도 라벨
    private final Map<String, LabelStyles> styleCache = new HashMap<>(); // "이름_선택여부" → 스타일

    public StopMarkers(Context context, KakaoMap kakaoMap) {
        this.context = context;
        this.kakaoMap = kakaoMap;
        this.metrics = context.getResources().getDisplayMetrics();
    }

    /** 정류장 하나 추가 (처음엔 선택 안 된 모양) */
    public void add(String key, String name, LatLng position) {
        names.put(key, name);
        Label label = kakaoMap.getLabelManager().getLayer()
                .addLabel(LabelOptions.from(position).setStyles(stylesFor(name, false)));
        labels.put(key, label);
    }

    /** 토글에서 고른 정류장만 강조 */
    public void setSelected(String selectedKey) {
        for (Map.Entry<String, Label> entry : labels.entrySet()) {
            boolean selected = entry.getKey().equals(selectedKey);
            entry.getValue().changeStyles(stylesFor(names.get(entry.getKey()), selected));
        }
    }

    // ───────────────────────── 그림 만들기 ─────────────────────────

    private LabelStyles stylesFor(String name, boolean selected) {
        String cacheKey = name + "_" + selected;
        LabelStyles cached = styleCache.get(cacheKey);
        if (cached != null) return cached;

        Icon icon = draw(name, selected);
        LabelStyles styles = kakaoMap.getLabelManager().addLabelStyles(LabelStyles.from(
                LabelStyle.from(icon.bitmap).setAnchorPoint(0.5f, icon.anchorY)));
        styleCache.put(cacheKey, styles);
        return styles;
    }

    private static class Icon {
        final Bitmap bitmap;
        final float anchorY; // 정류장 점의 중심이 실제 좌표에 오도록

        Icon(Bitmap bitmap, float anchorY) {
            this.bitmap = bitmap;
            this.anchorY = anchorY;
        }
    }

    /**
     *   (●)      ← 흰 테두리 + 보라 링 + 흰 속
     * [왕십리역]  ← 이름표 (선택: 보라 바탕 + 흰 글씨 / 기본: 흰 바탕 + 연보라 테두리 + 남보라 글씨)
     */
    private Icon draw(String name, boolean selected) {
        // (변경) 지도를 덜 가리도록 전체 크기를 줄임
        float outer = dp(selected ? 8 : 7);       // 흰 테두리 포함 바깥 반지름
        float ring = dp(selected ? 6.5f : 5.5f);  // 보라 링 반지름
        float inner = dp(selected ? 2.8f : 2.4f); // 흰 속 반지름
        float gap = dp(3);
        float padH = dp(7);
        float padV = dp(selected ? 3.5f : 3);
        float shadowR = dp(2);
        float margin = shadowR + dp(2);

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, selected ? 11 : 10, metrics));
        text.setFakeBoldText(true);
        text.setColor(selected ? Color.WHITE : NAME_DARK);
        Paint.FontMetrics fm = text.getFontMetrics();
        float textW = text.measureText(name);
        float textH = fm.descent - fm.ascent;

        float pillW = textW + padH * 2;
        float pillH = textH + padV * 2;
        int width = (int) Math.ceil(Math.max(pillW, outer * 2) + margin * 2);
        int height = (int) Math.ceil(outer * 2 + gap + pillH + margin * 2);

        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        float cx = width / 2f;
        float cy = margin + outer;

        // 정류장 점
        Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
        white.setColor(Color.WHITE);
        white.setShadowLayer(shadowR, 0, dp(1), SHADOW);
        canvas.drawCircle(cx, cy, outer, white);
        white.clearShadowLayer();
        Paint purple = new Paint(Paint.ANTI_ALIAS_FLAG);
        purple.setColor(PURPLE);
        canvas.drawCircle(cx, cy, ring, purple);
        canvas.drawCircle(cx, cy, inner, white);

        // 이름표
        float top = cy + outer + gap;
        RectF pill = new RectF(cx - pillW / 2f, top, cx + pillW / 2f, top + pillH);
        float r = pillH / 2f;
        Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        pillPaint.setColor(selected ? PURPLE : Color.WHITE);
        pillPaint.setShadowLayer(shadowR, 0, dp(1), SHADOW);
        canvas.drawRoundRect(pill, r, r, pillPaint);
        if (!selected) {
            Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dp(1));
            stroke.setColor(PILL_STROKE);
            canvas.drawRoundRect(pill, r, r, stroke);
        }
        canvas.drawText(name, cx - textW / 2f, top + padV - fm.ascent, text);

        return new Icon(bmp, cy / height);
    }

    private float dp(float value) {
        return value * metrics.density;
    }
}
