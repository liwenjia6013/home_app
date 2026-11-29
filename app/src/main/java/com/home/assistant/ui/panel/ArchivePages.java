package com.home.assistant.ui.panel;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.R;
import com.home.assistant.data.Data;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.IconView;
import com.home.assistant.ui.view.Motion;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Toggle;
import com.home.assistant.ui.view.Ui;

public final class ArchivePages {
    private ArchivePages() {
    }

    static void uploadSheet(final HomeActivity act) {
        Overlay.sheet(act, "添加档案文件 · 支持 PDF / 图片，单个不超过 20 MB",
                new String[]{"拍照上传", "从相册选择", "从文件选择", "扫描证件"},
                new String[]{"camera", "image", "file", "shield"},
                index -> {
                    String[] names = {"拍照上传", "从相册选择", "从文件选择", "扫描证件"};
                    Overlay.toast(act, "已打开" + names[index]);
                });
    }

    public static class Home extends Page {
        public Home(HomeActivity a) {
            super(a);
        }

        @Override
        protected void build() {
            navInset();

            LinearLayout head = Ui.row();
            LinearLayout left = Ui.col();
            left.addView(Ui.text("1 处房产 · 3 份合同 · " + Data.CERTS.size() + " 份证件", 11f, Ui.INK3, false));
            TextView t = Ui.title("家庭档案", 24f);
            t.setPadding(0, Ui.dp(6), 0, 0);
            left.addView(t);
            head.addView(left, Ui.weight(0, 1f));
            View avatar = Ui.circle(R.drawable.family, 46);
            avatar.setOnClickListener(v -> {
                Overlay.toast(act, "家庭只有这一个 · 头像仅作标识");
            });
            head.addView(avatar);
            add(head, 12);

            add(Ui.pair(
                    gridCard("folder", Ui.TINT_WARM, "房产档案", "89.6㎡ · 三室两厅", v -> {
                        act.push(new Property(act, 0));
                    }),
                    gridCard("file", Ui.TINT_SAGE, "合同文件", Data.CONTRACTS.size() + " 份 · 含保修条款", v -> {
                        act.push(new Property(act, 1));
                    })), 16);

            add(Ui.pair(
                    gridCard("shield", Ui.TINT_SAND, "证件资料", Data.CERTS.size() + " 份 · 产证/契税/收据", v -> {
                        act.push(new Property(act, 2));
                    }),
                    gridCard("pin", Ui.TINT_CLAY, "家庭备忘", Data.NOTES.size() + " 条 · " + Data.pinnedCount() + " 条置顶", v -> {
                        act.push(new NotePages.Notes(act));
                    })), 12);

            LinearLayout updates = Ui.titledCard("最近更新", "谁动了哪份档案");
            for (int i = 0; i < Data.UPDATES.size(); i++) {
                final Data.Update u = Data.UPDATES.get(i);
                LinearLayout row = Ui.row();
                row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
                row.addView(Ui.initials(u.who, 30));
                LinearLayout col = Ui.col();
                TextView line = Ui.text(u.who + " · " + u.what, 12f, Ui.INK, false);
                col.addView(line);
                TextView time = Ui.text(u.when, 10.5f, Ui.INK3, false);
                time.setPadding(0, Ui.dp(3), 0, 0);
                col.addView(time);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = Ui.dp(10);
                row.addView(col, lp);
                row.addView(Ui.icon("chev", 14, Ui.INK3));
                Ui.tap(row, v -> {
                    Data.Note target = null;
                    for (Data.Note n : Data.NOTES) {
                        if (u.what.contains(n.title)) {
                            target = n;
                            break;
                        }
                    }
                    if (target != null) {
                        act.push(new NotePages.NoteDetail(act, target));
                    } else {
                        Overlay.toast(act, "该文件已归档到房产档案");
                    }
                });
                updates.addView(row);
                if (i < Data.UPDATES.size() - 1) {
                    updates.addView(Ui.divider());
                }
            }
            add(updates, 16);

            LinearLayout addr = Ui.card();
            LinearLayout arow = Ui.row();
            arow.addView(Ui.iconTile("home", 36, Ui.TINT_WARM, Ui.BRAND));
            LinearLayout acol = Ui.col();
            acol.addView(Ui.text("家庭住址", 10.5f, Ui.INK3, false));
            TextView av = Ui.text(Data.ADDRESS, 13f, Ui.INK, false);
            av.setLineSpacing(Ui.dp(4), 1f);
            av.setPadding(0, Ui.dp(5), 0, 0);
            acol.addView(av);
            TextView note = Ui.text("产权地址 · 与购房合同一致", 10.5f, Ui.INK3, false);
            note.setPadding(0, Ui.dp(6), 0, 0);
            acol.addView(note);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            arow.addView(acol, lp);
            arow.addView(Ui.icon("copy", 17, Ui.INK3));
            addr.addView(arow);
            final View addrCard = addr;
            Ui.tap(addr, v -> {
                Overlay.copy(act, Data.ADDRESS, "已复制家庭住址");
                addrCard.animate().scaleX(1.02f).scaleY(1.02f).setDuration(120).withEndAction(() -> {
                    addrCard.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(Motion.SPRING).start();
                }).start();
            });
            add(addr, 16);
        }

