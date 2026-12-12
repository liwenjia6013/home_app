package com.home.assistant.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.R;
import com.home.assistant.data.AppLock;
import com.home.assistant.data.Data;
import com.home.assistant.data.Notify;
import com.home.assistant.data.Store;
import com.home.assistant.ui.panel.ArchivePages;
import com.home.assistant.ui.panel.LockPages;
import com.home.assistant.ui.panel.MemberPages;
import com.home.assistant.ui.panel.Page;
import com.home.assistant.ui.panel.ReminderPages;
import com.home.assistant.ui.panel.SettingPages;
import com.home.assistant.ui.view.IconView;
import com.home.assistant.ui.view.Motion;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Ui;

import java.util.ArrayList;

public class HomeActivity extends Activity {
    /** 底部导航：高 70 + 底距 16（Tab 页浮条避让用，与 buildNav/onCreate 的 nlp 一致）。 */
    public static final int NAV_HEIGHT_DP = 70;
    public static final int NAV_BOTTOM_MARGIN_DP = 16;
    private static final String[] NAV_LABEL = {"档案", "提醒", "成员", "设置"};
    private static final String[] NAV_ICON = {"folder", "bell", "people", "settings"};
    private static final int REQ_LOCK = 4000;

    private FrameLayout content;
    private FrameLayout navBar;
    private View navIndicator;
    private final IconView[] navIcons = new IconView[4];
    private final TextView[] navTexts = new TextView[4];
    private final Page[] tabs = new Page[4];
    private final ArrayList<Page> extra = new ArrayList<>();
    private int tab = -1;
    // C1：本次会话是否已通过锁屏验证。切后台（onPause）就作废，回到前台要重验。
    private boolean unlocked = false;
    /** 离开 App 的时间（单调时钟）；回来时 < LOCK_GRACE_MS 免验，≥ 超时再验证。 */
    private long pausedAt = 0;
    /** 指纹/密码免验宽限期：5 分钟，写死不做设置项。 */
    private static final long LOCK_GRACE_MS = 5 * 60 * 1000L;
    // 验证界面正在前台时不要再发一次，否则从验证页回来会自我循环。
    private boolean gatePending = false;
    private boolean firstResume = true;
    // 通知权限的「主动问一次」每个进程只检查一次，避免冒烟/切页过程中突然弹系统框
    private boolean notifyAskChecked = false;
    // 记录上一次看到的通知可用状态，只在真的变了才刷新当前页（避免每次回前台都重建列表）。
    private boolean notifyAllowed;
    private FrameLayout root;
    private FrameLayout lockView;
    private boolean forgotPending;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.install(getApplicationContext());
        Store.load(this);

        root = new FrameLayout(this);
        root.setBackgroundResource(R.drawable.bg_page);

