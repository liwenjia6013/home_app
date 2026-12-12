package com.home.assistant.ui.panel;

import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.data.FriendP2p;
import com.home.assistant.data.FriendSyncManager;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Ui;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 「与好友同步」页（P1，不带文件）：说明 → 发现/等待 → 输码 → 清单 → 进度 → 完成/失败。
 * 状态全部来自 FriendSyncManager；本页只负责渲染和触发，页面骨架沿用现有 Page。
 */
public final class FriendSyncPage extends Page {
    private final FriendSyncManager manager = FriendSyncManager.get();
    private final FriendSyncManager.Listener listener = this::reload;
    private boolean listening;
    private EditText codeInput;

    public FriendSyncPage(HomeActivity a) {
        super(a, "与好友同步", null, null);
    }

    @Override
    protected void build() {
        navInset();
        if (!listening) {
            manager.addListener(listener);
            listening = true;
        }
        // 承载模式徽标 + 强制改用 Wi-Fi Direct（局域网优先是默认，可手动降级）
        boolean onWifi = com.home.assistant.data.FriendLan.onWifi(act);
        boolean forced = com.home.assistant.data.FriendPrefs.forceP2p(act);
        String mode = (onWifi && !forced) ? "同一 Wi-Fi · 局域网直连" : "Wi-Fi Direct";
        LinearLayout modeRow = Ui.row();
        modeRow.setGravity(Gravity.CENTER_VERTICAL);
        modeRow.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
        modeRow.setMinimumHeight(Ui.dp(48));
        modeRow.addView(Ui.text("同步方式", 13f, Ui.INK2, false), Ui.weight(0, 1f));
        modeRow.addView(Ui.text(mode, 12f, Ui.BRAND, true));
        add(modeRow, 0);
        LinearLayout forceRow = Ui.row();
        forceRow.setGravity(Gravity.CENTER_VERTICAL);
        forceRow.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        forceRow.setMinimumHeight(Ui.dp(44));
        forceRow.addView(Ui.text("强制改用 Wi-Fi Direct", 12.5f, Ui.INK2, false), Ui.weight(0, 1f));
        com.home.assistant.ui.view.Toggle ft = new com.home.assistant.ui.view.Toggle(Ui.ctx(), forced);
        ft.setOnChange(on -> {
            com.home.assistant.data.FriendPrefs.setForceP2p(act, on);
            reload();
        });
        forceRow.addView(ft);
        forceRow.setOnClickListener(v -> ft.performClick());
        add(forceRow, 0);
        add(Ui.divider(), 6, Math.max(1, Ui.dp(1)));   // 显式 1dp：分割线不能被拉伸（Page.add 已兜底，双保险）

        FriendSyncManager.Snapshot s = manager.snapshot();
        switch (s.state) {
            case SCANNING:
                buildScanning(s);
                break;
            case CONNECTING:
                buildWaiting(s, "正在连接…", s.message);
                break;
            case CODE:
                buildCode(s);
                break;
            case PREVIEW:
                buildPreview(s);
                break;
            case SYNCING:
                buildSyncing(s);
                break;
            case DONE:
                buildDone(s);
                break;
            case FAILED:
                buildFailed(s);
                break;
            default:
                buildIdle(s);
                break;
        }
    }

    @Override
    public void onPageResume() {
        // 从系统设置授权回来：自动重检并继续，不用再点一次「发起同步」
        manager.onPageResume(act);
    }

