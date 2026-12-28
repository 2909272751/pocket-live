package com.pocket.live;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * 保持视频原始宽高比的容器：按给定比例在自身范围内 fit-center（留黑边、不拉伸）。
 * 用于替代裸 SurfaceView 被父布局强行拉伸导致的画面变形。
 */
final class AspectFrameLayout extends FrameLayout {
    private float aspect = 16f / 9f;   // width / height

    AspectFrameLayout(Context c) {
        super(c);
    }

    void setAspectRatio(float w, float h) {
        if (w <= 0 || h <= 0) return;
        float a = w / h;
        if (Math.abs(a - aspect) < 0.001f) return;
        aspect = a;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        int mw = MeasureSpec.getMode(widthMeasureSpec);
        int mh = MeasureSpec.getMode(heightMeasureSpec);
        int childW, childH;
        if (mw == MeasureSpec.EXACTLY && mh == MeasureSpec.EXACTLY) {
            // 在给定区域内按比例 fit-center
            if (w / (float) h > aspect) {
                childH = h;
                childW = Math.round(h * aspect);
            } else {
                childW = w;
                childH = Math.round(w / aspect);
            }
        } else if (mw == MeasureSpec.EXACTLY) {
            childW = w;
            childH = Math.round(w / aspect);
        } else {
            childW = w;
            childH = h;
        }
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            ch.measure(MeasureSpec.makeMeasureSpec(childW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(childH, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int w = right - left, h = bottom - top;
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            int cw = ch.getMeasuredWidth(), chh = ch.getMeasuredHeight();
            int l = (w - cw) / 2, t = (h - chh) / 2;
            ch.layout(l, t, l + cw, t + chh);
        }
    }
}
