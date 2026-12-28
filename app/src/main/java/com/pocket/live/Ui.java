package com.pocket.live;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 设计系统（对齐聚合音乐桌面版）：
 *  - 色板：墨黑底 #0A0A0F / 深 #07070B，表面 #13131B / #1B1B26，琥珀橙 #FF7A1A，金橙 #FFB347，
 *          象牙白 #F5F1EA，暖灰 #A39E96，暗暖灰 #6B6760，薄荷 #5FD4A0，警示 #FFB547，错误 #FF5D6C
 *  - 玻璃：GlassDrawable（面板/深色条/品牌色/实底）+ 发丝线
 *  - 动效：按压缩放（弹簧回弹 0.42）+ 按压高亮 + 入场淡入上移 + 页面切换淡入
 */
final class Ui {
    private Ui() {}

    static final int BG_DEEP = 0xFF07070B;
    static final int BG = 0xFF0A0A0F;
    static final int SURFACE = 0xFF13131B;
    static final int SURFACE_HIGH = 0xFF1B1B26;
    static final int LINE = 0x12FFFFFF;
    static final int LINE_STRONG = 0x26FFFFFF;
    static final int ACCENT = 0xFFFF7A1A;
    static final int ACCENT2 = 0xFFFFB347;
    static final int GOOD = 0xFF5FD4A0;
    static final int WARN = 0xFFFFB547;
    static final int BAD = 0xFFFF5D6C;
    static final int GOLD = 0xFFF6C768;
    static final int TEXT = 0xFFF5F1EA;
    static final int TEXT2 = 0xFFA39E96;
    static final int TEXT3 = 0xFF6B6760;
    static final int INK = 0xFF0A0A0F;

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static float dpf(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static int blend(int fg, int bg, float alpha) {
        float a = Math.max(0f, Math.min(1f, alpha));
        int r = Math.round(Color.red(fg) * a + Color.red(bg) * (1 - a));
        int g = Math.round(Color.green(fg) * a + Color.green(bg) * (1 - a));
        int b = Math.round(Color.blue(fg) * a + Color.blue(bg) * (1 - a));
        return Color.argb(255, r, g, b);
    }

    // ------------------------------------------------------------------
    // 玻璃背景
    // ------------------------------------------------------------------
    static void glassPanel(View v, float radiusDp) {
        GlassDrawable d = GlassDrawable.panel(v.getResources(), radiusDp);
        d.setStrokeWidth(dpf(v.getContext(), 1.2f));
        v.setBackground(d);
    }

    static void glassDark(View v, float radiusDp) {
        GlassDrawable d = GlassDrawable.dark(v.getResources(), radiusDp);
        d.setStrokeWidth(dpf(v.getContext(), 1.2f));
        v.setBackground(d);
    }

    static void glassTint(View v, float radiusDp, int brand) {
        GlassDrawable d = GlassDrawable.tint(v.getResources(), radiusDp, brand);
        d.setStrokeWidth(dpf(v.getContext(), 1.2f));
        v.setBackground(d);
    }

    static void glassSolid(View v, float radiusDp, int color) {
        GlassDrawable d = GlassDrawable.solid(v.getResources(), radiusDp, color);
        d.setStrokeWidth(dpf(v.getContext(), 1f));
        v.setBackground(d);
    }

    /** 发丝线（1dp 渐变白线） */
    static View hairline(Context c) {
        View v = new View(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x33FFFFFF, 0x00FFFFFF});
        v.setBackground(g);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.7f))));
        return v;
    }

    // ------------------------------------------------------------------
    // 动效
    // ------------------------------------------------------------------
    /** 按压缩放（弹簧回弹）+ 按压高亮；命中区域不随缩放变化 */
    static void press(View v) {
        press(v, 0.96f, true);
    }

    static void press(View v, float scaleDown, boolean glow) {
        v.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            long downT;
            boolean pressed;
            boolean moved;
            ObjectAnimator anim;

            @Override
            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getX(); downY = e.getY(); downT = System.currentTimeMillis();
                        pressed = true; moved = false;
                        view.animate().cancel();
                        view.animate().scaleX(scaleDown).scaleY(scaleDown)
                                .setDuration(90).setInterpolator(new DecelerateInterpolator()).start();
                        if (glow) view.setAlpha(0.82f);
                        return false;   // 交给 OnClickListener
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getX() - downX) > dp(view.getContext(), 10)
                                || Math.abs(e.getY() - downY) > dp(view.getContext(), 10)) {
                            moved = true;
                            release(view, glow);
                        }
                        return false;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        release(view, glow);
                        return false;
                }
                return false;
            }

            private void release(View view, boolean glow) {
                if (!pressed) return;
                pressed = false;
                view.animate().cancel();
                view.animate().scaleX(1f).scaleY(1f)
                        .setDuration(220).setInterpolator(new OvershootInterpolator(1.4f)).start();
                if (glow) view.setAlpha(1f);
            }
        });
    }

    /** 入场：淡入 + 上移 12dp（列表项/面板出现时调用） */
    static void enter(View v, long delayMs) {
        v.setAlpha(0f);
        v.setTranslationY(dpf(v.getContext(), 12));
        v.animate().alpha(1f).translationY(0f).setStartDelay(delayMs)
                .setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
    }

    /** 显隐：淡入/淡出 + 轻微位移 */
    static void fade(View v, boolean show, long durMs) {
        if (show) {
            if (v.getVisibility() != View.VISIBLE) {
                v.setAlpha(0f);
                v.setVisibility(View.VISIBLE);
            }
            v.animate().alpha(1f).setDuration(durMs).setInterpolator(new DecelerateInterpolator()).start();
        } else {
            if (v.getVisibility() != View.VISIBLE) return;
            v.animate().alpha(0f).setDuration(durMs).setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> {
                        if (v.getAlpha() < 0.05f) v.setVisibility(View.GONE);
                    }).start();
        }
    }

    // ------------------------------------------------------------------
    // 控件
    // ------------------------------------------------------------------
    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(c);
        tv.setText(s);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    /** 胶囊 chip：选中=品牌色玻璃，未选中=玻璃面板 */
    static TextView chip(Context c, String label, boolean on) {
        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextSize(12.5f);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(c, 13), dp(c, 6), dp(c, 13), dp(c, 6));
        tv.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tv.setTextColor(on ? 0xFF1A0D00 : 0xFFE8E4DC);
        if (on) glassTint(tv, 18, ACCENT);
        else glassPanel(tv, 18);
        press(tv, 0.94f, false);
        return tv;
    }

    static TextView chipSmall(Context c, String label, boolean on) {
        TextView tv = chip(c, label, on);
        tv.setTextSize(11.5f);
        tv.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        return tv;
    }

    /** 渐变主按钮（琥珀→金橙） */
    static TextView gradientButton(Context c, String label, boolean large) {
        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextSize(large ? 15f : 13f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(0xFF1A0D00);
        tv.setGravity(Gravity.CENTER);
        int px = dp(c, large ? 22 : 16), py = dp(c, large ? 11 : 8);
        tv.setPadding(px, py, px, py);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFFFF6A00, 0xFFFFB347});
        g.setCornerRadius(dpf(c, 22));
        tv.setBackground(g);
        press(tv, 0.95f, true);
        return tv;
    }

    /** 幽灵按钮（玻璃 + 描边） */
    static TextView ghostButton(Context c, String label) {
        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextSize(13f);
        tv.setTextColor(TEXT);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
        glassPanel(tv, 20);
        press(tv, 0.95f, true);
        return tv;
    }

    static ImageView icon(Context c, int res, int sizeDp, int color) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setColorFilter(color);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return iv;
    }

    /** 圆形玻璃图标按钮 */
    static ImageView roundIcon(Context c, int res, int sizeDp, int color) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setColorFilter(color);
        int s = dp(c, sizeDp);
        iv.setPadding(s / 5, s / 5, s / 5, s / 5);
        GlassDrawable d = GlassDrawable.panel(c.getResources(), sizeDp / 2f);
        d.setStrokeWidth(dpf(c, 1f));
        iv.setBackground(d);
        iv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        press(iv, 0.9f, false);
        return iv;
    }

    // ------------------------------------------------------------------
    // 对话框 / 提示
    // ------------------------------------------------------------------
    static AlertDialog dialog(Activity a, View content, String title) {
        AlertDialog d = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
                .setView(content)
                .create();
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(GlassDrawable.dark(a.getResources(), 24));
        }
        return d;
    }

    /** 底部弹出的玻璃面板容器（自定义 AlertDialog 用） */
    static LinearLayout sheetBox(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 12));
        return box;
    }

    static void styleEdit(android.widget.EditText e) {
        e.setTextColor(TEXT);
        e.setHintTextColor(TEXT3);
        e.setBackground(GlassDrawable.panel(e.getResources(), 14));
        e.setPadding(dp(e.getContext(), 14), dp(e.getContext(), 10), dp(e.getContext(), 14), dp(e.getContext(), 10));
    }

    static void styleCheck(android.widget.CheckBox cb) {
        cb.setTextColor(TEXT);
        cb.setTextSize(13f);
        cb.setButtonTintList(android.content.res.ColorStateList.valueOf(ACCENT));
    }

    static void toast(Activity a, String msg) {
        android.widget.Toast.makeText(a, msg, android.widget.Toast.LENGTH_SHORT).show();
    }

    static String ellipsize(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    static int dip(float v, Context c) {
        return dp(c, v);
    }

    static View spacer(Context c, int hDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, hDp)));
        return v;
    }

    static FrameLayout.LayoutParams lp(int w, int h, int gravity) {
        return new FrameLayout.LayoutParams(w, h, gravity);
    }

    static boolean isBlank(CharSequence s) { return TextUtils.isEmpty(s); }
}
