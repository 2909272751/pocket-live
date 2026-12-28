package com.pocket.live;

import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 设备端 BK 数据源：ExoPlayer 只看到一个虚拟地址 {@code bk://<slug>/live.m3u8}，
 * 播放列表与分片由本类用 {@link BkSession} 直连央视 CDN 拉取。
 *
 *  - 播放列表：每次请求都走 {@code session.refreshPlaylist()}（失败自动换新 cKey 取票重试）；
 *    返回的文本里所有分片行改写成 {@code bk://<slug>/seg/<base64url(真实URL)>}，
 *    票据过期/403 时在 open() 里透明换票重取，不用重建 MediaItem。
 *  - 分片：解出真实 URL 后由 upstream 拉取；403 先试同票据其他 CDN 线路，仍失败换票重试（最多 3 轮）。
 */
@UnstableApi
final class BkDataSource extends BaseDataSource {
    private static final String UA = "qqlive";
    private static final String REFERER = "https://live.cctv.cn/";

    private final BkSession session;
    private final String slug;
    private DefaultHttpDataSource upstream;
    private boolean opened;
    private Uri currentUri;
    private byte[] playlistBytes;
    private int playlistPos;

    BkDataSource(BkSession session) {
        super(true);
        this.session = session;
        this.slug = session.slug;
    }

    static Uri playlistUri(String slug) {
        return Uri.parse("bk://" + slug + "/live.m3u8");
    }

    @Override
    public long open(DataSpec dataSpec) throws IOException {
        String path = dataSpec.uri.getPath() == null ? "" : dataSpec.uri.getPath();
        if (path.endsWith(".m3u8")) return openPlaylist(dataSpec);
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return openSegment(dataSpec);
            } catch (IOException e) {
                last = e;
                closeUpstream();
                session.invalidateTicket();
            }
        }
        throw last != null ? last : new IOException("BK 分片打开失败");
    }

    private long openPlaylist(DataSpec dataSpec) throws IOException {
        String text = session.refreshPlaylist();
        StringBuilder sb = new StringBuilder(text.length() + 256);
        for (String raw : text.split("\\r?\\n")) {
            String ln = raw.trim();
            if (ln.isEmpty() || ln.startsWith("#")) {
                sb.append(raw).append('\n');
            } else {
                String real = (ln.startsWith("http://") || ln.startsWith("https://"))
                        ? ln : session.resolveSegment(ln);
                sb.append("bk://").append(slug).append("/seg/").append(b64url(real)).append('\n');
            }
        }
        playlistBytes = sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        playlistPos = 0;
        currentUri = dataSpec.uri;
        opened = true;
        transferStarted(dataSpec);
        return playlistBytes.length;
    }

    private long openSegment(DataSpec dataSpec) throws IOException {
        String path = dataSpec.uri.getPath() == null ? "" : dataSpec.uri.getPath();
        String realUrl;
        if ("bk".equals(dataSpec.uri.getScheme())) {
            if (!path.startsWith("/seg/")) throw new IOException("bad bk uri " + dataSpec.uri);
            realUrl = unb64url(path.substring(5));
        } else {
            realUrl = dataSpec.uri.toString();
        }
        realUrl = session.resolveSegment(realUrl);
        long r = tryOpen(dataSpec, realUrl);
        if (r >= 0) return r;
        for (String alt : session.alternateSegmentUrls(realUrl)) {
            long r2 = tryOpen(dataSpec, alt);
            if (r2 >= 0) return r2;
        }
        throw new IOException("BK 分片所有线路均失败");
    }

    /** 成功返回长度，失败返回 -1。 */
    private long tryOpen(DataSpec dataSpec, String realUrl) {
        closeUpstream();
        try {
            upstream = newUpstream();
            long len = upstream.open(dataSpec.withUri(Uri.parse(realUrl)));
            currentUri = Uri.parse(realUrl);
            opened = true;
            transferStarted(dataSpec);
            return len;
        } catch (IOException e) {
            closeUpstream();
            return -1;
        }
    }

    private DefaultHttpDataSource newUpstream() {
        java.util.Map<String, String> props = new java.util.HashMap<>();
        props.put("Referer", REFERER);
        props.put("Accept", "application/vnd.apple.mpegurl,*/*");
        return (DefaultHttpDataSource) new DefaultHttpDataSource.Factory()
                .setUserAgent(UA)
                .setConnectTimeoutMs(8000)
                .setReadTimeoutMs(12000)
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(props)
                .createDataSource();
    }

    private void closeUpstream() {
        if (upstream != null) {
            try { upstream.close(); } catch (Exception ignored) {}
            upstream = null;
        }
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (playlistBytes != null) {
            if (playlistPos >= playlistBytes.length) return C.RESULT_END_OF_INPUT;
            int n = Math.min(length, playlistBytes.length - playlistPos);
            System.arraycopy(playlistBytes, playlistPos, buffer, offset, n);
            playlistPos += n;
            bytesTransferred(n);
            return n;
        }
        if (upstream == null) return C.RESULT_END_OF_INPUT;
        int n = upstream.read(buffer, offset, length);
        if (n > 0) bytesTransferred(n);
        return n;
    }

    @Override
    public Uri getUri() {
        return currentUri;
    }

    @Override
    public Map<String, List<String>> getResponseHeaders() {
        return upstream != null ? upstream.getResponseHeaders() : null;
    }

    @Override
    public void close() throws IOException {
        playlistBytes = null;
        playlistPos = 0;
        if (opened) {
            opened = false;
            transferEnded();
        }
        closeUpstream();
    }

    private static String b64url(String s) {
        return android.util.Base64.encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING);
    }

    private static String unb64url(String s) {
        return new String(android.util.Base64.decode(s,
                android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING),
                java.nio.charset.StandardCharsets.UTF_8);
    }
}