    @Override
    public void onPermissionResult(int requestCode, boolean granted) {
        if (requestCode == FriendSyncManager.REQ_PERMISSION) {
            manager.onPermissionResult(granted);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (listening) {
            manager.removeListener(listener);
            listening = false;
        }
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onBackPressed() {
        FriendSyncManager.Snapshot s = manager.snapshot();
        if (s.state != FriendSyncManager.State.IDLE && s.state != FriendSyncManager.State.DONE
                && s.state != FriendSyncManager.State.FAILED) {
            manager.cancel();
            return false; // 取消会话后仍允许返回上一页
        }
        return false;
    }

    /* ---------------- idle ---------------- */

    private void buildIdle(FriendSyncManager.Snapshot s) {
        LinearLayout intro = Ui.card();
        intro.addView(featureRow("cloud", "不经过云端", "两台手机直连，数据不出门"));
        intro.addView(Ui.divider());
        intro.addView(featureRow("people", "两台 Android", "靠近到 10 米内，都打开这个页面"));
        intro.addView(Ui.divider());
        intro.addView(featureRow("lock", "6 位确认码", "码只在组主屏幕显示，用完即弃"));
        add(intro, 4);

        if (s.needPermission) {
            LinearLayout warn = Ui.card(Ui.TINT_WARM, 16, 16);
            TextView t = Ui.text("需要「" + (s.permissionLabel.isEmpty() ? manager.permissionLabel() : s.permissionLabel)
                    + "」权限才能发现另一台手机", 13f, Ui.INK, true);
            warn.addView(t);
            TextView sub = Ui.text("系统要求 P2P 发现必须授权；也可以改用云端同步。", 11f, Ui.INK3, false);
            sub.setPadding(0, Ui.dp(5), 0, 0);
            warn.addView(sub);
            TextView go = Ui.ghost("去系统设置里打开 ›");
            go.setGravity(Gravity.START);
            go.setPadding(0, Ui.dp(8), 0, 0);
            Ui.tap(go, v -> openAppSettings());
            warn.addView(go);
            add(warn, 12);
        }

        TextView hostBtn = primaryButton("发起同步");
        Ui.tap(hostBtn, v -> manager.startHost(act));
        add(hostBtn, 20, Ui.dp(48));

        TextView joinBtn = Ui.ghost("加入同步");
        joinBtn.setGravity(Gravity.CENTER);
        Ui.tap(joinBtn, v -> manager.startJoin(act));
        add(joinBtn, 10, Ui.dp(44));

        long last = com.home.assistant.data.FriendPrefs.lastSyncAt(act);
        TextView lastTxt = Ui.text(last == 0 ? "还没有和好友同步过"
                        : "上次好友同步 " + new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(last)),
                10.5f, Ui.INK3, false);
        lastTxt.setGravity(Gravity.CENTER);
        add(lastTxt, 14);

        TextView tip = Ui.text("同一时间只能有一个同步会话；好友同步进行时云端同步会自动让路。", 10.5f, Ui.INK3, false);
        tip.setGravity(Gravity.CENTER);
        add(tip, 8);

        TextView permLink = Ui.ghost("了解权限");
        permLink.setGravity(Gravity.CENTER);
        Ui.tap(permLink, v -> showPermissionInfo());
        add(permLink, 6, Ui.dp(40));
    }

    /* ---------------- scanning ---------------- */

    private void buildScanning(FriendSyncManager.Snapshot s) {
        add(Ui.text(s.message, 12.5f, Ui.INK2, false), 4);
        if (s.lanNote != null && !s.lanNote.isEmpty() && !s.lan) {
            TextView note = Ui.text(s.lanNote, 11f, Ui.BRAND, false);   // 「已从局域网切换到 Wi-Fi Direct」
            note.setPadding(0, Ui.dp(4), 0, 0);
            add(note, 0);
        }
        if (s.host) {
            add(Ui.text("组网成功后这里会显示 6 位确认码。", 11f, Ui.INK3, false), 10);
        } else {
            List<FriendP2p.Peer> peers = s.peers;
            if (peers == null || peers.isEmpty()) {
                LinearLayout empty = Ui.card();
                if (s.lan) {
                    // LAN 阶段：显示局域网专属说明，不出现「暂时没发现设备 / 靠近 10 米」这类 Wi-Fi Direct 说法
                    TextView lt = Ui.text("正在同一 Wi-Fi 下寻找…", 13f, Ui.INK, true);
                    empty.addView(lt);
                    TextView ls = Ui.text("确认两台手机连的是同一个 Wi-Fi，且都点了开始。10 秒没找到会自动改用 Wi-Fi Direct。",
                            11f, Ui.INK3, false);
                    ls.setPadding(0, Ui.dp(5), 0, 0);
                    ls.setLineSpacing(Ui.dp(3), 1f);
                    empty.addView(ls);
                } else {
                    TextView t = Ui.text("暂时没发现设备，确认两台手机都点了开始", 13f, Ui.INK, true);
                    empty.addView(t);
                    TextView sub = Ui.text("两台手机靠近到 10 米内，Wi-Fi 保持打开。", 11f, Ui.INK3, false);
                    sub.setPadding(0, Ui.dp(5), 0, 0);
                    empty.addView(sub);
                }
                add(empty, 14);
            } else {
                add(Ui.section("附近的手机", null), 14);
                LinearLayout list = Ui.card();
                for (int i = 0; i < peers.size(); i++) {
                    final FriendP2p.Peer p = peers.get(i);
                    LinearLayout row = Ui.row();
                    row.setPadding(0, Ui.dp(12), 0, Ui.dp(12));
                    row.addView(Ui.icon("people", 20, Ui.BRAND));
                    TextView name = Ui.text(p.name, 13.5f, Ui.INK, false);
                    name.setPadding(Ui.dp(12), 0, 0, 0);
                    row.addView(name, Ui.weight(0, 1f));
                    row.addView(Ui.icon("chev", 14, Ui.INK3));
                    Ui.tap(row, v -> manager.choosePeer(p));
                    list.addView(row);
                    if (i < peers.size() - 1) {
                        list.addView(Ui.divider());
                    }
                }
                add(list, 6);
            }
        }
        TextView cancel = Ui.ghost("取消");
        cancel.setGravity(Gravity.CENTER);
        Ui.tap(cancel, v -> manager.cancel());
        add(cancel, 24, Ui.dp(44));
    }

    /* ---------------- code ---------------- */

    private void buildCode(FriendSyncManager.Snapshot s) {
        add(Ui.text(s.message, 12.5f, Ui.INK2, false), 4);
        if (s.host) {
            LinearLayout card = Ui.card();
            TextView code = Ui.text(s.code, 34f, Ui.INK, true);
            code.setGravity(Gravity.CENTER);
            code.setLetterSpacing(0.32f);
            card.addView(code);
            TextView sub = Ui.text("让对方在「加入同步」里输入这 6 位，5 分钟内有效", 11f, Ui.INK3, false);
            sub.setGravity(Gravity.CENTER);
            sub.setPadding(0, Ui.dp(8), 0, 0);
            card.addView(sub);
            add(card, 18);
            if (!s.peerName.isEmpty()) {
                TextView peer = Ui.text(s.peerName + " 已连接", 11.5f, Ui.OK, true);
                peer.setGravity(Gravity.CENTER);
                add(peer, 10);
            }
        } else {
            LinearLayout card = Ui.card();
            codeInput = new EditText(Ui.ctx());
            codeInput.setInputType(InputType.TYPE_CLASS_NUMBER);
            codeInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f);
            codeInput.setGravity(Gravity.CENTER);
            codeInput.setHint("000000");
            codeInput.setBackground(null);
            codeInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
            card.addView(codeInput);
            add(card, 18);
            TextView confirm = primaryButton("确认");
            Ui.tap(confirm, v -> manager.submitCode(codeInput.getText().toString()));
            add(confirm, 14, Ui.dp(48));
            TextView tries = Ui.text("还可以再试 " + s.triesLeft + " 次，错满作废", 10.5f, Ui.INK3, false);
            tries.setGravity(Gravity.CENTER);
            add(tries, 8);
        }
        TextView cancel = Ui.ghost("取消");
        cancel.setGravity(Gravity.CENTER);
        Ui.tap(cancel, v -> manager.cancel());
        add(cancel, 18, Ui.dp(44));
    }

