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
     * 同名成员合并行：
     * 1 位 → 将合并 1 位同名成员：妈妈
     * 2–3 位 → 将合并 3 位同名成员：妈妈、张伟、小满
     * 超过 3 位 → 将合并 5 位同名成员：妈妈、张伟、小满 等 5 位
     * 0 位 → 空串（不显示）。
     */
    public static String memberMergeLine(List<String> names) {
        if (names == null || names.isEmpty()) {
            return "";
        }
        int n = names.size();
        StringBuilder sb = new StringBuilder("将合并 ").append(n).append(" 位同名成员：");
        int shown = Math.min(3, n);
        for (int i = 0; i < shown; i++) {
            if (i > 0) {
                sb.append('、');
            }
            sb.append(names.get(i));
        }
        if (n > 3) {
            sb.append(" 等 ").append(n).append(" 位");
        }
        return sb.toString();
    }
}