        private View gridCard(String icon, int tintBg, String title, String sub, View.OnClickListener l) {
            LinearLayout c = Ui.card(Ui.CARD, 16, 16);
            c.addView(Ui.iconTile(icon, 36, tintBg, Ui.INK));
            TextView t = Ui.title(title, 15f);
            t.setPadding(0, Ui.dp(14), 0, 0);
            c.addView(t);
            TextView s = Ui.text(sub, 11f, Ui.INK3, false);
            s.setPadding(0, Ui.dp(5), 0, 0);
            c.addView(s);
            Ui.tap(c, l);
            return c;
        }
    }

    public static class Property extends Page {
        private final int focus;
        private LinearLayout contractGroup;
        private LinearLayout certGroup;

        public Property(HomeActivity a, int focus) {
            super(a, "房产档案", "上传文件", null);
            this.focus = focus;
        }

        @Override
        protected void build() {
            setRightAction(() -> {
                uploadSheet(act);
            });
            TextView sub = Ui.text("1 处房产 · " + Data.CONTRACTS.size() + " 份合同 · " + Data.CERTS.size() + " 份证件", 11f, Ui.INK3, false);
            add(sub, 2);

            LinearLayout house = Ui.card();
            LinearLayout r = Ui.row();
            r.addView(Ui.rounded(R.drawable.property, 84, 60, 12));
            LinearLayout col = Ui.col();
            col.addView(Ui.title(Data.HOUSE, 15.5f));
            TextView meta = Ui.text(Data.HOUSE_META, 11.5f, Ui.INK2, false);
            meta.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(meta);
            TextView no = Ui.text(Data.CERT_NO, 10.5f, Ui.INK3, false);
            no.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(no);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            r.addView(col, lp);
            r.addView(Ui.icon("chev", 15, Ui.INK3));
            house.addView(r);
            Ui.tap(house, v -> {
                act.push(new PropertyInfo(act));
            });
            add(house, 12);

            contractGroup = Ui.titledCard("合同文件", Data.CONTRACTS.size() + " 份");
            for (int i = 0; i < Data.CONTRACTS.size(); i++) {
                final Data.Doc d = Data.CONTRACTS.get(i);
                LinearLayout row = docRow(d, "file");
                Ui.tap(row, v -> {
                    act.push(new MemberPages.FilePreview(act, d.name, d.meta));
                });
                contractGroup.addView(row);
                if (i < Data.CONTRACTS.size() - 1) {
                    contractGroup.addView(Ui.divider());
                }
            }
            add(contractGroup, 16);

            certGroup = certGrid();
            add(certGroup, 12);
            if (focus > 0) {
                focusGroup(focus == 1 ? contractGroup : certGroup);
            }
        }

        private LinearLayout docRow(final Data.Doc d, String icon) {
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            row.addView(Ui.iconTile(icon, 34, Ui.TINT_SAND, Ui.INK2));
            LinearLayout col = Ui.col();
            col.addView(Ui.text(d.name, 13.5f, Ui.INK, true));
            TextView meta = Ui.text(d.meta, 10.5f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(meta);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 14, Ui.INK3));
            return row;
        }

        private LinearLayout certGrid() {
            LinearLayout wrap = Ui.col();
            for (int i = 0; i < Data.CERTS.size(); i += 2) {
                final Data.Doc a = Data.CERTS.get(i);
                LinearLayout c1 = certCard(a);
                LinearLayout c2 = i + 1 < Data.CERTS.size() ? certCard(Data.CERTS.get(i + 1)) : null;
                LinearLayout pair = Ui.pair(c1, c2);
                if (i > 0) {
                    pair.setPadding(0, Ui.dp(12), 0, 0);
                }
                wrap.addView(pair);
            }
            return wrap;
        }

