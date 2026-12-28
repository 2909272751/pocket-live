package com.pocket.live;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 频道网格适配器（玻璃卡片风格，对齐聚合音乐）：
 * 两列圆角玻璃卡片：左上角播放中指示条 + 频道名 + 分组；收藏 ★ 金色；置顶频道排前；
 * 入场逐项淡入上移（最多前 10 项，避免长列表掉帧）。
 */
final class ChannelAdapter extends BaseAdapter {
    interface OnPick {
        void onPick(int index);
    }

    interface OnLongPress {
        void onLongPress(int index, View anchor);
    }

    private final List<Channel> items = new ArrayList<>();
    private final OnPick onPick;
    private OnLongPress onLongPress;
    private final int density;
    private final Set<String> favKeys = new HashSet<>();
    private int playing = -1;
    private String lastPlayedKey = "";
    private String emptyHint = "";
    private boolean animateIn = true;

    // 频道卡片配色（低饱和深色玻璃底 + 品牌色微光，对齐聚合音乐暗色体系）
    private static final int[] TINTS = {
            0xFFFF7A1A, 0xFF3FCB95, 0xFF6E9BFF, 0xFFB47CFF, 0xFFFF6B8B, 0xFF4FC3F7
    };

    ChannelAdapter(OnPick onPick, int density) {
        this.onPick = onPick;
        this.density = density;
    }

    void setOnLongPress(OnLongPress l) { this.onLongPress = l; }

    void setItems(List<Channel> list) {
        items.clear();
        items.addAll(list);
        animateIn = true;
        notifyDataSetChanged();
    }

    void setPlaying(int index) {
        playing = index;
        notifyDataSetChanged();
    }

    /** 首页标记上次播放的频道（未播放时淡琥珀描边提示） */
    void setLastPlayed(String key) {
        lastPlayedKey = key == null ? "" : key;
        notifyDataSetChanged();
    }

    void setFavs(Set<String> keys) {
        favKeys.clear();
        if (keys != null) favKeys.addAll(keys);
        notifyDataSetChanged();
    }

    void setEmptyHint(String hint) {
        emptyHint = hint == null ? "" : hint;
        notifyDataSetChanged();
    }

