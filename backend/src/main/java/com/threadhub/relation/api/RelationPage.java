package com.threadhub.relation.api;

import java.util.List;

/** 对外只返回列表展示需要的用户资料。ID 用字符串传输，避免浏览器丢失精度。 */
public record RelationPage(List<Item> list, String nextCursor, boolean hasMore) {
    public record Item(String id, String nickname, String avatar) {}
}
