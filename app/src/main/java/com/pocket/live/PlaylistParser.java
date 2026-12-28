package com.pocket.live;

import java.util.ArrayList;
import java.util.List;

/** 解析 M3U / M3U8 与 TXT（"频道名,url"）两种订阅格式（纯 Java，可在桌面单测）. */
final class PlaylistParser {
    private PlaylistParser() {}

    static final class Playlist {
        String epgUrl = "";
        final List<Channel> channels = new ArrayList<>();
    }

    static List<Channel> parse(String text) {
        return parsePlaylist(text).channels;
    }

    static Playlist parsePlaylist(String text) {
        Playlist out = new Playlist();
        if (text == null) return out;
        String trimmed = text.trim();
        if (trimmed.startsWith("#EXTM3U") || trimmed.contains("#EXTINF")) {
            parseM3u(text, out);
        } else {
            parseTxt(text, out);
        }
        return out;
    }

    private static void parseM3u(String text, Playlist out) {
        String pendingName = null, pendingGroup = "", pendingLogo = "", pendingId = "";
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXTM3U")) {
                String epg = attr(line, "x-tvg-url");
                if (epg.isEmpty()) epg = attr(line, "url-tvg");
                if (!epg.isEmpty()) {
                    int comma = epg.indexOf(',');
                    out.epgUrl = (comma > 0 ? epg.substring(0, comma) : epg).trim();
                }
            } else if (line.startsWith("#EXTINF")) {
                int comma = line.lastIndexOf(',');
                pendingName = comma >= 0 ? line.substring(comma + 1).trim() : "未命名";
                pendingGroup = attr(line, "group-title");
                pendingLogo = attr(line, "tvg-logo");
                pendingId = attr(line, "tvg-id");
            } else if (line.startsWith("#")) {
                // 其它标签忽略
            } else if (line.startsWith("http://") || line.startsWith("https://") || line.startsWith("rtp://")) {
                if (pendingName != null) {
                    out.channels.add(new Channel(pendingId, pendingName, line, pendingGroup, pendingLogo));
                    pendingName = null;
                    pendingGroup = "";
                    pendingLogo = "";
                    pendingId = "";
                }
            }
        }
    }

    private static String attr(String line, String key) {
        String token = key + "=\"";
        int i = line.indexOf(token);
        if (i < 0) return "";
        int start = i + token.length();
        int end = line.indexOf('"', start);
        return end > start ? line.substring(start, end) : "";
    }

    private static void parseTxt(String text, Playlist out) {
        String group = "";
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.contains("#genre#")) {
                group = line.split(",")[0].trim();
                continue;
            }
            int comma = line.indexOf(',');
            if (comma <= 0) continue;
            String name = line.substring(0, comma).trim();
            String url = line.substring(comma + 1).trim();
            if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("rtp://")) {
                out.channels.add(new Channel("", name, url, group, ""));
            }
        }
    }
}
