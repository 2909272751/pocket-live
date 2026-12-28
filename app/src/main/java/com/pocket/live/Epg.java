package com.pocket.live;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 轻量 EPG 解析（XMLTV 格式：programme channel/start/stop + title），纯 Java 可在桌面单测. */
final class Epg {
    static final class Program {
        final long start;   // epoch millis
        final long stop;
        final String title;

        Program(long start, long stop, String title) {
            this.start = start;
            this.stop = stop;
            this.title = title;
        }
    }

    private static final Pattern PROG = Pattern.compile(
            "<programme\\s+channel=\"([^\"]+)\"\\s+start=\"([^\"]+)\"\\s+stop=\"([^\"]+)\"[^>]*>(.*?)</programme>",
            Pattern.DOTALL);
    private static final Pattern TITLE = Pattern.compile("<title[^>]*>(.*?)</title>", Pattern.DOTALL);

    private final Map<String, List<Program>> map = new HashMap<>();

    static Epg parse(String xml) {
        Epg epg = new Epg();
        if (xml == null) return epg;
        Matcher m = PROG.matcher(xml);
        while (m.find()) {
            String ch = m.group(1);
            long start = parseTime(m.group(2));
            long stop = parseTime(m.group(3));
            if (start <= 0 || stop <= start) continue;
            String title = "";
            Matcher tm = TITLE.matcher(m.group(4));
            if (tm.find()) title = unescape(tm.group(1)).trim();
            List<Program> list = epg.map.get(ch);
            if (list == null) {
                list = new ArrayList<>();
                epg.map.put(ch, list);
            }
            list.add(new Program(start, stop, title));
        }
        return epg;
    }

    /** 当前正在播出的节目；key 可为 tvg-id 或频道名. */
    Program current(String key, long nowMs) {
        if (key == null || key.isEmpty()) return null;
        List<Program> list = map.get(key);
        if (list == null) return null;
        for (Program p : list) {
            if (p.start <= nowMs && nowMs < p.stop) return p;
        }
        return null;
    }

    /** 下一个节目. */
    Program next(String key, long nowMs) {
        if (key == null || key.isEmpty()) return null;
        List<Program> list = map.get(key);
        if (list == null) return null;
        for (Program p : list) {
            if (p.start > nowMs) return p;
        }
        return null;
    }

    /** 某频道当天（now 所在自然日附近）的节目列表，按开始时间排序. */
    List<Program> programs(String key, long nowMs) {
        List<Program> out = new ArrayList<>();
        if (key == null || key.isEmpty()) return out;
        List<Program> list = map.get(key);
        if (list == null) return out;
        long dayStart = nowMs - 6 * 3600_000L;          // 含凌晨 6 点前的前一天节目
        long dayEnd = nowMs + 24 * 3600_000L;
        for (Program p : list) {
            if (p.stop > dayStart && p.start < dayEnd) out.add(p);
        }
        out.sort((a, b) -> Long.compare(a.start, b.start));
        return out;
    }

    static long parseTime(String s) {
        if (s == null) return -1;
        String t = s.trim();
        // "20261226002345 +0800"
        String[] parts = t.split("\\s+");
        if (parts.length < 2 || parts[0].length() < 14) return -1;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US);
            Date d = f.parse(parts[0].substring(0, 14) + " " + parts[1]);
            return d == null ? -1 : d.getTime();
        } catch (Exception e) {
            return -1;
        }
    }

    private static String unescape(String s) {
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'");
    }
}