        content = new FrameLayout(this);
        root.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        navBar = buildNav();
        FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(70), Gravity.BOTTOM);
        nlp.leftMargin = Ui.dp(14);
        nlp.rightMargin = Ui.dp(14);
        nlp.bottomMargin = Ui.dp(16);
        root.addView(navBar, nlp);

        setContentView(root);
        // 小组件点击带 tab extra 进来，落在对应 Tab（默认档案 0，小组件传 1=提醒）
        int startTab = getIntent().getIntExtra("tab", 0);
        showTab(startTab >= 0 && startTab < 4 ? startTab : 0);
        notifyAllowed = Notify.allowed(this);
        // 启动时也要重排：闹钟只在内存里排着，进程被杀后就会丢，下次进来补上最近一条。
        Notify.reschedule(this);
        lockGate();
    }

    // 门禁按验证方式分流：关闭 / 手机锁屏验证（统一 KeyguardManager 系统凭证）/ 6 位密码。
    private void lockGate() {
        int mode = AppLock.mode(this);
        if (mode == AppLock.MODE_OFF) {
            unlocked = true;
            return;
        }
        if (mode == AppLock.MODE_KEYGUARD) {
            keyguardGate();
            return;
        }
        if (!AppLock.hasPin(this)) {
            unlocked = true;
            return;
        }
        showPinLock();
    }

    private void keyguardGate() {
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (km == null || !km.isKeyguardSecure()) {
            // 无锁屏直接放行，避免把用户锁在门外
            unlocked = true;
            return;
        }
        // 用系统凭证弹窗：现代系统会自动给出指纹/人脸/锁屏密码，26–27 只有 PIN/图案
        android.content.Intent i = km.createConfirmDeviceCredentialIntent("家庭小管家", "验证指纹、人脸或锁屏密码");
        gatePending = true;
        startActivityForResult(i, REQ_LOCK);
    }

    private void showPinLock() {
        if (lockView != null) {
            return;
        }
        lockView = LockPages.pinLock(this, new LockPages.Callback() {
            @Override public void onUnlock() {
                root.removeView(lockView);
                lockView = null;
                onGateSuccess();
            }
            @Override public void onQuit() {
                finishAffinity();
            }
            @Override public void onForgot() {
                forgotPin();
            }
        });
        root.addView(lockView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void forgotPin() {
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (km == null || !km.isKeyguardSecure()) {
            Overlay.confirm(this, "无法用锁屏验证重置", "本机没有锁屏，忘记密码只能卸载重装，本机数据会一起删除。", "知道了", false, () -> {});
            return;
        }
        Overlay.confirm(this, "用手机锁屏验证重置？", "验证通过后可以重新设置 6 位密码，数据不会被清空。", "去验证", true, () -> {
            forgotPending = true;
            startActivityForResult(km.createConfirmDeviceCredentialIntent("家庭小管家", "验证指纹或锁屏密码"), REQ_LOCK);
        });
    }

    private void onGateSuccess() {
        unlocked = true;
        pausedAt = SystemClock.elapsedRealtime();
        if (tab >= 0 && tabs[tab] != null && extra.isEmpty()) {
            tabs[tab].reload();
        }
    }

    private FrameLayout buildNav() {
        final FrameLayout bar = new FrameLayout(this);
        bar.setBackground(Ui.bg(Ui.CARD, 22));
        bar.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));

        navIndicator = new View(this);
        navIndicator.setBackground(Ui.bg(Ui.BRAND, 19));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT);
        ilp.leftMargin = Ui.dp(2);
        bar.addView(navIndicator, ilp);

        LinearLayout row = Ui.row();
        row.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout item = Ui.col();
            item.setGravity(Gravity.CENTER);
            IconView icon = Ui.icon(NAV_ICON[i], 19, Ui.INK3);
            TextView label = Ui.text(NAV_LABEL[i], 10.5f, Ui.INK3, true);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, Ui.dp(4), 0, 0);
            navIcons[i] = icon;
            navTexts[i] = label;
            item.addView(icon);
            item.addView(label);
            item.setOnClickListener(v -> {
                showTab(idx);
            });
            row.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        bar.addView(row);
        bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            placeIndicator(false);
        });
        return bar;
    }

    private void placeIndicator(boolean animate) {
        int w = navBar.getWidth() - navBar.getPaddingLeft() - navBar.getPaddingRight();
        if (w <= 0) {
            return;
        }
        int cell = w / 4;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) navIndicator.getLayoutParams();
        lp.width = cell - Ui.dp(4);
        lp.leftMargin = Ui.dp(2) + navBar.getPaddingLeft();
        navIndicator.setLayoutParams(lp);
        float x = (tab < 0 ? 0 : tab) * cell;
        if (animate) {
            navIndicator.animate().translationX(x).setDuration(280).setInterpolator(Motion.SPRING).start();
        } else {
            navIndicator.setTranslationX(x);
        }
    }

    private void selectNav(int index) {
        for (int i = 0; i < 4; i++) {
            boolean on = i == index;
            navIcons[i].setTint(on ? 0xFFFFFFFF : Ui.INK3);
            navTexts[i].setTextColor(on ? 0xFFFFFFFF : Ui.INK3);
        }
        placeIndicator(true);
    }

    public void showTab(int index) {
        if (index == tab && extra.isEmpty()) {
            return;
        }
        extra.clear();
        content.removeAllViews();
        if (tabs[index] == null) {
            switch (index) {
                case 0:
                    tabs[index] = new ArchivePages.Home(this);
                    break;
                case 1:
                    tabs[index] = new ReminderPages.Reminders(this);
                    break;
                case 2:
                    tabs[index] = new MemberPages.Members(this);
                    break;
                default:
                    tabs[index] = new SettingPages.Setup(this);
                    break;
            }
            tabs[index].render();
        } else {
            tabs[index].reload();
        }
        tab = index;
        content.addView(tabs[index], new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        tabs[index].setTranslationX(0f);
        Motion.fadeIn(tabs[index], 200);
        selectNav(index);
        setNavVisible(true, false);
    }

    public void push(Page p) {
        extra.add(p);
        p.render();
        final View under = content.getChildCount() > 0 ? content.getChildAt(content.getChildCount() - 1) : null;
        content.addView(p, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setNavVisible(false, true);
        Motion.pushStack(p, under, content.getWidth() > 0 ? content.getWidth() : Ui.dp(360));
        p.onShown();
    }

    public void pushUp(Page p) {
        extra.add(p);
        p.render();
        content.addView(p, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setNavVisible(false, true);
        p.fromBottom = true;
        p.onShown();
        if (p.noTransition) {
            return;  // 无转场：直接切到新页，不设 translationY、不动画
        }
        p.setTranslationY(Ui.dp(600));
        p.animate().translationY(0f).setDuration(300).setInterpolator(Motion.EASE).start();
    }

    public void pop() {
        if (extra.isEmpty()) {
            return;
        }
        final Page p = extra.remove(extra.size() - 1);
        final boolean toTab = extra.isEmpty();
        final View under = toTab ? (tab >= 0 ? tabs[tab] : null)
                : extra.get(extra.size() - 1);

        final Runnable after = () -> {
            content.removeView(p);
            if (toTab) {
                setNavVisible(true, false);
                if (tab >= 0 && tabs[tab] != null) {
                    tabs[tab].reload();
                    tabs[tab].onShown();
                }
            } else if (under instanceof Page) {
                ((Page) under).onShown();
            }
        };
        if (p.noTransition) {
            after.run();  // 无转场：立即移除，不播滑出动画
            return;
        }
        if (p.fromBottom) {
            Motion.popDown(p, after);
        } else {
            Motion.popStack(p, under, content.getWidth() > 0 ? content.getWidth() : Ui.dp(360), after);
        }
    }

    public void popToTab() {
        while (!extra.isEmpty()) {
            Page p = extra.remove(extra.size() - 1);
            content.removeView(p);
        }
        if (tab >= 0 && tabs[tab] != null) {
            tabs[tab].setTranslationX(0f);
            tabs[tab].onShown();
        }
        setNavVisible(true, true);
    }

    public boolean canPop() {
        return !extra.isEmpty();
    }

    /** 刷新当前栈顶页：删除后 pop 回列表页时主动刷新（toTab 分支只刷 tab，不刷 push 出来的列表页）。 */
    public void reloadTop() {
        if (!extra.isEmpty()) {
            extra.get(extra.size() - 1).reload();
        }
    }

    private void setNavVisible(final boolean show, final boolean instant) {
        navBar.animate().cancel();
        if (show) {
            navBar.setVisibility(View.VISIBLE);
            if (instant) {
                navBar.setAlpha(1f);
                navBar.setTranslationY(0f);
            } else {
                navBar.animate().alpha(1f).translationY(0f).setDuration(240).setInterpolator(Motion.EASE).start();
            }
        } else if (instant) {
            navBar.setAlpha(0f);
            navBar.setVisibility(View.GONE);
        } else {
            navBar.animate().alpha(0f).translationY(Ui.dp(28)).setDuration(180).setInterpolator(Motion.EASE)
                    .withEndAction(() -> {
                        navBar.setVisibility(View.GONE);
                    }).start();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        int t = intent.getIntExtra("tab", -1);
        if (t >= 0 && t < 4) {
            showTab(t);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 页面级 onResume：从系统设置授权返回时要能自动重检权限/刷新状态
        View topPage = content.getChildAt(content.getChildCount() - 1);
        if (topPage instanceof Page) {
            ((Page) topPage).onPageResume();
        }
        // 自动同步：进前台触发（距上次成功 ≥30s、开关开、Wi-Fi 策略满足时才会真正跑）。
        // 必须放在 firstResume 分支之前：冷启动首帧也要能触发一次，否则杀进程重开永远不同步。
        com.home.assistant.data.AutoSync.onForeground(this);
        // 首次启动由 onCreate 里的 lockGate() 负责，这里跳过，避免一进来就弹两次。
        if (firstResume) {
            firstResume = false;
            askNotifyOnce();
            return;
        }
        boolean now = Notify.allowed(this);
        if (now != notifyAllowed) {
            notifyAllowed = now;
            if (tab >= 0 && tabs[tab] != null && extra.isEmpty()) {
                tabs[tab].reload();
            }
        }
        if (gatePending) {
            return;
        }
        // 5 分钟免验：已验过证、且离开 < LOCK_GRACE_MS 才放行；否则作废验证重新走锁屏门
        if (!unlocked || SystemClock.elapsedRealtime() - pausedAt >= LOCK_GRACE_MS) {
            unlocked = false;
            lockGate();
            return;
        }
        askNotifyOnce();
    }

    /** 首次进入（或过完锁屏门禁）时，有可排期提醒就主动申请一次通知权限；本进程只查一次，跨进程靠 Notify 的 asked 标记。 */
    private void askNotifyOnce() {
        if (notifyAskChecked || gatePending) {
            return;
        }
        notifyAskChecked = true;
        Notify.askOnFirstRun(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        Store.save(this);
        // 记离开时刻：回来时 < 5 分钟免验，≥ 5 分钟才重新验证（不再每次离开都作废）
        pausedAt = SystemClock.elapsedRealtime();
        // 保存完再排期：所有改动都已落到 Data，这里算出来的下一条才是最新的。
        Notify.reschedule(this);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == com.home.assistant.data.FriendSyncManager.REQ_PERMISSION) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            View top = content.getChildAt(content.getChildCount() - 1);
            if (top instanceof Page) {
                ((Page) top).onPermissionResult(requestCode, granted);
            }
            return;
        }
        if (requestCode == ArchivePages.REQ_WATERMARK_STORAGE) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            View top = content.getChildAt(content.getChildCount() - 1);
            if (top instanceof Page) {
                ((Page) top).onPermissionResult(requestCode, granted);
            }
            return;
        }
        if (requestCode != Notify.REQ_NOTIFICATIONS) {
            return;
        }
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (!granted) {
            // 拒绝不阻断使用：按钮文字变成「点此重新开启」，提醒本身仍然排着，开了通知就恢复
            Overlay.toast(this, "通知未开启，提醒不会弹出；可在设置里重新开启");
        }
        notifyAllowed = Notify.allowed(this);
        if (tab >= 0 && tabs[tab] != null && extra.isEmpty()) {
            tabs[tab].reload();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_LOCK) {
            gatePending = false;
            if (resultCode != RESULT_OK) {
                if (forgotPending) {
                    forgotPending = false;
                } else {
                    finishAffinity();
                }
                return;
            }
            if (forgotPending) {
                forgotPending = false;
                // 忘记密码重置：移除锁屏，进「设置 6 位密码」
                if (lockView != null) {
                    root.removeView(lockView);
                    lockView = null;
                }
                unlocked = true;
                pausedAt = SystemClock.elapsedRealtime();
                push(new LockPages.SetPin(this, null));
            } else {
                onGateSuccess();
            }
            return;
        }
        View top = content.getChildAt(content.getChildCount() - 1);
        if (top instanceof Page) {
            ((Page) top).onResult(requestCode, resultCode, data);
        }
    }

    @Override
    public void onBackPressed() {
        if (Overlay.dismissTop(this)) {
            return;
        }
        if (!extra.isEmpty()) {
            Page top = extra.get(extra.size() - 1);
            if (top.onBackPressed()) {
                return;
            }
            pop();
            return;
        }
        if (tab != 0) {
            if (tabs[tab] != null && tabs[tab].onBackPressed()) {
                return;
            }
            showTab(0);
            return;
        }
        super.onBackPressed();
    }
}
