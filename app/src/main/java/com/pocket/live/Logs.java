package com.pocket.live;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 轻量内存环形日志（最近 200 条），设置里可查看/复制，用于远程排查问题。 */
final class Logs {
    private Logs() {}

    private static final int MAX = 200;
    private static final ArrayDeque<String> BUF = new ArrayDeque<>();
    private static final SimpleDateFormat FMT = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);

    static void add(String tag, String msg) {
        String line = FMT.format(new Date()) + " " + tag + " " + msg;
        synchronized (BUF) {
            BUF.addLast(line);
            while (BUF.size() > MAX) BUF.removeFirst();
        }
    }

    static List<String> dump() {
        synchronized (BUF) {
            return new ArrayList<>(BUF);
        }
    }

    static String dumpText() {
        StringBuilder sb = new StringBuilder();
        for (String l : dump()) sb.append(l).append('\n');
        return sb.toString();
    }

    static void clear() {
        synchronized (BUF) { BUF.clear(); }
    }
}
