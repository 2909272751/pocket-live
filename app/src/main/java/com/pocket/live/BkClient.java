package com.pocket.live;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 设备端 BK 明文通道（移植自 fqw000/CCTV 的 BkChannel.java 与 ysp-live 的 bkliveinfo 逻辑）。
 *
 * 用 TEA 构造 cKey，向官方 bkliveinfo.ysp.cctv.cn 换一张明文 HLS 票据（一次性令牌），
 * 由手机自己直连央视 CDN 拉分片：手机出口 IP 与服务器不同，不会被服务器的 IP 级限流连累，
 * 且走明文 TS 无 H5E 花屏。失败时上层回退到服务器的 /cctvN.ts 网关。
 */
final class BkClient {
    private BkClient() {}

    private static final char[] B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
    private static final SecureRandom RND = new SecureRandom();

    private static final int CK_PLATFORM = 4330403;
    private static final String CK_APPVER = "V8.22.1035.3031";
    private static final byte[] CK_TEA = hex("59b2f7cf725ef43c34fdd7c123411ed3");
    private static final byte[] CK_GTEA = hex("110DBEC10C23E7D2E56A1CAD6914EF1B");
    private static final byte[] CK_XOR = bytes(132, 46, 237, 8, 240, 102, 230, 234, 72, 180, 202, 169, 145, 237, 111, 243);
    private static final byte[] CK_GXOR = bytes(179, 201, 83, 160, 105, 19, 173, 77);
    private static final String BK_H264 = base64("H(30:1080,60:1080|30:1080,60:1080)".getBytes(StandardCharsets.US_ASCII));

    /** channel key -> {cnlid, livepid} */
    private static final Map<String, String[]> CH = new LinkedHashMap<>();

    static {
        ch("cctv1", "2024078201", "600001859");
        ch("cctv2", "2024075401", "600001800");
        ch("cctv3", "2024068501", "600001801");
        ch("cctv4", "2029797101", "600001814");
        ch("cctv5", "2024078401", "600001818");
        ch("cctv5plus", "2024078001", "600001817");
        ch("cctv6", "2013693901", "600108442");
        ch("cctv7", "2024072001", "600004092");
        ch("cctv8", "2029793001", "600001803");
        ch("cctvjilu", "2024078601", "600004078");
        ch("cctv10", "2024078701", "600001805");
        ch("cctv11", "2027248701", "600001806");
        ch("cctv12", "2027248801", "600001807");
        ch("cctv13", "2029797201", "600001811");
        ch("cctvchild", "2027248901", "600001809");
        ch("cctv15", "2027249001", "600001815");
        ch("cctv16", "2027249101", "600098637");
        ch("cctv17", "2027249401", "600001810");
    }

    private static void ch(String k, String a, String b) { CH.put(k, new String[]{a, b}); }

    static boolean supported(String channel) { return channel != null && CH.containsKey(channel); }

    /** 从 .ts 播放地址解析官方 CCTV 频道 slug（cctv1..cctv17 等，非官方频道返回 null）。 */
    static String slugOf(String url) {
        if (url == null) return null;
        String clean = url;
        int q = clean.indexOf('?');
        if (q >= 0) clean = clean.substring(0, q);
        if (!clean.endsWith(".ts")) return null;
        int slash = clean.lastIndexOf('/');
        String tail = slash >= 0 ? clean.substring(slash + 1) : clean;
        String slug = tail.substring(0, tail.length() - 3).toLowerCase();
        return CH.containsKey(slug) ? slug : null;
    }

    static final class Ticket {
        final List<String> urls;
        final long ts;
        Ticket(List<String> urls) { this.urls = urls; this.ts = System.currentTimeMillis(); }
    }