    /* ---------------- preview / syncing ---------------- */

    private void buildPreview(FriendSyncManager.Snapshot s) {
        LinearLayout card = Ui.card();
        card.addView(Ui.kvRow("将发送", s.send + " 条"));
        card.addView(Ui.divider());
        card.addView(Ui.kvRow("将接收", s.receive + " 条"));
        card.addView(Ui.divider());
        card.addView(Ui.kvRow("两边都改过", s.conflicts + " 条 · 按修改时间取较新"));
        add(card, 6);
        String mergeLine = com.home.assistant.data.friend.FriendText.memberMergeLine(s.memberMerges);
        if (!mergeLine.isEmpty()) {
            LinearLayout merge = Ui.card(Ui.TINT_WARM, 16, 14);
            TextView mt = Ui.text(mergeLine, 12.5f, Ui.INK, false);
            mt.setLineSpacing(Ui.dp(3), 1f);
            merge.addView(mt);
            TextView msub = Ui.text("同名视为同一个人，合并后不可撤销；可同步完在成员页改名或删除。",
                    10.5f, Ui.INK3, false);
            msub.setPadding(0, Ui.dp(5), 0, 0);
            merge.addView(msub);
            add(merge, 10);
        }
        TextView note = Ui.text("本期只同步成员、备忘、账单、提醒、合同、证件、福利卡、房产信息，不含原文件。",
                10.5f, Ui.INK3, false);
        note.setLineSpacing(Ui.dp(3), 1f);
        add(note, 12);
        if (s.host) {
            add(Ui.text("对方确认后会自动开始同步。", 12f, Ui.INK2, false), 18);
        } else {
            TextView go = primaryButton("开始同步");
            Ui.tap(go, v -> manager.confirmSync());
            add(go, 20, Ui.dp(48));
        }
        TextView cancel = Ui.ghost("取消");
        cancel.setGravity(Gravity.CENTER);
        Ui.tap(cancel, v -> manager.cancel());
        add(cancel, 12, Ui.dp(44));
    }

