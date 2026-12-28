package com.pocket.live;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 一次播放会话内的 BK 票据/分片状态（设备端直连央视 CDN）。
 * 票据 URL 是一次性令牌：每次刷新播放列表都可能 403，此时自动换新 cKey 重新取票。
 */
final class BkSession {
    final String slug;
    final boolean fhd;
    private BkClient.Ticket ticket;
    private String baseUrl = "";
    private int hostIndex = 0;

    BkSession(String slug, boolean fhd) {
        this.slug = slug;
        this.fhd = fhd;
    }

    /** 取（必要时换票重试）明文播放列表；返回 playlist 文本。 */
    synchronized String refreshPlaylist() throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                if (ticket == null) ticket = BkClient.ticket(slug, fhd);
                if (ticket.urls.isEmpty()) { ticket = null; continue; }
                String base = ticket.urls.get(Math.abs(hostIndex) % ticket.urls.size());
                String text = BkClient.playlist(base, 6000);
                List<String> segs = BkClient.segments(base, text);
                if (segs.isEmpty()) throw new IOException("BK 播放列表为空");
                baseUrl = base;
                return text;
            } catch (IOException e) {
                last = e;
                ticket = null;
                hostIndex++;
            } catch (Exception e) {
                last = new IOException(e);
                ticket = null;
                hostIndex++;
            }
        }
        throw last != null ? last : new IOException("BK 取流失败");
    }

    /** 相对分片 → 绝对地址。 */
    synchronized String resolveSegment(String segmentUrl) throws IOException {
        if (segmentUrl.startsWith("http://") || segmentUrl.startsWith("https://")) return segmentUrl;
        if (baseUrl.isEmpty()) throw new IOException("BK 无基地址");
        String base = baseUrl;
        int q = base.indexOf('?');
        if (q >= 0) base = base.substring(0, q);
        int slash = base.lastIndexOf('/');
        return (slash >= 0 ? base.substring(0, slash + 1) : base) + segmentUrl;
    }

    /** 分片 403 时换一条 CDN 线路：把同一路径挂到票据里的其他域名下。 */
    synchronized List<String> alternateSegmentUrls(String segUrl) {
        List<String> out = new ArrayList<>();
        if (ticket == null) return out;
        int schemeEnd = segUrl.indexOf("://");
        if (schemeEnd < 0) return out;
        int pathStart = segUrl.indexOf('/', schemeEnd + 3);
        if (pathStart < 0) return out;
        String pathAndQuery = segUrl.substring(pathStart);
        for (String t : ticket.urls) {
            int se = t.indexOf("://");
            int ps = t.indexOf('/', se + 3);
            if (ps < 0) continue;
            String alt = t.substring(0, ps) + pathAndQuery;
            if (!alt.equals(segUrl) && !out.contains(alt)) out.add(alt);
        }
        return out;
    }

    synchronized void invalidateTicket() {
        ticket = null;
        hostIndex++;
    }
}
