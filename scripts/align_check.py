#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
align_check.py —— 列表行「关系型视觉」对齐检查工具

背景：过去用例只验「元素在不在、尺寸对不对」，不验「元素之间对不对」。
本工具专门量化三类关系，差 != 0 直接 FAIL：

  1. crossrow   跨行对齐：同一列表里不同 kind 的行，第二列（标题/姓名/内容）bounds.x1 必须完全相等
  2. crossstate 跨态同位：同会话内 普通态 vs 多选态 两次 dump，同一行的右元素（chev vs 勾选圈）
                的右边缘 x2（以及右内边距 row.x2 - x2）必须相等
  3. empty      空态对齐：空态文案 x1 与同卡内容列 x1 比较
  4. firstcard  首卡同位：两种态下同一标题/首张卡的 y1 必须相等

用法（dump = `adb shell uiautomator dump` 拉下来的 XML）：

  # 数值表：给一组行标题，打印第二列 x1、行右缘、右元素 x2 与右内边距
  python3 scripts/align_check.py grid dump.xml --titles "未来提醒14" "妈妈 · 61 岁生日"

  # 跨行对齐（差必须 0）
  python3 scripts/align_check.py crossrow dump.xml --titles "未来提醒14" "妈妈 · 61 岁生日" --expect-x 253

  # 跨态同位：普通态 vs 多选态
  python3 scripts/align_check.py crossstate normal.xml multi.xml --title "未来提醒14" --expect-x2 992

  # 空态对齐：空态文案 vs 同卡内容列
  python3 scripts/align_check.py empty empty.xml --text "这一天没有提醒" --col-title "未来提醒14"

  # 首卡 y 两态一致
  python3 scripts/align_check.py firstcard normal.xml multi.xml --title "未来提醒14"

  # 批量（每轮所有列表页）：把上面几条写成 rules.json，一次跑完
  python3 scripts/align_check.py config rules.json

  # 辅助：列出 dump 里所有文本节点的坐标，人工找「同类行」
  python3 scripts/align_check.py scan dump.xml --grep 生日

