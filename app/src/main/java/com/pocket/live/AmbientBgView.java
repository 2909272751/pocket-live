package com.pocket.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * 环境背景（移植自聚合音乐 AmbientBackground / EnvBackdrop）：
 * 墨黑底 + 顶部一束克制的琥珀暖光 + 底部暖金回光 + 静态胶片颗粒。
 * 静态绘制一次（不跑动画、不耗电），仅在尺寸变化时重建渐变。
 */
final class AmbientBgView extends View {
    static final int BG_DEEP = 0xFF07070B;
    static final int BG = 0xFF0A0A0F;
    static final int ACCENT = 0xFFFF7A1A;
    static final int ACCENT2 = 0xFFFFB347;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int tint = ACCENT;
    private float intensity = 1f;
    private boolean built = false;

    AmbientBgView(Context c) {
        super(c);
    }

    void setTint(int color, float intensity) {
        this.tint = color;
        this.intensity = intensity;
        built = false;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        built = false;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (!built) {
            // 底色：墨黑纵向渐变
            paint.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xFF0B0B12, BG, BG_DEEP}, null, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            // 顶部暖光
            float r1 = w * 1.15f;
            paint.setShader(new RadialGradient(w * 0.86f, -h * 0.04f, r1,
                    new int[]{withA(tint, 0.24f * intensity), withA(tint, 0.06f * intensity), 0x00000000},
                    null, Shader.TileMode.CLAMP));
            c.drawCircle(w * 0.86f, -h * 0.04f, r1, paint);
            // 底部暖金回光
            float r2 = w * 0.85f;
            paint.setShader(new RadialGradient(w * 0.08f, h * 0.96f, r2,
                    new int[]{withA(0xFFFF9A3C, 0.07f * intensity), 0x00000000}, null, Shader.TileMode.CLAMP));
            c.drawCircle(w * 0.08f, h * 0.96f, r2, paint);
            built = true;
        }
        // 静态胶片颗粒（每次绘制，代价很小）
        paint.setShader(null);
        long seed = 11L;
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < 70; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float rx = ((seed >>> 33) & 0xFFFF) / 65535f;
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float ry = ((seed >>> 33) & 0xFFFF) / 65535f;
            paint.setColor((0xFFFFFF) | ((int) (5 + (i % 4) * 2) << 24));
            c.drawCircle(rx * w, ry * h, (0.7f + (i % 3) * 0.35f) * d, paint);
        }
    }

    private static int withA(int color, float a) {
        return (color & 0xFFFFFF) | (Math.round(Math.max(0, Math.min(1, a)) * 255) << 24);
    }
}
