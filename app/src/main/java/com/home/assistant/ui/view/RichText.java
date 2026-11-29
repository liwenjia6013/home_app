package com.home.assistant.ui.view;

import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;

import java.util.ArrayList;
import java.util.List;

public final class RichText {
    public static final float HEAD_SCALE = 1.3f;

    private static final String BOLD = "**";
    private static final char ITALIC = '_';
    private static final char HEAD = '#';
    private static final char ESCAPE = '\\';

    private RichText() {
    }

    public static String markup(Spannable text) {
        StringBuilder out = new StringBuilder();
        boolean bold = false;
        boolean italic = false;
        boolean head = false;
        for (int i = 0; i < text.length(); i++) {
            boolean nextBold = styled(text, i, Typeface.BOLD);
            boolean nextItalic = styled(text, i, Typeface.ITALIC);
            boolean nextHead = text.getSpans(i, i + 1, RelativeSizeSpan.class).length > 0;
            if (bold && !nextBold) {
                out.append(BOLD);
                bold = false;
            }
            if (italic && !nextItalic) {
                out.append(ITALIC);
                italic = false;
            }
            if (head && !nextHead) {
                out.append(HEAD);
                head = false;
            }
            if (nextBold && !bold) {
                out.append(BOLD);
                bold = true;
            }
            if (nextItalic && !italic) {
                out.append(ITALIC);
                italic = true;
            }
            if (nextHead && !head) {
                out.append(HEAD);
                head = true;
            }
            char c = text.charAt(i);
            if (isMark(c)) {
                out.append(ESCAPE);
            }
            out.append(c);
        }
        if (bold) {
            out.append(BOLD);
        }
        if (italic) {
            out.append(ITALIC);
        }
        if (head) {
            out.append(HEAD);
        }
        return out.toString();
    }

    public static CharSequence rich(String marked) {
        if (TextUtils.isEmpty(marked) || !hasMark(marked)) {
            return marked;
        }
        StringBuilder plain = new StringBuilder();
        List<int[]> spans = new ArrayList<>();
        boolean bold = false;
        boolean italic = false;
        boolean head = false;
        int boldAt = 0;
        int italicAt = 0;
        int headAt = 0;
        for (int i = 0; i < marked.length(); i++) {
            char c = marked.charAt(i);
            if (c == ESCAPE && i + 1 < marked.length()) {
                plain.append(marked.charAt(++i));
                continue;
            }
            if (c == '*' && i + 1 < marked.length() && marked.charAt(i + 1) == '*') {
                if (bold) {
                    spans.add(new int[]{0, boldAt, plain.length()});
                } else {
                    boldAt = plain.length();
                }
                bold = !bold;
                i++;
                continue;
            }
            if (c == ITALIC) {
                if (italic) {
                    spans.add(new int[]{1, italicAt, plain.length()});
                } else {
                    italicAt = plain.length();
                }
                italic = !italic;
                continue;
            }
            if (c == HEAD) {
                if (head) {
                    spans.add(new int[]{2, headAt, plain.length()});
                } else {
                    headAt = plain.length();
                }
                head = !head;
                continue;
            }
            plain.append(c);
        }
        SpannableString out = new SpannableString(plain);
        for (int[] s : spans) {
            if (s[1] < s[2]) {
                out.setSpan(span(s[0]), s[1], s[2], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return out;
    }

    private static Object span(int kind) {
        if (kind == 0) {
            return new StyleSpan(Typeface.BOLD);
        }
        return kind == 1 ? new StyleSpan(Typeface.ITALIC) : new RelativeSizeSpan(HEAD_SCALE);
    }

    private static boolean styled(Spannable text, int at, int style) {
        for (StyleSpan s : text.getSpans(at, at + 1, StyleSpan.class)) {
            if (s.getStyle() == style) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMark(char c) {
        return c == '*' || c == ITALIC || c == HEAD;
    }

    private static boolean hasMark(String s) {
        return s.indexOf('*') >= 0 || s.indexOf(ITALIC) >= 0 || s.indexOf(HEAD) >= 0;
    }
}