退出码：0 = 全部通过；1 = 有 FAIL；2 = 用法/文件错误。
"""

import argparse
import json
import os
import re
import sys
import xml.etree.ElementTree as ET

BOUNDS_RE = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")

# 行容器判定：高度上限、宽度下限（相对屏宽的比例）
ROW_MAX_H = 260
ROW_MIN_W_RATIO = 0.6
# 右元素判定：宽高上限（chev 14dp≈39px、勾选圈 22dp≈61px、时间列再宽也不超过 150px）
RIGHT_MAX_W = 150
RIGHT_MAX_H = 150


# ---------------------------------------------------------------- 基础解析

def parse_bounds(s):
    if not s:
        return None
    m = BOUNDS_RE.search(s)
    if not m:
        return None
    return tuple(int(v) for v in m.groups())  # (x1, y1, x2, y2)


def load(path):
    try:
        root = ET.parse(path).getroot()
    except Exception as e:
        raise SystemExit("无法解析 dump 文件 %s: %s" % (path, e))
    return root


def index_parents(root):
    parent = {}
    for p in root.iter():
        for c in p:
            parent[c] = p
    return parent


def screen_width(root):
    for n in root.iter():
        b = parse_bounds(n.get("bounds"))
        if b and b[2] - b[0] > 0:
            return b[2] - b[0]
    return 1080


def text_of(n):
    return (n.get("text") or "") or (n.get("content-desc") or "")


def find_node(root, text, warnings=None, label="标题"):
    """按 text / content-desc 精确匹配；优先 TextView。找不到返回 None。"""
    exact = [n for n in root.iter() if text_of(n) == text]
    if not exact:
        if warnings is not None:
            warnings.append("%s「%s」在 dump 里找不到" % (label, text))
        return None
    # 优先 TextView（行标题基本都落在 TextView 上）
    def is_tv(n):
        return "TextView" in (n.get("class") or "")
    exact.sort(key=lambda n: 0 if is_tv(n) else 1)
    return exact[0]


def nodes_in(n):
    out = [n]
    for c in n:
        out.extend(nodes_in(c))
    return out


def ancestors(n, parent):
    out = []
    cur = n
    while cur is not None:
        out.append(cur)
        cur = parent.get(cur)
    return out


def row_of(n, parent, sw):
    """向上找「行容器」：高度 < ROW_MAX_H、宽度 > 0.6*屏宽、且内部有落在标题左侧的兄弟内容（首列/图标）。"""
    b_title = parse_bounds(n.get("bounds"))
    if not b_title:
        return None
    fallback = None
    for a in ancestors(n, parent)[1:]:
        b = parse_bounds(a.get("bounds"))
        if not b:
            continue
        h = b[3] - b[1]
        w = b[2] - b[0]
        if h <= 0 or h > ROW_MAX_H or w < sw * ROW_MIN_W_RATIO:
            continue
        has_left = False
        for d in nodes_in(a):
            db = parse_bounds(d.get("bounds"))
            if not db or d is n:
                continue
            if db[0] < b_title[0] - 20 and db[2] - db[0] > 5:
                has_left = True
                break
        if has_left:
            return a
        if fallback is None:
            fallback = a
    return fallback


def right_element(row, title_node, parent):
    """行内最靠右的小元素（chev / 勾选圈）：宽高 <= RIGHT_MAX_*，排除标题自身及第二列容器。"""
    skip = set(id(x) for x in ancestors(title_node, parent))
    best = None
    for d in nodes_in(row):
        if id(d) in skip and d is not row:
            continue
        b = parse_bounds(d.get("bounds"))
        if not b:
            continue
        w = b[2] - b[0]
        h = b[3] - b[1]
        if w <= 0 or h <= 0 or w > RIGHT_MAX_W or h > RIGHT_MAX_H:
            continue
        if best is None or b[2] > best[1][2]:
            best = (d, b)
    return best


def text_set(dump_path):
    root = load(dump_path)
    s = set()
    for n in root.iter():
        if "TextView" not in (n.get("class") or ""):
            continue
        t = text_of(n).strip()
        if t:
            s.add(t)
    return s


def page_similarity(path_a, path_b):
    """两态 dump 是否同一页面：TextView 文本集合重合度。转场中间帧/不同页面会很低。"""
    a, b = text_set(path_a), text_set(path_b)
    if not a or not b:
        return 0.0, 0, 0
    inter = len(a & b)
    return inter / float(min(len(a), len(b))), len(a), len(b)


def fmt(b):
    if b is None:
        return "-"
    return "[%d,%d][%d,%d]" % b


def card_of(row, parent):
    """行所在的卡片容器：向上找第一个 x2 大于行右缘的祖先（卡片比行宽一点）。"""
    if row is None:
        return None
    rb = parse_bounds(row.get("bounds"))
    if not rb:
        return None
    sw = None
    for a in ancestors(row, parent)[1:]:
        ab = parse_bounds(a.get("bounds"))
        if ab is None:
            continue
        if sw is None:
            sw = ab[2] - ab[0]
        # 跳过全屏级容器（宽度 ≈ 屏宽），它不是卡片
        if ab[2] - ab[0] >= sw * 0.99 and ab[0] <= 2:
            continue
        if ab[2] > rb[2]:
            return ab
    return rb


def row_info(dump_path, title, warnings):
    root = load(dump_path)
    parent = index_parents(root)
    sw = screen_width(root)
    n = find_node(root, title, warnings)
    if n is None:
        return None
    tb = parse_bounds(n.get("bounds"))
    row = row_of(n, parent, sw)
    rb = parse_bounds(row.get("bounds")) if row is not None else None
    cb = card_of(row, parent) if row is not None else None
    r = right_element(row, n, parent) if row is not None else None
    rb_bounds = r[1] if r else None
    # 右内边距 = 卡片右缘 - 右元素右缘（chev/勾选圈距卡边多少）
    pad = (cb[2] - rb_bounds[2]) if (cb and rb_bounds) else None
    return {
        "file": dump_path,
        "title": title,
        "title_x1": tb[0],
        "title_y1": tb[1],
        "title_bounds": tb,
        "row_x2": rb[2] if rb else None,
        "card_x2": cb[2] if cb else None,
        "right_x2": rb_bounds[2] if rb_bounds else None,
        "right_y1": rb_bounds[1] if rb_bounds else None,
        "right_bounds": rb_bounds,
        "right_pad": pad,
        "right_class": (r[0].get("class") or "").split(".")[-1] if r else "",
        "right_text": text_of(r[0]) if r else "",
    }


# ---------------------------------------------------------------- 输出

FAILS = []
CHECKS = []


def emit_check(name, ok, detail_lines):
    CHECKS.append((name, ok))
    print("\n== %s ==" % name)
    for line in detail_lines:
        print(line)
    print("  判定：%s" % ("PASS" if ok else "FAIL"))
    if not ok:
        FAILS.append(name)


def print_grid(infos, expect_x=None):
    print("%-28s %8s %8s %10s %10s %8s %s" % (
        "行标题", "标题x1", "行右缘", "右元素x2", "右内边距", "行y1", "右元素"))
    for i in infos:
        print("%-28s %8s %8s %10s %10s %8s %s %s" % (
            i["title"],
            i["title_x1"],
            i["row_x2"] if i["row_x2"] is not None else "-",
            i["right_x2"] if i["right_x2"] is not None else "-",
            i["right_pad"] if i["right_pad"] is not None else "-",
            i["title_y1"],
            i["right_class"],
            i["right_text"] or "",
        ))
    if expect_x is not None:
        for i in infos:
            mark = "ok" if i["title_x1"] == expect_x else "≠期望"
            print("  %s：x1=%d（期望 %d %s）" % (i["title"], i["title_x1"], expect_x, mark))


# ---------------------------------------------------------------- 检查实现

def cmd_grid(args):
    warnings = []
    infos = []
    for t in args.titles:
        info = row_info(args.dump, t, warnings)
        if info:
            infos.append(info)
    print("dump: %s" % args.dump)
    if warnings:
        for w in warnings:
            print("  ! %s" % w)
    print_grid(infos, args.expect_x)
    return 0 if infos else 1


def cmd_crossrow(args):
    warnings = []
    infos = []
    for t in args.titles:
        info = row_info(args.dump, t, warnings)
        if info:
            infos.append(info)
    if len(infos) < 2:
        for w in warnings:
            print("  ! %s" % w)
        emit_check("crossrow %s" % args.name, False, ["  有效行不足 2 条，无法比较"])
        return 1
    xs = [i["title_x1"] for i in infos]
    spread = max(xs) - min(xs)
    tol = args.tol
    lines = []
    for i in infos:
        lines.append("  %-28s x1=%d  y1=%d  行%s" % (i["title"], i["title_x1"], i["title_y1"], fmt(i["title_bounds"])))
    lines.append("  第二列 x1：%s" % xs)
    lines.append("  最大差：%d px（容差 %d）" % (spread, tol))
    if args.expect_x is not None:
        bad = [i for i in infos if i["title_x1"] != args.expect_x]
        lines.append("  期望 x1=%d，不符的行：%s" % (args.expect_x, [i["title"] for i in bad] or "无"))
    for w in warnings:
        lines.append("  ! %s" % w)
    ok = spread <= tol and not warnings
    if args.expect_x is not None:
        ok = ok and all(i["title_x1"] == args.expect_x for i in infos)
    emit_check("crossrow %s" % args.name, ok, lines)
    return 0 if ok else 1


def cmd_crossstate(args):
    warnings = []
    normal = row_info(args.normal, args.title, warnings)
    multi = row_info(args.multi, args.title, warnings)
    if normal is None or multi is None:
        for w in warnings:
            print("  ! %s" % w)
        emit_check("crossstate %s" % args.name, False, ["  两态中缺行，无法比较"])
        return 1
    sim, na, nb = page_similarity(args.normal, args.multi)
    missing = []
    for m in (args.marker or []):
        for path in (args.normal, args.multi):
            root = load(path)
            if find_node(root, m) is None:
                missing.append("%s 缺「%s」" % (os.path.basename(path), m))
    lines = [
        "  两态同页性：普通 %d 条文本 / 多选 %d 条，重合 %.0f%%" % (na, nb, sim * 100),
        "  普通态：标题 x1=%d  行右缘=%s  右元素 %s x2=%s 右内边距=%s" % (
            normal["title_x1"], normal["row_x2"], normal["right_class"],
            normal["right_x2"], normal["right_pad"]),
        "  多选态：标题 x1=%d  行右缘=%s  右元素 %s x2=%s 右内边距=%s" % (
            multi["title_x1"], multi["row_x2"], multi["right_class"],
            multi["right_x2"], multi["right_pad"]),
        "  右元素：普通 %s  多选 %s" % (fmt(normal["right_bounds"]), fmt(multi["right_bounds"])),
    ]
    ok = True
    if normal["right_x2"] is None or multi["right_x2"] is None:
        lines.append("  有一态找不到右元素（chev/勾选圈），无法比较")
        ok = False
    else:
        dx = multi["right_x2"] - normal["right_x2"]
        lines.append("  右边缘 x2 差：%d px（容差 %d；chev 斜线在 View 内右缩约 4dp，以可见边缘为准时 View 差 4dp 属正常）" % (dx, args.tol_x2))
        if abs(dx) > args.tol_x2:
            ok = False
        if normal["right_pad"] is not None and multi["right_pad"] is not None:
            dpad = multi["right_pad"] - normal["right_pad"]
            lines.append("  右内边距差：%d px" % dpad)
            if abs(dpad) > args.tol_x2:
                ok = False
    if args.expect_x2 is not None:
        if multi["right_x2"] != args.expect_x2 or normal["right_x2"] != args.expect_x2:
            lines.append("  期望 x2=%d（普通 %s / 多选 %s）不符" % (
                args.expect_x2, normal["right_x2"], multi["right_x2"]))
            ok = False
    y1dx = abs(multi["title_y1"] - normal["title_y1"])
    lines.append("  行 y1：普通 %d / 多选 %d（差 %d）" % (normal["title_y1"], multi["title_y1"], y1dx))
    if args.expect_y_same and y1dx != 0:
        ok = False
    if missing:
        lines.append("  ！页面标记缺失：%s" % "；".join(missing))
        ok = False
    if sim < 0.5 and not args.allow_page_diff:
        lines.append("  ！两态文本重合仅 %.0f%%，很可能不是同一页面或抓到了转场中间帧，数值不可比" % (sim * 100))
        ok = False
    for w in warnings:
        lines.append("  ! %s" % w)
    emit_check("crossstate %s" % args.name, ok, lines)
    return 0 if ok else 1


def cmd_empty(args):
    warnings = []
    root = load(args.dump)
    n = find_node(root, args.text, warnings, "空态文案")
    if n is None:
        for w in warnings:
            print("  ! %s" % w)
        emit_check("empty %s" % args.name, False, ["  空态文案找不到"])
        return 1
    eb = parse_bounds(n.get("bounds"))
    lines = ["  空态文案「%s」：%s  x1=%d" % (args.text, fmt(eb), eb[0])]
    ok = True
    if args.col_title:
        info = row_info(args.dump, args.col_title, warnings)
        if info is None:
            lines.append("  参考内容列「%s」找不到" % args.col_title)
            ok = False
        else:
            lines.append("  参考内容列「%s」x1=%d" % (args.col_title, info["title_x1"]))
            dx = eb[0] - info["title_x1"]
            lines.append("  空态 x1 - 内容列 x1 = %d px" % dx)
            if dx != 0:
                ok = False
    if args.expect_x is not None:
        lines.append("  期望 x1=%d，实际 %d" % (args.expect_x, eb[0]))
        if eb[0] != args.expect_x:
            ok = False
    for w in warnings:
        lines.append("  ! %s" % w)
    emit_check("empty %s" % args.name, ok, lines)
    return 0 if ok else 1


def cmd_firstcard(args):
    warnings = []
    normal = row_info(args.normal, args.title, warnings)
    multi = row_info(args.multi, args.title, warnings)
    if normal is None or multi is None:
        for w in warnings:
            print("  ! %s" % w)
        emit_check("firstcard %s" % args.name, False, ["  两态中缺行，无法比较"])
        return 1
    dy = multi["title_y1"] - normal["title_y1"]
    lines = [
        "  普通态 y1=%d（%s）" % (normal["title_y1"], fmt(normal["title_bounds"])),
        "  多选态 y1=%d（%s）" % (multi["title_y1"], fmt(multi["title_bounds"])),
        "  y1 差：%d px" % dy,
    ]
    ok = dy == 0
    for w in warnings:
        lines.append("  ! %s" % w)
    emit_check("firstcard %s" % args.name, ok, lines)
    return 0 if ok else 1


def cmd_scan(args):
    root = load(args.dump)
    print("%-42s %-12s %8s %8s %8s %8s" % ("文本", "class", "x1", "y1", "宽", "高"))
    cnt = 0
    for n in root.iter():
        t = text_of(n)
        if not t:
            continue
        if args.grep and args.grep not in t:
            continue
        b = parse_bounds(n.get("bounds"))
        if not b:
            continue
        print("%-42s %-12s %8d %8d %8d %8d" % (
            t[:40], (n.get("class") or "").split(".")[-1], b[0], b[1], b[2] - b[0], b[3] - b[1]))
        cnt += 1
    print("共 %d 条文本节点" % cnt)
    return 0


def cmd_config(args):
    path = args.rules
    with open(path, "r", encoding="utf-8") as f:
        rules = json.load(f)
    base = os.path.dirname(os.path.abspath(path))

    def res(p):
        return p if os.path.isabs(p) else os.path.normpath(os.path.join(base, p))

    for rule in rules.get("checks", []):
        kind = rule.get("type")
        ns = argparse.Namespace()
        try:
            if kind == "grid":
                ns.dump = res(rule["dump"])
                ns.titles = rule["titles"]
                ns.expect_x = rule.get("expect_x")
                ns.name = rule.get("name", kind)
                cmd_grid(ns)
            elif kind == "crossrow":
                ns.dump = res(rule["dump"])
                ns.titles = rule["titles"]
                ns.expect_x = rule.get("expect_x")
                ns.tol = rule.get("tol", 0)
                ns.name = rule.get("name", kind)
                cmd_crossrow(ns)
            elif kind == "crossstate":
                ns.normal = res(rule["normal"])
                ns.multi = res(rule["multi"])
                ns.title = rule["title"]
                ns.expect_x2 = rule.get("expect_x2")
                ns.expect_y_same = rule.get("expect_y_same", False)
                ns.marker = rule.get("marker")
                ns.tol_x2 = rule.get("tol_x2", 0)
                ns.allow_page_diff = rule.get("allow_page_diff", False)
                ns.name = rule.get("name", kind)
                cmd_crossstate(ns)
            elif kind == "empty":
                ns.dump = res(rule["dump"])
                ns.text = rule["text"]
                ns.col_title = rule.get("col_title")
                ns.expect_x = rule.get("expect_x")
                ns.name = rule.get("name", kind)
                cmd_empty(ns)
            elif kind == "firstcard":
                ns.normal = res(rule["normal"])
                ns.multi = res(rule["multi"])
                ns.title = rule["title"]
                ns.name = rule.get("name", kind)
                cmd_firstcard(ns)
            elif kind == "scan":
                ns.dump = res(rule["dump"])
                ns.grep = rule.get("grep")
                cmd_scan(ns)
            else:
                print("未知检查类型：%s" % kind)
                FAILS.append("unknown:%s" % kind)
        except SystemExit:
            raise
        except Exception as e:
            print("规则执行失败 %s: %s" % (rule.get("name", kind), e))
            FAILS.append(rule.get("name", str(kind)))
    print("\n================ 汇总 ================")
    for name, ok in CHECKS:
        print("  %-8s %s" % ("PASS" if ok else "FAIL", name))
    print("  %d 项检查，%d 项失败" % (len(CHECKS), len(FAILS)))
    return 0 if not FAILS else 1


# ---------------------------------------------------------------- CLI

def build_parser():
    p = argparse.ArgumentParser(
        description="列表行关系型对齐检查（跨行 / 跨态 / 空态 / 首卡）",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog=__doc__,
    )
    sub = p.add_subparsers(dest="cmd", required=True)

    g = sub.add_parser("grid", help="打印各行的 x 数值表")
    g.add_argument("dump")
    g.add_argument("--titles", nargs="+", required=True)
    g.add_argument("--expect-x", type=int, default=None)
    g.set_defaults(func=cmd_grid)

    c = sub.add_parser("crossrow", help="跨行对齐：第二列 x1 必须相等")
    c.add_argument("dump")
    c.add_argument("--titles", nargs="+", required=True)
    c.add_argument("--expect-x", type=int, default=None)
    c.add_argument("--tol", type=int, default=0)
    c.add_argument("--name", default="跨行")
    c.set_defaults(func=cmd_crossrow)

    s = sub.add_parser("crossstate", help="跨态同位：普通态 chev 与多选态勾选圈右缘一致")
    s.add_argument("normal")
    s.add_argument("multi")
    s.add_argument("--title", required=True)
    s.add_argument("--expect-x2", type=int, default=None)
    s.add_argument("--expect-y-same", action="store_true")
    s.add_argument("--name", default="跨态")
    s.add_argument("--allow-page-diff", action="store_true", help="跳过两态同页性检查")
    s.add_argument("--marker", nargs="+", default=None, help="两态都必须出现的页面标记文本（防转场帧）")
    s.add_argument("--tol-x2", type=int, default=0, help="View 右缘允许差（px）；以可见边缘为准时一般设 12（4dp）")
    s.set_defaults(func=cmd_crossstate)

    e = sub.add_parser("empty", help="空态对齐：空态文案 x1 与内容列比较")
    e.add_argument("dump")
    e.add_argument("--text", required=True)
    e.add_argument("--col-title", default=None)
    e.add_argument("--expect-x", type=int, default=None)
    e.add_argument("--name", default="空态")
    e.set_defaults(func=cmd_empty)

    f = sub.add_parser("firstcard", help="首卡 y：两态同一行 y1 相等")
    f.add_argument("normal")
    f.add_argument("multi")
    f.add_argument("--title", required=True)
    f.add_argument("--name", default="首卡")
    f.set_defaults(func=cmd_firstcard)

    sc = sub.add_parser("scan", help="列出文本节点坐标，辅助找同类行")
    sc.add_argument("dump")
    sc.add_argument("--grep", default=None)
    sc.set_defaults(func=cmd_scan)

    cf = sub.add_parser("config", help="按 rules.json 批量跑")
    cf.add_argument("rules")
    cf.set_defaults(func=cmd_config)
    return p


def main():
    args = build_parser().parse_args()
    rc = args.func(args)
    if CHECKS:
        print("\n总结：%d 项检查，%d 项 FAIL" % (len(CHECKS), len(FAILS)))
    return rc


if __name__ == "__main__":
    sys.exit(main())