    /** 向官方 bkliveinfo 取一张票据（多线路，bklive- 域名优先）。 */
    static Ticket ticket(String channel, boolean fhd) throws Exception {
        String[] p = CH.get(channel);
        if (p == null) throw new IOException("BK 不支持频道 " + channel);
        Map<String, String> ck = ckey(p[0]);
        StringBuilder q = new StringBuilder();
        kv(q, "atime", "120");
        kv(q, "livepid", p[1]);
        kv(q, "cnlid", p[0]);
        kv(q, "appVer", CK_APPVER);
        kv(q, "app_version", "300090");
        kv(q, "caplv", "1");
        kv(q, "cmd", "2");
        kv(q, "defn", fhd ? "fhd" : "shd");
        kv(q, "device", "iPhone");
        kv(q, "encryptVer", "4.2");
        kv(q, "getpreviewinfo", "0");
        kv(q, "hevclv", "0");
        kv(q, "lang", "zh-Hans_CN");
        kv(q, "livequeue", "0");
        kv(q, "logintype", "1");
        kv(q, "nettype", "1");
        kv(q, "newnettype", "1");
        kv(q, "newplatform", String.valueOf(CK_PLATFORM));
        kv(q, "platform", String.valueOf(CK_PLATFORM));
        kv(q, "sdtfrom", "v3021");
        kv(q, "spacode", "23");
        kv(q, "spaudio", "1");
        kv(q, "spdemuxer", "6");
        kv(q, "spdrm", "2");
        kv(q, "spdynamicrange", "1");
        kv(q, "spflv", "1");
        kv(q, "spflvaudio", "1");
        kv(q, "sphdrfps", "60");
        kv(q, "sphttps", "1");
        kv(q, "spvcode", BK_H264);
        kv(q, "spvideo", "4");
        kv(q, "stream", "1");
        kv(q, "system", "1");
        kv(q, "sysver", "ios18.2.1");
        kv(q, "uhd_flag", "0");
        kv(q, "cKey", ck.get("cKey"));
        kv(q, "guid", ck.get("guid"));
        kv(q, "fntick", ck.get("ts"));
        kv(q, "flowid", ck.get("flowId"));
        kv(q, "playbacktime", "0");
        String body = httpText("https://bkliveinfo.ysp.cctv.cn/?" + q, "qqlive", null, "application/json", 5000);
        org.json.JSONObject obj = new org.json.JSONObject(body);
        int iret = obj.optInt("iretcode", -1);
        if (iret != 0) throw new IOException("bkliveinfo iret=" + iret + " " + obj.optString("errinfo"));
        List<String> urls = new ArrayList<>();
        addBackUrls(urls, obj.opt("playurl"));
        addBackUrls(urls, obj.opt("backurl_list"));
        addBackUrls(urls, obj.opt("backurlList"));
        addBackUrls(urls, obj.opt("backurl"));
        Set<String> seen = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        for (String u : urls) {
            if (u == null || u.isEmpty() || !u.contains(".cctv.")) continue;
            if (seen.add(u)) out.add(u);
        }
        // bklive- 域名优先
        out.sort((a, b) -> {
            int ra = a.contains("bklive-") ? 0 : 1;
            int rb = b.contains("bklive-") ? 0 : 1;
            return ra != rb ? ra - rb : a.compareTo(b);
        });
        if (out.isEmpty()) throw new IOException("bkliveinfo 无可用地址");
        return new Ticket(out);
    }

