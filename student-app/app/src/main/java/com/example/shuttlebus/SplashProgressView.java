package com.example.shuttlebus;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * ▶ 시작 화면 하단의 "동그라미 진행 바" (●─●─○─○).
 *
 *   start() 를 부르면 왼쪽 동그라미부터 선을 따라 하나씩 보라색으로 채워지고,
 *   마지막 동그라미까지 다 채워지면 onDone 을 호출한다 (→ 다음 화면으로 이동).
 */
public class SplashProgressView extends View {

    private static final int DOTS = 4;
    private static final int FILLED = Color.parseColor("#5A4FB3");   // 버스 몸통과 같은 보라
    private static final int EMPTY_LINE = Color.parseColor("#E6E4F0");
    private static final int EMPTY_STROKE = Color.parseColor("#DCD9EC");

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** 0 = 첫 동그라미만 채움, 3 = 네 개 모두 채움 */
    private float progress = 0f;
    private ValueAnimator animator;

    public SplashProgressView(Context context) {
        this(context, null);
    }

    public SplashProgressView(Context context, AttributeSet attrs) {
        super(context, attrs);
        linePaint.setStrokeWidth(dp(3));
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dp(2));
        strokePaint.setColor(EMPTY_STROKE);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    /**
     * 채우기 시작
     * @param durationMs 첫 동그라미 → 마지막 동그라미까지 걸리는 시간
     * @param onDone     다 채워졌을 때 실행할 일
     */
    public void start(long startDelayMs, long durationMs, Runnable onDone) {
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(0f, DOTS - 1);
        animator.setStartDelay(startDelayMs);
        animator.setDuration(durationMs);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (!cancelled && onDone != null) onDone.run();
            }
        });
        animator.start();
    }

    public void cancel() {
        if (animator != null) animator.cancel();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = (int) dp(170) + getPaddingLeft() + getPaddingRight();
        int h = (int) dp(20) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec));
    }

    private float dotX(int i) {
        float left = getPaddingLeft() + dp(9);
        float right = getWidth() - getPaddingRight() - dp(9);
        return left + (right - left) * i / (DOTS - 1);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cy = getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom()) / 2f;

        // 1) 동그라미 사이 선: 회색 바탕 + 지나온 만큼 보라
        for (int i = 0; i < DOTS - 1; i++) {
            float x1 = dotX(i), x2 = dotX(i + 1);
            linePaint.setColor(EMPTY_LINE);
            canvas.drawLine(x1, cy, x2, cy, linePaint);
            float f = Math.max(0f, Math.min(1f, progress - i));
            if (f > 0f) {
                linePaint.setColor(FILLED);
                canvas.drawLine(x1, cy, x1 + (x2 - x1) * f, cy, linePaint);
            }
        }

        // 2) 동그라미: 채워지면 보라 원이 톡 커지고, 아직이면 흰 원 + 회색 테두리
        for (int i = 0; i < DOTS; i++) {
            float x = dotX(i);
            if (progress >= i) {
                float t = i == 0 ? 1f : Math.min(1f, (progress - i) / 0.18f); // 채워지는 순간 짧게 커짐
                float r = dp(5.5f) + (dp(8) - dp(5.5f)) * t;
                if (t >= 1f) r = dp(7.5f);
                dotPaint.setColor(FILLED);
                canvas.drawCircle(x, cy, r, dotPaint);
            } else {
                dotPaint.setColor(Color.WHITE);
                canvas.drawCircle(x, cy, dp(5.5f), dotPaint);
                canvas.drawCircle(x, cy, dp(5.5f) - strokePaint.getStrokeWidth() / 2f, strokePaint);
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        cancel();
    }
}
