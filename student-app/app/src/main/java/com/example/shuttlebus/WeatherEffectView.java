package com.example.shuttlebus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * ▶ 홈 화면 메인 카드 뒤쪽에 깔리는 날씨 효과 (글자보다 뒤에 그려져서 읽는 데 방해되지 않음).
 *   - SNOW   : 눈송이가 좌우로 흔들리며 천천히 내림
 *   - RAIN   : 빗줄기가 살짝 기울어져 빠르게 내림
 *   - LEAVES : 가을 낙엽이 빙글빙글 돌며 떨어짐
 *   - NONE   : 아무것도 그리지 않음
 *
 *   start() / stop() 으로 움직임을 켜고 끈다 (화면이 안 보일 때는 꺼서 배터리 절약).
 */
public class WeatherEffectView extends View {

    public enum Effect { NONE, SNOW, RAIN, LEAVES }

    private static final int[] LEAF_COLORS = {
            Color.parseColor("#E8A23A"), Color.parseColor("#D9682B"),
            Color.parseColor("#C2452D"), Color.parseColor("#E7C15A")};

    /** 떨어지는 알갱이 하나 */
    private static class Particle {
        float x, y, speed, size, phase, sway, rotation, spin;
        int color;
    }

    private final List<Particle> particles = new ArrayList<>();
    private final Random random = new Random();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path leafPath = new Path();
    private final float density;

    private Effect effect = Effect.NONE;
    private boolean running = false;
    private long lastFrame = 0L;

    public WeatherEffectView(Context context) {
        this(context, null);
    }

    public WeatherEffectView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
    }

    public void setEffect(Effect newEffect) {
        if (effect == newEffect) return;
        effect = newEffect;
        particles.clear();
        if (getWidth() > 0) spawnAll();
        invalidate();
    }

    public void start() {
        running = true;
        lastFrame = 0L;
        postInvalidateOnAnimation();
    }

    public void stop() {
        running = false;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        particles.clear();
        spawnAll();
    }

    private int countFor(Effect e) {
        switch (e) {
            case RAIN: return 55;
            case SNOW: return 40;
            case LEAVES: return 12;
            default: return 0;
        }
    }

    private void spawnAll() {
        int n = countFor(effect);
        for (int i = 0; i < n; i++) {
            Particle p = new Particle();
            reset(p, true);
            particles.add(p);
        }
    }

    /** 알갱이를 맨 위(처음엔 아무 높이)에서 다시 시작 */
    private void reset(Particle p, boolean anywhere) {
        float w = Math.max(1, getWidth());
        float h = Math.max(1, getHeight());
        p.x = random.nextFloat() * w;
        p.phase = random.nextFloat() * 6.28f;
        p.rotation = random.nextFloat() * 360f;
        switch (effect) {
            case RAIN:
                p.size = dp(10 + random.nextFloat() * 9);       // 빗줄기 길이
                p.speed = dp(520 + random.nextFloat() * 320);   // 초당 이동 거리
                p.sway = 0;
                break;
            case SNOW:
                p.size = dp(1.6f + random.nextFloat() * 2.2f);  // 눈송이 반지름
                p.speed = dp(22 + random.nextFloat() * 38);
                p.sway = dp(6 + random.nextFloat() * 10);
                break;
            case LEAVES:
                p.size = dp(7 + random.nextFloat() * 6);        // 낙엽 크기
                p.speed = dp(30 + random.nextFloat() * 40);
                p.sway = dp(14 + random.nextFloat() * 18);
                p.spin = (random.nextBoolean() ? 1 : -1) * (40 + random.nextFloat() * 90);
                p.color = LEAF_COLORS[random.nextInt(LEAF_COLORS.length)];
                break;
            default:
                break;
        }
        p.y = anywhere ? random.nextFloat() * h : -p.size * 2;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (effect == Effect.NONE || particles.isEmpty()) return;

        long now = System.nanoTime();
        float dt = lastFrame == 0L ? 0f : Math.min(0.05f, (now - lastFrame) / 1_000_000_000f);
        lastFrame = now;
        float h = getHeight();

        for (Particle p : particles) {
            if (running) {
                p.y += p.speed * dt;
                p.phase += dt * (effect == Effect.LEAVES ? 1.6f : 1.1f);
                p.rotation += p.spin * dt;
                if (effect == Effect.RAIN) p.x += p.speed * 0.18f * dt; // 살짝 비스듬히
                if (p.y - p.size > h || p.x > getWidth() + p.size) reset(p, false);
            }
            float x = p.x + (float) Math.sin(p.phase) * p.sway;
            switch (effect) {
                case RAIN:
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setStrokeWidth(dp(1.4f));
                    paint.setColor(Color.argb(95, 110, 140, 210));
                    canvas.drawLine(x, p.y, x - p.size * 0.18f, p.y - p.size, paint);
                    break;
                case SNOW:
                    // 흰 카드 위에서도 보이도록 아주 옅은 파란빛 눈송이
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.argb(170, 178, 196, 236));
                    canvas.drawCircle(x, p.y, p.size, paint);
                    break;
                case LEAVES:
                    drawLeaf(canvas, x, p.y, p.size, p.rotation, p.color);
                    break;
                default:
                    break;
            }
        }
        if (running) postInvalidateOnAnimation();
    }

    /** 나뭇잎 모양: 양쪽이 볼록한 잎 + 가운데 잎맥 */
    private void drawLeaf(Canvas canvas, float cx, float cy, float size, float rotation, int color) {
        canvas.save();
        canvas.rotate(rotation, cx, cy);
        leafPath.reset();
        leafPath.moveTo(cx, cy - size);
        leafPath.quadTo(cx + size * 0.75f, cy, cx, cy + size);
        leafPath.quadTo(cx - size * 0.75f, cy, cx, cy - size);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(150, Color.red(color), Color.green(color), Color.blue(color)));
        canvas.drawPath(leafPath, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(0.8f));
        paint.setColor(Color.argb(120, 120, 60, 20));
        canvas.drawLine(cx, cy - size * 0.85f, cx, cy + size * 1.15f, paint);
        canvas.restore();
    }

    private float dp(float v) {
        return v * density;
    }
}
