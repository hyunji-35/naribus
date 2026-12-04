package com.example.shuttlebus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;

import com.kakao.vectormap.KakaoMap;
import com.kakao.vectormap.label.Label;
import com.kakao.vectormap.label.LabelStyle;
import com.kakao.vectormap.label.LabelStyles;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ▶ 지도 위 실시간 셔틀 아이콘 (동그란 보라 버스 아이콘).
 *
 *   - 아이콘은 회전하지 않고 항상 똑바로 서서 위치만 이동한다.
 *   - 버스마다 "이번 버스 / 다음 버스" 역할을 받아서 아이콘 위에 말풍선을 붙인다.
 *       말풍선: 연한 회색 바탕 (지도 글자가 비쳐 보이지 않게 불투명)
 *       이번 버스: 보라 글씨 "이번 · 3분" + 원래 크기 + 바깥 테두리 깜빡임
 *       다음 버스: 진회색 글씨 "다음 · 11분" + 같은 크기 (흐리게 하지 않음, 깜빡이지 않음)
 *       운행 중이 아닌 버스: 말풍선 없이 작고 흐리게
 *   - 이 역할은 지도 화면 아래 "실시간 도착 정보"의 이번 버스 / 다음 버스와 같은 순서다.
 */
public class BusMarkerStyler {

    public static final int ROLE_NONE = 0;
    public static final int ROLE_FIRST = 1;   // 이번 버스
    public static final int ROLE_SECOND = 2;  // 다음 버스

    /** 이번 버스 바깥 테두리 진하기 (1 = 원래대로, 0 = 사라짐) → 약 1초에 한 번 깜빡 */
    private static final float[] PULSE_ALPHAS = {1f, 0.8f, 0.55f, 0.3f, 0.1f, 0f, 0.1f, 0.3f, 0.55f, 0.8f};
    private static final long PULSE_STEP_MS = 100L;
    /** 아이콘 반지름 중 흰 테두리 바깥 끝까지의 비율 (그 바깥이 깜빡이는 부분) */
    private static final float CORE_RADIUS_RATIO = 83.5f / 218f;
    /** 다음 버스 / 운행 중이 아닌 버스 크기와 진하기 */
    private static final float SECOND_SCALE = 1f;   // 다음 버스도 이번 버스와 같은 크기
    private static final int SECOND_ALPHA = 255;   // 다음 버스도 흐리게 하지 않음

    private static final int PURPLE = Color.parseColor("#6A3FD6");
    private static final int MUTED = Color.parseColor("#4A4570");
    private static final int BORDER = Color.parseColor("#DCD9E6");   // 말풍선 테두리 (연한 회색)
    private static final int BUBBLE = Color.parseColor("#F2F1F6");   // 말풍선 바탕 (연한 회색)

    private final Context context;
    private final KakaoMap kakaoMap;
    private final int widthDp;
    private final float density;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private Bitmap base;                                                   // 원본 아이콘 (widthDp 크기)
    private final Map<String, List<LabelStyles>> styleCache = new HashMap<>(); // "역할|글자" → 프레임들
    private final Map<String, Label> labels = new HashMap<>();
    private final Map<String, Integer> roles = new HashMap<>();
    private final Map<String, String> texts = new HashMap<>();
    private int pulseFrame = 0;
    private boolean pulseRunning = false;

    private final Runnable pulseTick = new Runnable() {
        @Override
        public void run() {
            pulseFrame = (pulseFrame + 1) % PULSE_ALPHAS.length;
            for (Map.Entry<String, Label> e : labels.entrySet()) {
                Integer role = roles.get(e.getKey());
                if (role == null || role != ROLE_FIRST) continue;   // 깜빡이는 건 이번 버스만
                e.getValue().changeStyles(framesFor(e.getKey()).get(pulseFrame));
            }
            handler.postDelayed(this, PULSE_STEP_MS);
        }
    };

