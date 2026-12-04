package com.example.shuttlebus;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.example.shuttlebus.data.QueueRepository;

/**
 * ▶ 혼잡도 투표 3안: "노선 정류장 선택"
 *
 *   연파랑 → 연보라 → 연핑크 노선 위에 정류장 3개(여유 / 보통 / 혼잡)가 있고,
 *   하나를 누르면 그 정류장에 지도 핀(버스)이 스르륵 이동해서 꽂힌다.
 *   정류장 아래에 "여유 / 거의 없어요" 처럼 글자 2줄.
 */
public class QueueStopSelector extends View {

    public interface OnLevelPickListener {
        void onPick(int level);
    }

    private static final String[] SUBS = {"거의 없어요", "조금 있어요", "줄이 길어요"};

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path pinPath = new Path();
    private final RectF tmp = new RectF();

    private Integer selected;          // 고른 단계 (null = 아직 안 고름)
    private float pinX = -1;           // 핀의 현재 x (애니메이션 중간값)
    private float pinAlpha = 0f;
    private ValueAnimator animator;
    private OnLevelPickListener listener;

    public QueueStopSelector(Context context) {
        this(context, null);
    }

    public QueueStopSelector(Context context, AttributeSet attrs) {
        super(context, attrs);
        float d = getResources().getDisplayMetrics().density;
        float sp = getResources().getDisplayMetrics().scaledDensity;
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(6 * d);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(3 * d);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(14 * sp);
        subPaint.setTextAlign(Paint.Align.CENTER);
        subPaint.setTextSize(11 * sp);
        subPaint.setColor(Color.parseColor("#8A86A8"));

        // 지도 핀 모양 (단위: dp 비슷한 크기, 끝 = (0, 22))
        pinPath.moveTo(0, 22);
        pinPath.cubicTo(-6, 14, -18, 6, -18, -6);
        pinPath.arcTo(new RectF(-18, -24, 18, 12), 180, 180, false);
        pinPath.cubicTo(18, 6, 6, 14, 0, 22);
        pinPath.close();

        setClickable(true);
    }

    public void setOnLevelPickListener(OnLevelPickListener l) {
        listener = l;
    }

    /** 고른 단계 표시 (투표 결과를 받아 왔을 때 / 눌렀을 때). 핀이 그 정류장으로 이동 */
    public void setSelectedLevel(Integer level) {
        if (level == null) {
            selected = null;
            pinAlpha = 0f;
            invalidate();
            return;
        }
        if (selected != null && selected.equals(level) && pinAlpha >= 1f) return;
        float from = pinX >= 0 && pinAlpha > 0 ? pinX : stopX(level);
        selected = level;
        float to = stopX(level);
        if (animator != null) animator.cancel();
        if (getWidth() == 0) {
            pinX = -1;
            pinAlpha = 1f;
            invalidate();
            return;
        }
        final float startAlpha = pinAlpha;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(320);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            pinX = from + (to - from) * t;
            pinAlpha = startAlpha + (1f - startAlpha) * t;
            invalidate();
        });
        animator.start();
    }

    // ───────────────────────── 위치 계산 ─────────────────────────

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private float sideInset() {
        return dp(40);
    }

    private float stopX(int level) {
        float left = getPaddingLeft() + sideInset();
        float right = getWidth() - getPaddingRight() - sideInset();
        return left + (right - left) * level / 2f;
    }

    private float lineY() {
        return getPaddingTop() + dp(52);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int h = (int) (getPaddingTop() + getPaddingBottom() + dp(104));
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), widthMeasureSpec), resolveSize(h, heightMeasureSpec));
    }

    // ───────────────────────── 그리기 ─────────────────────────

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float y = lineY();
        float x0 = stopX(0), x2 = stopX(2);

        // 1) 노선: 연파랑 → 연보라 → 연핑크 (앱 테마 그라데이션)
        linePaint.setShader(new LinearGradient(x0, y, x2, y,
                new int[]{Color.parseColor("#9CC9F5"), Color.parseColor("#C9BDF7"), Color.parseColor("#F2A7C8")},
                null, Shader.TileMode.CLAMP));
        canvas.drawLine(x0, y, x2, y, linePaint);

        // 2) 정류장 3개 + 글자
        for (int lv = 0; lv < 3; lv++) {
            float x = stopX(lv);
            boolean on = selected != null && selected == lv;
            float r = dp(on ? 10 : 8.5f);
            fillPaint.setColor(on ? QueueRepository.strongColor(lv) : Color.WHITE);
            canvas.drawCircle(x, y, r, fillPaint);
            strokePaint.setColor(on ? Color.WHITE : QueueRepository.strongColor(lv));
            canvas.drawCircle(x, y, r - strokePaint.getStrokeWidth() / 2f, strokePaint);

            labelPaint.setColor(QueueRepository.textColor(lv));
            labelPaint.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            canvas.drawText(on ? QueueRepository.label(lv) + " ✓" : QueueRepository.label(lv), x, y + dp(34), labelPaint);
            canvas.drawText(SUBS[lv], x, y + dp(50), subPaint);
        }

        // 3) 지도 핀 (고른 정류장 위)
        if (selected != null && pinAlpha > 0f) {
            float px = pinX >= 0 ? pinX : stopX(selected);
            int color = QueueRepository.strongColor(selected);
            int alpha = Math.round(255 * pinAlpha);
            canvas.save();
            float k = dp(0.85f);
            canvas.translate(px, y - dp(8) - 22 * k); // 핀 끝이 정류장 원 바로 위에 닿게
            canvas.scale(k, k);
            fillPaint.setColor(color);
            fillPaint.setAlpha(alpha);
            canvas.drawPath(pinPath, fillPaint);
            fillPaint.setColor(Color.WHITE);
            fillPaint.setAlpha(alpha);
            canvas.drawCircle(0, -6, 12.5f, fillPaint);
            fillPaint.setColor(color);
            fillPaint.setAlpha(alpha);
            tmp.set(-7, -13, 7, -1);
            canvas.drawRoundRect(tmp, 3, 3, fillPaint);
            fillPaint.setColor(Color.WHITE);
            fillPaint.setAlpha(alpha);
            tmp.set(-5, -11, 5, -6.5f);
            canvas.drawRoundRect(tmp, 1, 1, fillPaint);
            fillPaint.setColor(color);
            fillPaint.setAlpha(alpha);
            canvas.drawCircle(-3.5f, 0, 1.8f, fillPaint);
            canvas.drawCircle(3.5f, 0, 1.8f, fillPaint);
            canvas.restore();
            fillPaint.setAlpha(255);
        }
    }

    // ───────────────────────── 터치 ─────────────────────────

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) return true;
        if (e.getAction() == MotionEvent.ACTION_UP) {
            // 가장 가까운 정류장 고르기
            int best = 0;
            float bestDist = Float.MAX_VALUE;
            for (int lv = 0; lv < 3; lv++) {
                float dist = Math.abs(e.getX() - stopX(lv));
                if (dist < bestDist) {
                    bestDist = dist;
                    best = lv;
                }
            }
            performClick();
            if (listener != null) listener.onPick(best);
            return true;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (animator != null) animator.cancel();
    }
}