    private void buildSyncing(FriendSyncManager.Snapshot s) {
        LinearLayout card = Ui.card();
        TextView t = Ui.text(s.stage.isEmpty() ? s.message : s.stage, 13f, Ui.INK, true);
        card.addView(t);
        TextView sub = Ui.text("记录先在内存合并，两端确认后才落盘；中途取消不会改动本机数据。", 10.5f, Ui.INK3, false);
        sub.setPadding(0, Ui.dp(6), 0, 0);
        sub.setLineSpacing(Ui.dp(3), 1f);
        card.addView(sub);
        add(card, 6);
        TextView cancel = Ui.ghost("取消同步");
        cancel.setGravity(Gravity.CENTER);
        Ui.tap(cancel, v -> manager.cancel());
        add(cancel, 24, Ui.dp(44));
    }

    /* ---------------- done / failed ---------------- */

    private void buildDone(FriendSyncManager.Snapshot s) {
        LinearLayout card = Ui.card();
        TextView t = Ui.text("同步完成", 16f, Ui.OK, true);
        card.addView(t);
        card.addView(Ui.kvRow("收到", s.receive + " 条"));
        card.addView(Ui.divider());
        card.addView(Ui.kvRow("发出", s.send + " 条"));
        card.addView(Ui.divider());
        card.addView(Ui.kvRow("删除", s.deleted + " 条"));
        add(card, 6);
        TextView done = primaryButton("完成");
        Ui.tap(done, v -> {
            manager.reset();
            act.pop();
        });
        add(done, 20, Ui.dp(48));
    }

    private void buildFailed(FriendSyncManager.Snapshot s) {
        LinearLayout card = Ui.card(Ui.TINT_WARM, 16, 16);
        card.addView(Ui.text("这次没有同步成功", 14f, Ui.DANGER, true));
        TextView sub = Ui.text(s.error, 11.5f, Ui.INK2, false);
        sub.setPadding(0, Ui.dp(6), 0, 0);
        sub.setLineSpacing(Ui.dp(3), 1f);
        card.addView(sub);
        add(card, 6);

        TextView retry = primaryButton("重试");
        Ui.tap(retry, v -> {
            boolean wasHost = s.host;
            manager.reset();
            if (wasHost) {
                manager.startHost(act);
            } else {
                manager.startJoin(act);
            }
        });
        add(retry, 18, Ui.dp(48));
        TextView back = Ui.ghost("返回");
        back.setGravity(Gravity.CENTER);
        Ui.tap(back, v -> {
            manager.reset();
            act.pop();
        });
        add(back, 10, Ui.dp(44));
        TextView tip = Ui.text("也可以改用「同步设置」里的云端同步。", 10.5f, Ui.INK3, false);
        tip.setGravity(Gravity.CENTER);
        add(tip, 14);
    }

    /* ---------------- 组件 ---------------- */

    private void buildWaiting(FriendSyncManager.Snapshot s, String title, String message) {
        LinearLayout card = Ui.card();
        card.addView(Ui.text(title, 13f, Ui.INK, true));
        TextView sub = Ui.text(message, 11f, Ui.INK3, false);
        sub.setPadding(0, Ui.dp(6), 0, 0);
        card.addView(sub);
        add(card, 6);
        TextView cancel = Ui.ghost("取消");
        cancel.setGravity(Gravity.CENTER);
        Ui.tap(cancel, v -> manager.cancel());
        add(cancel, 20, Ui.dp(44));
    }

    private LinearLayout featureRow(String icon, String title, String sub) {
        LinearLayout row = Ui.row();
        row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
        row.addView(Ui.iconTile(icon, 34, Ui.TINT_WARM, Ui.BRAND));
        LinearLayout col = Ui.col();
        TextView t = Ui.text(title, 13f, Ui.INK, true);
        col.addView(t);
        TextView s = Ui.text(sub, 10.5f, Ui.INK3, false);
        s.setPadding(0, Ui.dp(3), 0, 0);
        col.addView(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = Ui.dp(12);
        row.addView(col, lp);
        return row;
    }

    private TextView primaryButton(String label) {
        TextView b = Ui.pill(label, true);
        b.setGravity(Gravity.CENTER);
        return b;
    }

    /** 说明页底部「了解权限」：讲清用途，不承诺不需要的能力。 */
    private void showPermissionInfo() {
        Overlay.confirm(act, "需要什么权限？",
                "只用来发现附近另一台手机、建立 Wi-Fi Direct 直连：\n"
                        + "· Android 13 及以上：「附近设备」\n"
                        + "· Android 12 及以下：位置信息（系统限制，仅用于 Wi-Fi 扫描）\n\n"
                        + "App 不联网、不读取也不会上传你的地理位置；同步走两台手机之间的直连。",
                "知道了", false, () -> {
                });
    }

    private void openAppSettings() {
        try {
            act.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + act.getPackageName())));
        } catch (Exception e) {
            Overlay.toast(act, "打开系统设置失败，请手动到设置里授权");
        }
    }
}