    public BusMarkerStyler(Context context, KakaoMap kakaoMap, int widthDp) {
        this.context = context;
        this.kakaoMap = kakaoMap;
        this.widthDp = widthDp;
        this.density = context.getResources().getDisplayMetrics().density;
    }

    /** 예전 코드 호환용 (4번째 값은 쓰지 않음: 아이콘은 항상 회전하지 않는다) */
    public BusMarkerStyler(Context context, KakaoMap kakaoMap, int widthDp, boolean upright) {
        this(context, kakaoMap, widthDp);
    }

    // ───────────────────────── 지도 화면에서 부르는 것 ─────────────────────────

    /** 마커를 처음 만들 때 쓸 모양 (아직 역할을 모르면 말풍선 없이 작게) */
    public LabelStyles initialStyles(String busId, int drawableRes, double headingDeg) {
        if (!roles.containsKey(busId)) roles.put(busId, ROLE_NONE);
        return framesFor(busId).get(0);
    }

    /** 위치가 바뀔 때마다 호출 (회전은 하지 않고, 마커를 등록해 둔다) */
    public void rotate(String busId, Label label, int drawableRes, double headingDeg) {
        if (label == null) return;
        boolean isNew = labels.get(busId) != label;
        labels.put(busId, label);
        if (!roles.containsKey(busId)) roles.put(busId, ROLE_NONE);
        if (isNew) label.changeStyles(currentFrame(busId));
        startPulse();
    }

    /**
     * 이번 / 다음 버스 역할과 말풍선 글자 바꾸기 (실시간 도착 정보를 다시 계산할 때마다 호출)
     * @param text 말풍선 안 시간 글자 (예: "3분", "곧 도착"). ROLE_NONE 이면 무시
     */
    public void setRole(String busId, int role, String text) {
        Integer oldRole = roles.get(busId);
        String oldText = texts.get(busId);
        String newText = role == ROLE_NONE ? null : text;
        if (oldRole != null && oldRole == role && (newText == null ? oldText == null : newText.equals(oldText))) return;
        roles.put(busId, role);
        texts.put(busId, newText);
        Label label = labels.get(busId);
        if (label != null) label.changeStyles(currentFrame(busId));
    }

    /** Activity onDestroy에서 호출 */
    public void release() {
        handler.removeCallbacksAndMessages(null);
        pulseRunning = false;
        labels.clear();
    }

    // ───────────────────────── 내부 ─────────────────────────

    private void startPulse() {
        if (pulseRunning) return;
        pulseRunning = true;
        handler.postDelayed(pulseTick, PULSE_STEP_MS);
    }

    private LabelStyles currentFrame(String busId) {
        List<LabelStyles> frames = framesFor(busId);
        return frames.get(frames.size() > 1 ? pulseFrame % frames.size() : 0);
    }

    /** 이 버스의 지금 역할·글자에 맞는 프레임들 (이번 버스는 깜빡임 10장, 나머지는 1장) */
    private List<LabelStyles> framesFor(String busId) {
        Integer r = roles.get(busId);
        int role = r == null ? ROLE_NONE : r;
        String text = texts.get(busId);
        String key = role + "|" + text;
        List<LabelStyles> cached = styleCache.get(key);
        if (cached != null) return cached;

        List<LabelStyles> frames = new ArrayList<>();
        if (role == ROLE_FIRST) {
            for (float a : PULSE_ALPHAS) frames.add(toStyles(render(role, text, a)));
        } else {
            frames.add(toStyles(render(role, text, 1f)));
        }
        styleCache.put(key, frames);
        return frames;
    }

    private static class Rendered {
        Bitmap bitmap;
        float anchorY;   // 아이콘 가운데가 버스 위치에 오도록
    }

    private LabelStyles toStyles(Rendered r) {
        return kakaoMap.getLabelManager().addLabelStyles(
                LabelStyles.from(LabelStyle.from(r.bitmap).setAnchorPoint(0.5f, r.anchorY)));
    }