        private LinearLayout certCard(final Data.Doc d) {
            LinearLayout c = Ui.card(Ui.CARD, 16, 16);
            c.addView(Ui.iconTile("shield", 32, Ui.TINT_WARM, Ui.BRAND));
            TextView t = Ui.text(d.name, 13f, Ui.INK, true);
            t.setPadding(0, Ui.dp(12), 0, 0);
            c.addView(t);
            TextView s = Ui.text(d.meta, 10.5f, Ui.INK3, false);
            s.setPadding(0, Ui.dp(4), 0, 0);
            c.addView(s);
            Ui.tap(c, v -> {
                act.push(new Cert(act, d));
            });
            return c;
        }
    }

    public static class Cert extends Page {
        private final Data.Doc cert;

        public Cert(HomeActivity a, Data.Doc cert) {
            super(a, cert.name, "上传文件", null);
            this.cert = cert;
        }

        @Override
        protected void build() {
            setRightAction(() -> {
                uploadSheet(act);
            });
            FrameLayout preview = new FrameLayout(Ui.ctx());
            preview.setBackground(Ui.bg(Ui.TINT_SAND, 18));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(230));
            preview.setLayoutParams(plp);
            IconView doc = Ui.icon("file", 54, Ui.INK3);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(Ui.dp(54), Ui.dp(54), Gravity.CENTER);
            dlp.bottomMargin = Ui.dp(14);
            preview.addView(doc, dlp);
            TextView hint = Ui.text("轻点放大 · 共 1 张", 11f, Ui.INK3, false);
            FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            hlp.bottomMargin = Ui.dp(18);
            preview.addView(hint, hlp);
            Ui.tap(preview, v -> {
                Overlay.toast(act, "全屏预览 · 支持双指缩放");
            });
            add(preview, 4);

            add(Ui.section("证件信息", null), 8);
            LinearLayout info = Ui.card();
            info.addView(Ui.kvRow("证件类型", cert.name));
            info.addView(Ui.divider());
            info.addView(Ui.kvRow("权证号", "浙(2019) 第 0231886 号"));
            info.addView(Ui.divider());
            info.addView(Ui.kvRow("存档日期", "2019 年 6 月"));
            info.addView(Ui.divider());
            info.addView(Ui.kvRow("有效期", "长期有效"));
            add(info);

            add(Ui.section("到期提醒", null), 8);
            LinearLayout remind = Ui.card();
            LinearLayout row = Ui.row();
            LinearLayout col = Ui.col();
            col.addView(Ui.text("证件到期提醒", 13.5f, Ui.INK, true));
            TextView sub = Ui.text("开启后，到期前 30 天提醒全家人", 10.5f, Ui.INK3, false);
            sub.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(sub);
            row.addView(col, Ui.weight(0, 1f));
            row.addView(new Toggle(Ui.ctx(), false));
            remind.addView(row);
            add(remind);

            LinearLayout actions = Ui.row();
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, Ui.dp(42), 1f);
            lp1.rightMargin = Ui.dp(10);
            TextView down = Ui.ghost("下载");
            down.setGravity(Gravity.CENTER);
            actions.addView(down, lp1);
            TextView share = Ui.ghost("分享");
            share.setGravity(Gravity.CENTER);
            actions.addView(share, new LinearLayout.LayoutParams(0, Ui.dp(42), 1f));
            Ui.tap(down, v -> {
                Overlay.toast(act, "已保存到「下载」");
            });
            Ui.tap(share, v -> {
                Overlay.toast(act, "已唤起系统分享");
            });
            add(actions, 18);
        }
    }

    public static class PropertyInfo extends Page {
        private EditText name;
        private EditText room;
        private EditText area;
        private EditText layout;

        public PropertyInfo(HomeActivity a) {
            super(a, "房产信息", "保存", null);
        }

        @Override
        protected void build() {
            setRightAction(() -> {
                save();
            });
            TextView head = Ui.text("房号与权证号修改后需重新上传凭证，审核通过才生效。", 11f, Ui.INK3, false);
            head.setLineSpacing(Ui.dp(3), 1f);
            add(head, 4);

            LinearLayout card = Ui.card();
            name = new EditText(Ui.ctx());
            room = new EditText(Ui.ctx());
            area = new EditText(Ui.ctx());
            layout = new EditText(Ui.ctx());
            card.addView(Ui.fieldRow("小区名称", "文三家园", "必填", name));
            card.addView(Ui.divider());
            card.addView(Ui.fieldRow("房号", "3 幢 2 单元 1201", "", room));
            card.addView(Ui.divider());
            card.addView(Ui.fieldRow("建筑面积", "89.6 ㎡", "", area));
            card.addView(Ui.divider());
            card.addView(Ui.fieldRow("户型", "三室两厅", "", layout));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("交付时间", "2019 年 6 月"));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("权证号", "浙(2019) 第 0231886 号"));
            add(card, 14);

            TextView save = Ui.pill("保存修改", true);
            save.setGravity(Gravity.CENTER);
            Ui.tap(save, v -> {
                save();
            });
            add(save, 16);
        }

        private void save() {
            if (name.getText().toString().trim().isEmpty()) {
                Overlay.toast(act, "小区名称不能为空");
                name.setBackground(Ui.strokeBg(0x00000000, 8, Ui.DANGER, 1));
                name.animate().translationX(Ui.dp(6)).setDuration(60).withEndAction(() -> {
                    name.animate().translationX(0f).setDuration(160).setInterpolator(Motion.EASE).start();
                }).start();
                return;
            }
            act.pop();
            Overlay.toast(act, "房产信息已保存");
        }
    }
}
