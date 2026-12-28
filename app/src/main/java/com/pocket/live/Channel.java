package com.pocket.live;

/** 一个频道条目（来自 M3U/TXT 订阅）. */
final class Channel {
    final String id;    // tvg-id（用于匹配 EPG），可能为空
    final String name;
    final String url;
    final String group;
    final String logo;

    Channel(String id, String name, String url, String group, String logo) {
        this.id = id == null ? "" : id;
        this.name = name == null ? "" : name;
        this.url = url == null ? "" : url;
        this.group = group == null ? "" : group;
        this.logo = logo == null ? "" : logo;
    }
}