    private static void addBackUrls(List<String> out, Object v) {
        if (v instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) v;
            for (int i = 0; i < a.length(); i++) {
                Object it = a.opt(i);
                if (it instanceof String) out.add((String) it);
                else if (it instanceof org.json.JSONObject) {
                    org.json.JSONObject o = (org.json.JSONObject) it;
                    String u = o.optString("url", o.optString("playurl", ""));
                    if (!u.isEmpty()) out.add(u);
                }
            }
        } else if (v instanceof String) {
            for (String s : ((String) v).split("[;,]")) if (!s.trim().isEmpty()) out.add(s.trim());
        }
    }

    /** 拉明文 m3u8 文本。 */
    static String playlist(String url, int timeoutMs) throws Exception {
        return httpText(url, "qqlive", "https://live.cctv.cn/", "application/vnd.apple.mpegurl,*/*", timeoutMs);
    }

    static List<String> segments(String playlistUrl, String text) {
        List<String> segs = new ArrayList<>();
        int slash = playlistUrl.indexOf('?');
        String base = slash >= 0 ? playlistUrl.substring(0, slash) : playlistUrl;
        int q = base.lastIndexOf('/');
        base = q >= 0 ? base.substring(0, q + 1) : base;
        for (String raw : text.split("\\r?\\n")) {
            String ln = raw.trim();
            if (ln.isEmpty() || ln.startsWith("#")) continue;
            if (ln.startsWith("http://") || ln.startsWith("https://")) segs.add(ln);
            else segs.add(base + ln);
        }
        return segs;
    }

    private static String httpText(String url, String ua, String referer, String accept, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setRequestProperty("User-Agent", ua);
        if (referer != null) c.setRequestProperty("Referer", referer);
        if (accept != null) c.setRequestProperty("Accept", accept);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                return bo.toString("UTF-8");
            }
        } finally {
            c.disconnect();
        }
    }

    private static void kv(StringBuilder q, String k, String v) throws Exception {
        if (q.length() > 0) q.append('&');
        q.append(URLEncoder.encode(k, "UTF-8")).append('=').append(URLEncoder.encode(v, "UTF-8"));
    }

    private static Map<String, String> ckey(String channelId) throws Exception {
        long ts = System.currentTimeMillis() / 1000L;
        String guid = randomHex(16);
        String guard = ckGuard(ts, guid);
        String uid = randomHex(4).toUpperCase();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(hex("0000004200000004000004d2"));
        body.write(u32be(CK_PLATFORM));
        body.write(u32be(0));
        body.write(u32be(ts));
        lp(body, "dcgh");
        lp(body, "_zj1A5Gh6QYcxWjIUGos2w==");
        lp(body, CK_APPVER);
        lp(body, channelId);
        lp(body, guid);
        body.write(u32be(1));
        body.write(u32be(1));
        lp(body, uid);
        lp(body, "nil");
        lp(body, "57eab0c4-2c58-44c6-8ae9-dd2757525dc5");
        lp(body, "nil");
        lp(body, "v0.1.000");
        lp(body, "com.cctv.yangshipin.app.iphone");
        lp(body, String.valueOf(CK_PLATFORM));
        lp(body, "ex_json_bus");
        lp(body, "ex_json_vs");
        lp(body, guard);
        byte[] bodyArr = body.toByteArray();
        byte[] pkt = new byte[2 + bodyArr.length];
        pkt[0] = (byte) (bodyArr.length >> 8);
        pkt[1] = (byte) bodyArr.length;
        System.arraycopy(bodyArr, 0, pkt, 2, bodyArr.length);
        long ckBody = cksum(pkt);
        pkt[18] = (byte) (ckBody >> 24);
        pkt[19] = (byte) (ckBody >> 16);
        pkt[20] = (byte) (ckBody >> 8);
        pkt[21] = (byte) ckBody;
        byte[] enc = teaPkt(pkt, CK_TEA);
        byte[] ckTail = u32be(cksum(pkt));
        byte[] all = new byte[enc.length + ckTail.length];
        System.arraycopy(enc, 0, all, 0, enc.length);
        System.arraycopy(ckTail, 0, all, enc.length, ckTail.length);
        for (int i = 0; i < all.length; i++) all[i] ^= CK_XOR[i & 15];
        String b64 = base64(all).replace('+', '_').replace('/', '-').replace("=", "");
        String flowId = UUID.randomUUID().toString().toUpperCase() + "_" + CK_PLATFORM;
        Map<String, String> r = new LinkedHashMap<>();
        r.put("cKey", "--01" + b64);
        r.put("guid", guid);
        r.put("ts", String.valueOf(ts));
        r.put("flowId", flowId);
        return r;
    }

    private static String ckGuard(long ts, String guid) throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(u32be(ts));
        lp(body, tail(guid));
        lp(body, tail("null"));
        lp(body, tail("null"));
        lp(body, "-1");
        byte[] bodyArr = body.toByteArray();
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        lp(plain, bodyArr);
        byte[] pArr = plain.toByteArray();
        byte[] enc = teaPkt(pArr, CK_GTEA);
        byte[] ck = u32be(cksum(pArr));
        byte[] all = new byte[enc.length + ck.length];
        System.arraycopy(enc, 0, all, 0, enc.length);
        System.arraycopy(ck, 0, all, enc.length, ck.length);
        for (int i = 0; i < all.length; i++) all[i] ^= CK_GXOR[i & 7];
        return hexUpper(all);
    }

    private static String tail(String v) {
        return v.length() >= 5 ? v.substring(v.length() - 5) : v;
    }

    private static void lp(ByteArrayOutputStream o, String s) throws Exception {
        byte[] d = s.getBytes("UTF-8");
        o.write(d.length >> 8);
        o.write(d.length & 255);
        o.write(d, 0, d.length);
    }

    private static void lp(ByteArrayOutputStream o, byte[] d) {
        o.write(d.length >> 8);
        o.write(d.length & 255);
        o.write(d, 0, d.length);
    }

    private static byte[] teaPkt(byte[] data, byte[] key) {
        int pad = (8 - (data.length + 10) % 8) % 8;
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        byte[] first = new byte[1];
        RND.nextBytes(first);
        plain.write((first[0] & 0xF8) | pad);
        byte[] r = new byte[pad + 2];
        RND.nextBytes(r);
        plain.write(r, 0, r.length);
        plain.write(data, 0, data.length);
        plain.write(new byte[7], 0, 7);
        byte[] p = plain.toByteArray();
        byte[] out = new byte[0];
        byte[] pp = new byte[8], pc = new byte[8];
        for (int off = 0; off < p.length; off += 8) {
            byte[] mixed = new byte[8];
            for (int i = 0; i < 8; i++) mixed[i] = (byte) (p[off + i] ^ pc[i]);
            byte[] enc = teaBlk(mixed, key);
            byte[] cipher = new byte[8];
            for (int i = 0; i < 8; i++) cipher[i] = (byte) (enc[i] ^ pp[i]);
            byte[] next = new byte[out.length + 8];
            System.arraycopy(out, 0, next, 0, out.length);
            System.arraycopy(cipher, 0, next, out.length, 8);
            out = next;
            pp = mixed;
            pc = cipher;
        }
        return out;
    }

    private static byte[] teaBlk(byte[] blk, byte[] key) {
        long y = u32beVal(blk, 0), z = u32beVal(blk, 4);
        long[] k = new long[4];
        for (int i = 0; i < 4; i++) k[i] = u32beVal(key, i * 4);
        long s = 0;
        for (int i = 0; i < 16; i++) {
            s = u32(s + 0x9E3779B9L);
            y = u32(y + u32(u32(u32(z << 4) + k[0]) ^ u32(z + s) ^ u32((z >>> 5) + k[1])));
            z = u32(z + u32(u32(u32(y << 4) + k[2]) ^ u32(y + s) ^ u32((y >>> 5) + k[3])));
        }
        byte[] o = new byte[8];
        putU32be(o, 0, y);
        putU32be(o, 4, z);
        return o;
    }

    private static long cksum(byte[] b) {
        long v = 0;
        for (byte x : b) v = (131 * v + (x & 255)) & 0x7FFFFFFF;
        return v;
    }

    private static long u32(long v) { return v & 0xFFFFFFFFL; }

    private static long u32beVal(byte[] b, int o) {
        return ((b[o] & 255L) << 24) | ((b[o + 1] & 255L) << 16) | ((b[o + 2] & 255L) << 8) | (b[o + 3] & 255L);
    }

    private static byte[] u32be(long v) {
        return new byte[]{(byte) (v >> 24), (byte) (v >> 16), (byte) (v >> 8), (byte) v};
    }

    private static void putU32be(byte[] b, int o, long v) {
        b[o] = (byte) (v >> 24);
        b[o + 1] = (byte) (v >> 16);
        b[o + 2] = (byte) (v >> 8);
        b[o + 3] = (byte) v;
    }

    private static String randomHex(int n) {
        byte[] b = new byte[n];
        RND.nextBytes(b);
        return hex(b);
    }

    private static byte[] hex(String s) {
        int n = s.length() / 2;
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    private static String hex(byte[] b) {
        char[] H = "0123456789abcdef".toCharArray();
        char[] c = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) {
            int v = b[i] & 255;
            c[i * 2] = H[v >>> 4];
            c[i * 2 + 1] = H[v & 15];
        }
        return new String(c);
    }

    private static String hexUpper(byte[] b) { return hex(b).toUpperCase(); }

    private static byte[] bytes(int... xs) {
        byte[] b = new byte[xs.length];
        for (int i = 0; i < xs.length; i++) b[i] = (byte) xs[i];
        return b;
    }

    private static String base64(byte[] b) {
        StringBuilder sb = new StringBuilder((b.length + 2) / 3 * 4);
        int i = 0;
        while (i + 3 <= b.length) {
            int v = ((b[i] & 255) << 16) | ((b[i + 1] & 255) << 8) | (b[i + 2] & 255);
            sb.append(B64[(v >>> 18) & 63]).append(B64[(v >>> 12) & 63])
                    .append(B64[(v >>> 6) & 63]).append(B64[v & 63]);
            i += 3;
        }
        int rem = b.length - i;
        if (rem == 1) {
            int v = (b[i] & 255) << 16;
            sb.append(B64[(v >>> 18) & 63]).append(B64[(v >>> 12) & 63]).append("==");
        } else if (rem == 2) {
            int v = ((b[i] & 255) << 16) | ((b[i + 1] & 255) << 8);
            sb.append(B64[(v >>> 18) & 63]).append(B64[(v >>> 12) & 63])
                    .append(B64[(v >>> 6) & 63]).append('=');
        }
        return sb.toString();
    }
}
