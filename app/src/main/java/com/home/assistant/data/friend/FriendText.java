package com.home.assistant.data.friend;

import java.util.List;

/**
 * 好友同步的展示文案（纯 JDK，便于单机断言字符级文案）。
 * S39.1 要求 preview 必须显示同名成员合并计数与名单，格式精确到字符。
 */
public final class FriendText {
    private FriendText() {
    }

    /** 姓名归一：去首尾空白，全角空格 U+3000 折成半角；不做拼音/大小写处理。 */
    public static String normalizeName(String name) {
        if (name == null) {
            return "";
        }
        return name.replace('\u3000', ' ').trim();
    }

    /**
     * 同名成员合并行（消歧版）：表达「两端各有这些名字的成员，会一一对应合并」，
     * 而不是「把 7 个不同的人合并成一个人」。
     * 1 组 → 将合并 1 组同名成员（两端各一位）：妈妈
     * 2–3 组 → 将合并 3 组同名成员（两端各一位）：妈妈、张伟、小满
     * 超过 3 组 → 将合并 5 组同名成员（两端各一位）：妈妈、张伟、小满 等 5 组
     * 0 → 空串（不显示）。
     */
    public static String memberMergeLine(List<String> names) {
        if (names == null || names.isEmpty()) {
            return "";
        }
        int n = names.size();
        StringBuilder sb = new StringBuilder("将合并 ").append(n).append(" 组同名成员（两端各一位）：");
        int shown = Math.min(3, n);
        for (int i = 0; i < shown; i++) {
            if (i > 0) {
                sb.append('、');
            }
            sb.append(names.get(i));
        }
        if (n > 3) {
            sb.append(" 等 ").append(n).append(" 组");
        }
        return sb.toString();
    }
}
