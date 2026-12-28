package com.pocket.live;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * 液态玻璃面板背景（移植自聚合音乐 Glass.kt 的 glassSurface / darkGlass / tintGlass）：
 * 低不透明纵向渐变 + 左上折射光斑 + 右下品牌色微光 + 底部内阴影 + 细噪点 + 顶部高光描边。
 * 纯 Canvas 绘制，无额外依赖。
 */
final class GlassDrawable extends Drawable {
    static final int STYLE_PANEL = 0;   // 默认面板（白 0.12→0.035 渐变）
    static final int STYLE_DARK = 1;    // 深色玻璃条（黑 0.62 底 + 白高光）
    static final int STYLE_TINT = 2;    // 品牌色玻璃（强调按钮）
    static final int STYLE_SOLID = 3;   // 实底（不透明卡片）

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint noisePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();

    private float radius;          // px
    private final int style;
    private int brand = 0xFFFF7A1A;
    private int solidColor = 0xFF13131B;
    private boolean noise = true;
    private float strokeWidth = 1.2f;
    private boolean highlightLine = true;
    private boolean topGlow = true;
    private boolean bottomShadow = true;

    private static Bitmap noiseBitmap;

    private GlassDrawable(float radiusPx, int style) {
        this.radius = radiusPx;
        this.style = style;
    }

    static GlassDrawable panel(Resources res, float radiusDp) {
        return new GlassDrawable(dp(res, radiusDp), STYLE_PANEL);
    }

    static GlassDrawable dark(Resources res, float radiusDp) {
        return new GlassDrawable(dp(res, radiusDp), STYLE_DARK);
    }

    static GlassDrawable tint(Resources res, float radiusDp, int brandColor) {
        GlassDrawable d = new GlassDrawable(dp(res, radiusDp), STYLE_TINT);
        d.brand = brandColor;
        return d;
    }

    static GlassDrawable solid(Resources res, float radiusDp, int color) {
        GlassDrawable d = new GlassDrawable(dp(res, radiusDp), STYLE_SOLID);
        d.solidColor = color;
        d.noise = false;
        d.highlightLine = false;
        d.topGlow = false;
        d.bottomShadow = false;
        return d;
    }

    private static float dp(Resources res, float v) {
        return v * res.getDisplayMetrics().density;
    }

    GlassDrawable setBrand(int c) { this.brand = c; invalidateSelf(); return this; }
    GlassDrawable setSolidColor(int c) { this.solidColor = c; invalidateSelf(); return this; }
    GlassDrawable setRadiusPx(float r) { this.radius = r; invalidateSelf(); return this; }
    GlassDrawable setNoise(boolean b) { this.noise = b; invalidateSelf(); return this; }
    GlassDrawable setTopGlow(boolean b) { this.topGlow = b; invalidateSelf(); return this; }
    GlassDrawable setBottomShadow(boolean b) { this.bottomShadow = b; invalidateSelf(); return this; }
    GlassDrawable setHighlightLine(boolean b) { this.highlightLine = b; invalidateSelf(); return this; }
    GlassDrawable setStrokeWidth(float px) { this.strokeWidth = px; invalidateSelf(); return this; }

    private static Bitmap getNoise() {
        if (noiseBitmap != null) return noiseBitmap;
        int n = 64;
        int[] px = new int[n * n];
        long seed = 0x2545F491L;
        for (int i = 0; i < px.length; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            int v = (int) ((seed >>> 33) & 0xFF);
            px[i] = (v << 24) | 0xFFFFFF;
        }
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        b.setPixels(px, 0, n, 0, 0, n, n);
        noiseBitmap = b;
        return b;
    }

    private void buildPath() {
        path.reset();
        path.addRoundRect(rect, radius, radius, Path.Direction.CW);
    }

    @Override
    public void draw(Canvas c) {
        rect.set(getBounds());
        float w = rect.width(), h = rect.height();
        if (w <= 0 || h <= 0) return;
        buildPath();

        if (style == STYLE_SOLID) {
            paint.setShader(null);
            paint.setColor(solidColor);
        } else if (style == STYLE_PANEL) {
            paint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    new int[]{0x1FFFFFFF, 0x09FFFFFF}, null, Shader.TileMode.CLAMP));
        } else if (style == STYLE_DARK) {
            paint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    new int[]{0xE0222230, 0xE00E0E14}, null, Shader.TileMode.CLAMP));
        } else {
            int brandA = withAlpha(brand, 0.66f);
            int brandB = withAlpha(brand, 0.18f);
            paint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    new int[]{blend(brandA, 0xB30E0E14), blend(brandB, 0xC0141218), 0xCC141218}, null, Shader.TileMode.CLAMP));
        }
        c.save();
        c.clipPath(path);
        c.drawRect(rect, paint);

        if (style != STYLE_SOLID) {
            if (topGlow) {
                paint.setShader(new RadialGradient(rect.left, rect.top, Math.max(w * 0.42f, 1f),
                        new int[]{0x26FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
                c.drawRect(rect, paint);
            }
            if (style == STYLE_TINT || style == STYLE_DARK) {
                paint.setShader(new RadialGradient(rect.right, rect.bottom, Math.max(w * 0.38f, 1f),
                        new int[]{withAlpha(brand, style == STYLE_TINT ? 0.22f : 0.14f), withAlpha(brand, 0f)},
                        null, Shader.TileMode.CLAMP));
                c.drawRect(rect, paint);
            }
            if (bottomShadow) {
                float sh = Math.min(h * 0.35f, radius * 0.8f);
                paint.setShader(new LinearGradient(0, rect.bottom - sh, 0, rect.bottom,
                        new int[]{0x00000000, 0x29000000}, null, Shader.TileMode.CLAMP));
                c.drawRect(rect.left, rect.bottom - sh, rect.right, rect.bottom, paint);
            }
            if (noise) {
                if (noisePaint.getShader() == null) {
                    noisePaint.setShader(new BitmapShader(getNoise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                }
                noisePaint.setAlpha(9);
                c.drawRect(rect, noisePaint);
            }
            if (highlightLine) {
                float hl = Math.max(strokeWidth, 1.5f);
                paint.setShader(new LinearGradient(rect.left, 0, rect.left + w * 0.48f, 0,
                        new int[]{0x75FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
                c.drawRect(rect.left, rect.top, rect.left + w * 0.48f, rect.top + hl, paint);
            }
        }
        c.restore();

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(strokeWidth);
        if (style == STYLE_SOLID) {
            strokePaint.setShader(null);
            strokePaint.setColor(0x1FFFFFFF);
        } else {
            strokePaint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    new int[]{0x52FFFFFF, 0x14FFFFFF}, null, Shader.TileMode.CLAMP));
        }
        c.drawPath(path, strokePaint);
    }

    private static int withAlpha(int color, float a) {
        return (color & 0x00FFFFFF) | (Math.round(Math.max(0, Math.min(1, a)) * 255) << 24);
    }

    private static int blend(int src, int dst) {
        float sa = Color.alpha(src) / 255f, da = Color.alpha(dst) / 255f;
        float a = sa + da * (1 - sa);
        if (a <= 0) return 0;
        float r = (Color.red(src) * sa + Color.red(dst) * da * (1 - sa)) / a;
        float g = (Color.green(src) * sa + Color.green(dst) * da * (1 - sa)) / a;
        float b = (Color.blue(src) * sa + Color.blue(dst) * da * (1 - sa)) / a;
        return Color.argb(Math.round(a * 255), Math.round(r), Math.round(g), Math.round(b));
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
