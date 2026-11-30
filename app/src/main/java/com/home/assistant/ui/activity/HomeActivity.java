package com.home.assistant.ui.activity;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.R;
import com.home.assistant.data.Data;
import com.home.assistant.data.Store;
import com.home.assistant.ui.panel.ArchivePages;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.install(getApplicationContext());
        Store.load(this);

        FrameLayout root = new FrameLayout(this);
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
        showTab(0);
        lockGate();
    }

    // ponytail: 只用系统 KeyguardManager，不引 androidx.biometric；没设锁屏的设备直接跳过
    private void lockGate() {
        if (!Data.on("fingerprint", true)) {
            return;
        }
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        android.content.Intent i = km != null && km.isKeyguardSecure()
                ? km.createConfirmDeviceCredentialIntent("家庭小管家", "验证指纹或锁屏密码") : null;
        if (i != null) {
            startActivityForResult(i, REQ_LOCK);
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
    }

    public void pushUp(Page p) {
        extra.add(p);
        p.render();
        content.addView(p, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setNavVisible(false, true);
        p.fromBottom = true;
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
                }
            }
        };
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
        }
        setNavVisible(true, true);
    }

    public boolean canPop() {
        return !extra.isEmpty();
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
    protected void onPause() {
        super.onPause();
        Store.save(this);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_LOCK) {
            if (resultCode != RESULT_OK) {
                finishAffinity();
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
            pop();
            return;
        }
        if (tab != 0) {
            showTab(0);
            return;
        }
        super.onBackPressed();
    }
}