    private Bitmap base() {
        if (base == null) base = MapIconUtils.bitmapFromImage(context, R.drawable.ic_bus_marker_live, widthDp);
        return base;
    }

    private float dp(float v) {
        return v * density;
    }

    /** 말풍선 꼬리 (아래를 향한 삼각형). topY 에서 시작해 tipInset 만큼 덜 내려간다 */
    private Path tailShape(float cx, float topY, float half, float tipInset) {
        Path p = new Path();
        p.moveTo(cx - half, topY - dp(2));
        p.lineTo(cx + half, topY - dp(2));
        p.lineTo(cx, topY + half - tipInset);
        p.close();
        return p;
    }

    /** 말풍선 + 아이콘을 한 장의 그림으로 그린다 */
    private Rendered render(int role, String text, float haloAlpha) {
        Bitmap icon = base();
        float scale = role == ROLE_FIRST ? 1f : SECOND_SCALE;
        int iconW = Math.round(icon.getWidth() * scale);
        int iconH = Math.round(icon.getHeight() * scale);

        // 말풍선 크기
        String label = null;
        if (role == ROLE_FIRST) label = "이번 · " + text;
        else if (role == ROLE_SECOND) label = "다음 · " + text;
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setTextSize(dp(12));
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        float bubbleW = 0, bubbleH = 0, tail = 0, gap = 0;
        if (label != null) {
            bubbleW = textPaint.measureText(label) + dp(16);
            bubbleH = dp(22);
            tail = dp(5);
            gap = dp(2);
        }
        int w = (int) Math.ceil(Math.max(iconW, bubbleW) + dp(2));
        float top = bubbleH + tail + gap;
        int h = (int) Math.ceil(top + iconH);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        int alpha = role == ROLE_FIRST ? 255 : SECOND_ALPHA;

        // 1) 말풍선
        if (label != null) {
            float left = (w - bubbleW) / 2f;
            RectF rect = new RectF(left, 0, left + bubbleW, bubbleH);
            // 테두리 색으로 말풍선+꼬리 모양을 먼저 칠하고, 1dp 안쪽을 바탕색으로 덮는다 (꼬리 이음새에 선이 안 생기게)
            float b = dp(1);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(BORDER);
            canvas.drawRoundRect(rect, bubbleH / 2f, bubbleH / 2f, paint);
            canvas.drawPath(tailShape(w / 2f, bubbleH, tail + b, 0), paint);
            paint.setColor(BUBBLE);
            RectF inner = new RectF(rect.left + b, rect.top + b, rect.right - b, rect.bottom - b);
            canvas.drawRoundRect(inner, bubbleH / 2f - b, bubbleH / 2f - b, paint);
            canvas.drawPath(tailShape(w / 2f, bubbleH, tail, 0), paint);
            textPaint.setColor(role == ROLE_FIRST ? PURPLE : MUTED);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseline = bubbleH / 2f - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(label, left + dp(8), baseline, textPaint);
        }

        // 2) 아이콘 (바깥 테두리만 haloAlpha 만큼, 가운데는 그대로)
        float iconLeft = (w - iconW) / 2f;
        Matrix m = new Matrix();
        m.postScale(scale, scale);
        m.postTranslate(iconLeft, top);
        Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        halo.setAlpha(Math.round(alpha * haloAlpha));
        canvas.drawBitmap(icon, m, halo);
        BitmapShader shader = new BitmapShader(icon, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(m);
        Paint core = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        core.setShader(shader);
        core.setAlpha(alpha);
        canvas.drawCircle(iconLeft + iconW / 2f, top + iconH / 2f, iconW * CORE_RADIUS_RATIO, core);

        Rendered r = new Rendered();
        r.bitmap = out;
        r.anchorY = (top + iconH / 2f) / h;
        return r;
    }
}