    @Override public int getCount() { return items.isEmpty() && !emptyHint.isEmpty() ? 1 : items.size(); }
    @Override public Object getItem(int position) { return items.isEmpty() ? null : items.get(position); }
    @Override public long getItemId(int position) { return position; }
    @Override public boolean areAllItemsEnabled() { return !items.isEmpty(); }
    @Override public boolean isEnabled(int position) { return !items.isEmpty(); }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Context ctx = parent.getContext();
        if (items.isEmpty()) {
            LinearLayout empty = new LinearLayout(ctx);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 44), Ui.dp(ctx, 8), Ui.dp(ctx, 8));
            TextView icon = new TextView(ctx);
            icon.setText("📺");
            icon.setTextSize(30);
            icon.setAlpha(0.5f);
            icon.setGravity(Gravity.CENTER);
            empty.addView(icon);
            TextView hint = new TextView(ctx);
            hint.setText(emptyHint);
            hint.setTextColor(Ui.TEXT2);
            hint.setTextSize(14);
            hint.setGravity(Gravity.CENTER);
            hint.setLineSpacing(Ui.dpf(ctx, 4), 1f);
            hint.setPadding(0, Ui.dp(ctx, 10), 0, 0);
            empty.addView(hint);
            return empty;
        }
        Card card;
        if (convertView instanceof Card) {
            card = (Card) convertView;
        } else {
            card = new Card(ctx);
            card.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 70)));
        }
        Channel c = items.get(position);
        boolean isPlaying = position == playing;
        boolean lastPlayed = !lastPlayedKey.isEmpty() && lastPlayedKey.equals(keyOf(c));
        boolean fav = favKeys.contains(keyOf(c));
        int tint = TINTS[Math.abs(keyOf(c).hashCode()) % TINTS.length];
        card.bind(c, isPlaying, lastPlayed, fav, tint);
        card.setTag(position);
        card.setOnClickListener(v -> {
            Object tag = v.getTag();
            if (tag instanceof Integer) onPick.onPick((Integer) tag);
        });
        card.setOnLongClickListener(v -> {
            if (onLongPress != null && v.getTag() instanceof Integer) {
                onLongPress.onLongPress((Integer) v.getTag(), v);
                return true;
            }
            return false;
        });
        if (animateIn && position < 10) {
            Ui.enter(card, position * 22L);
        } else {
            card.setAlpha(1f);
            card.setTranslationY(0f);
        }
        return card;
    }

    static String keyOf(Channel c) {
        return (c.id.isEmpty() ? c.name : c.id) + "|" + c.name;
    }

    /** 玻璃频道卡片 */
    static final class Card extends FrameLayout {
        final TextView name;
        final TextView sub;
        final TextView star;
        final View playBar;

        Card(Context ctx) {
            super(ctx);
            setPadding(0, 0, 0, 0);
            GlassDrawable bg = GlassDrawable.panel(ctx.getResources(), 18);
            bg.setStrokeWidth(Ui.dpf(ctx, 1.2f));
            setBackground(bg);
            setClickable(true);
            setFocusable(true);
            Ui.press(this, 0.96f, true);

            LinearLayout inner = new LinearLayout(ctx);
            inner.setOrientation(LinearLayout.VERTICAL);
            inner.setGravity(Gravity.CENTER);
            inner.setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 10), Ui.dp(ctx, 8), Ui.dp(ctx, 10));
            addView(inner, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            name = new TextView(ctx);
            name.setGravity(Gravity.CENTER);
            name.setTextSize(14.5f);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setShadowLayer(Ui.dpf(ctx, 4), 0, 1, 0x99000000);
            inner.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            sub = new TextView(ctx);
            sub.setGravity(Gravity.CENTER);
            sub.setTextSize(10.5f);
            sub.setMaxLines(1);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            inner.addView(sub, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            star = new TextView(ctx);
            star.setText("★");
            star.setTextSize(11);
            star.setTextColor(Ui.GOLD);
            star.setGravity(Gravity.TOP | Gravity.END);
            star.setPadding(0, Ui.dp(ctx, 5), Ui.dp(ctx, 8), 0);
            addView(star, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            playBar = new View(ctx);
            playBar.setBackgroundColor(Ui.ACCENT);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(Ui.dp(ctx, 26), Ui.dp(ctx, 3), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            blp.topMargin = Ui.dp(ctx, 4);
            addView(playBar, blp);
        }

        void bind(Channel c, boolean isPlaying, boolean lastPlayed, boolean fav, int tint) {
            name.setText(c.name);
            name.setTextColor(isPlaying ? 0xFFFFE0C2 : Ui.TEXT);
            sub.setText(shortGroup(c.group));
            sub.setTextColor(isPlaying ? 0xFFFFC88A : Ui.TEXT2);
            star.setVisibility(fav ? View.VISIBLE : View.INVISIBLE);
            playBar.setVisibility(isPlaying ? View.VISIBLE : View.INVISIBLE);
            if (isPlaying) {
                GlassDrawable t = GlassDrawable.tint(getResources(), 18, Ui.ACCENT);
                t.setStrokeWidth(Ui.dpf(getContext(), 1.4f));
                setBackground(t);
            } else {
                GlassDrawable p = GlassDrawable.panel(getResources(), 18);
                p.setBrand(lastPlayed ? Ui.ACCENT : tint);
                p.setStrokeWidth(Ui.dpf(getContext(), lastPlayed ? 1.6f : 1.2f));
                setBackground(p);
            }
        }
    }

    private static String shortGroup(String g) {
        String s = g.replaceAll("[\\p{So}\\p{Cn}\\uFE0F]", "").trim();
        return s;
    }
}
