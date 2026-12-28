package com.pocket.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 统一偏好存储：多订阅、画质档、隐藏频道、频道置顶、设备直连、历史等。 */
final class Prefs {
    static final String FILE = "pocket_live";
    static final String KEY_URL = "subscribe_url";
    static final String KEY_URLS = "subscribe_urls";
    static final String KEY_QUALITY = "quality_tier";     // auto / hd / shd / fhd
    static final String KEY_LAST_ID = "last_id";
    static final String KEY_LAST_INDEX = "last_index";
    static final String KEY_FAV = "favs_v2";
    static final String KEY_FAV_LEGACY = "favs";
    static final String KEY_HIDDEN = "hidden_channels";
    static final String KEY_PINNED = "pinned_channels";
    static final String KEY_HISTORY = "play_history";
    static final String KEY_SEARCH_HISTORY = "search_history";
    static final String KEY_DEVICE_BK = "device_bk";
    static final String KEY_DEVICE_BK_MIGRATED = "device_bk_migrated_v231";
    static final String KEY_CACHE_M3U = "cache_m3u";
    static final String KEY_CACHE_EPG = "cache_epg";
    static final String KEY_CACHE_AT = "cache_at";
    static final String KEY_CACHE_URL = "cache_url";
    static final String KEY_EPG_URL = "epg_url";
    static final String KEY_PIP = "pip_enabled";
    static final String KEY_LAST_UPDATE_CHECK = "last_update_check";

    /** 默认订阅为空：由用户在「订阅」里填写自己的 M3U/TXT 地址；仓库不内置任何个人地址。 */
    static final String DEFAULT_URL = "";
    static final String DEFAULT_URL_EXT = "";

    private Prefs() {}

    static SharedPreferences get(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** 订阅列表：第一个为当前生效；旧版只有 subscribe_url 时自动迁移成单元素列表。 */
    static List<String> urls(SharedPreferences p) {
        Set<String> set = p.getStringSet(KEY_URLS, null);
        List<String> out = new ArrayList<>();
        if (set != null) out.addAll(set);
        if (out.isEmpty()) {
            String cur = p.getString(KEY_URL, "");
            if (cur != null && !cur.isEmpty()) out.add(cur);
        }
        return out;
    }

    static void saveUrls(SharedPreferences p, List<String> urls) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String u : urls) {
            u = u == null ? "" : u.trim();
            if (!u.isEmpty()) set.add(u);
        }
        p.edit().putStringSet(KEY_URLS, set)
                .putString(KEY_URL, set.isEmpty() ? "" : set.iterator().next())
                .apply();
    }

    static Set<String> set(SharedPreferences p, String key) {
        try {
            Set<String> s = p.getStringSet(key, null);
            return s == null ? new LinkedHashSet<>() : new LinkedHashSet<>(s);
        } catch (ClassCastException e) {
            // 旧版本把同一 key 存成了字符串（如 favs），忽略并按空集处理
            return new LinkedHashSet<>();
        }
    }

    static void saveSet(SharedPreferences p, String key, Set<String> values) {
        p.edit().putStringSet(key, new LinkedHashSet<>(values)).apply();
    }

    static List<String> list(SharedPreferences p, String key) {
        List<String> out = new ArrayList<>();
        String raw = p.getString(key, "");
        if (raw != null) for (String l : raw.split("\n")) if (!l.trim().isEmpty()) out.add(l.trim());
        return out;
    }

    static void saveList(SharedPreferences p, String key, List<String> values) {
        StringBuilder sb = new StringBuilder();
        for (String v : values) sb.append(v).append('\n');
        p.edit().putString(key, sb.toString()).apply();
    }
}
