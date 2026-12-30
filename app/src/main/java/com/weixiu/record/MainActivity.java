package com.weixiu.record;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 维护记录：界面 1:1 复刻原网页版（蓝白卡片 + 右下浮动按钮 + 底部回收站面板） */
public class MainActivity extends Activity {

    private static final int REQ_EXPORT = 200, REQ_IMPORT = 201;
    private static final int PAGE_SIZE = 9;

    // 原版配色
    private final int BG = Color.parseColor("#f3f6fa");
    private final int BLUE = Color.parseColor("#2563eb");
    private final int GREEN = Color.parseColor("#16a34a");
    private final int TEXT = Color.parseColor("#1c2430");
    private final int SUB = Color.parseColor("#5c6878");
    private final int LIGHT = Color.parseColor("#98a2b3");
    private final int TAG_BG = Color.parseColor("#eef4ff");
    private final int ICON_BG = Color.parseColor("#f1f4f8");
    private final int FLOAT_BG = Color.parseColor("#44000000");

    // 村庄标签调色板（同原版）
    private final String[][] VILLAGE_COLORS = {
            {"#eef4ff", "#2563eb"}, {"#ecfdf3", "#16a34a"}, {"#fff7ed", "#ea580c"},
            {"#f5f3ff", "#7c3aed"}, {"#fdf2f8", "#db2777"}, {"#ecfeff", "#0891b2"},
            {"#fefce8", "#ca8a04"}, {"#fef2f2", "#dc2626"}, {"#f0fdfa", "#0d9488"},
            {"#fdf4ff", "#c026d3"}, {"#eff6ff", "#1d4ed8"}, {"#f0fdf4", "#15803d"},
            {"#fffbeb", "#d97706"}, {"#faf5ff", "#9333ea"}, {"#fff1f2", "#e11d48"}
    };
    private final Map<String, String[]> villageColorMap = new HashMap<>();
    private int villageColorIdx = 0;

    private LinearLayout listBox, floatBar;
    private Button saveFab;
    private EditText etAccount, etPhone, etVillage;

    private List<Record> records = new ArrayList<>();
    private List<Record> trash = new ArrayList<>();

    private int trashPage = 1;
    private boolean sortByVillage = false;
    private Runnable trashRefresh;
    private String pendingExport;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        records = Store.load(this, false);
        trash = Store.load(this, true);
        setContentView(buildUi());
        render();
    }

    // ==================== 主界面 ====================
    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);

        ScrollView sv = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(10), dp(12), dp(10), dp(110));

        // ---- 顶部卡片 ----
        LinearLayout head = card();

        LinearLayout headTop = new LinearLayout(this);
        headTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("📋 维护记录");
        title.setTextSize(15);
        title.setTextColor(TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        headTop.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        Button peerBtn = smallBtn("👥同事");
        peerBtn.setOnClickListener(v -> showPeerSheet());
        headTop.addView(peerBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));

        Button helpBtn = smallBtn("肉馍📖说明");
        helpBtn.setOnClickListener(v -> showHelp());
        LinearLayout.LayoutParams hbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        hbp.leftMargin = dp(8);
        headTop.addView(helpBtn, hbp);
        head.addView(headTop, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- 三个输入框横排 ----
        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams irp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        irp.topMargin = dp(10);

        etAccount = addField(inputRow, "宽带账号", InputType.TYPE_CLASS_PHONE, 11);
        etPhone = addField(inputRow, "联系手机号", InputType.TYPE_CLASS_PHONE, 11);
        etVillage = addField(inputRow, "村庄/地址", InputType.TYPE_CLASS_TEXT, 30);
        head.addView(inputRow, irp);
        jumpNext(etAccount, etPhone);
        jumpNext(etPhone, etVillage);
        jumpNext(etVillage, null);

        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.bottomMargin = dp(10);
        content.addView(head, headLp);

        // ---- 列表 ----
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(listBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sv.addView(content);
        root.addView(sv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- 右下浮动按钮（📋 复制全部 / 🗑 回收站）----
        floatBar = new LinearLayout(this);
        floatBar.setOrientation(LinearLayout.HORIZONTAL);
        Button fabCopy = floatBtn("📋");
        Button fabTrash = floatBtn("🗑");
        floatBar.addView(fabCopy, new LinearLayout.LayoutParams(dp(50), dp(50)));
        LinearLayout.LayoutParams ftp = new LinearLayout.LayoutParams(dp(50), dp(50));
        ftp.leftMargin = dp(10);
        floatBar.addView(fabTrash, ftp);
        fabCopy.setOnClickListener(v -> copyAll());
        fabTrash.setOnClickListener(v -> showTrashSheet());

        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.gravity = Gravity.BOTTOM | Gravity.END;
        barLp.rightMargin = dp(14);
        barLp.bottomMargin = dp(24);
        root.addView(floatBar, barLp);

        // ---- 保存大按钮（输入时出现）----
        saveFab = new Button(this);
        saveFab.setText("💾");
        saveFab.setTextSize(20);
        saveFab.setTextColor(Color.WHITE);
        saveFab.setAllCaps(false);
        saveFab.setPadding(0, 0, 0, 0);
        saveFab.setBackground(round(GREEN, 13));
        saveFab.setVisibility(View.GONE);
        saveFab.setOnClickListener(v -> onSave());
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(dp(50), dp(50));
        slp.gravity = Gravity.BOTTOM | Gravity.END;
        slp.rightMargin = dp(14);
        slp.bottomMargin = dp(24);
        root.addView(saveFab, slp);

        return root;
    }

    /** 输入框有焦点时隐藏浮动按钮、显示绿色保存键；否则反过来 */
    private void updateFab() {
        if (saveFab == null || floatBar == null) return;
        boolean any = etAccount.hasFocus() || etPhone.hasFocus() || etVillage.hasFocus();
        saveFab.setVisibility(any ? View.VISIBLE : View.GONE);
        floatBar.setVisibility(any ? View.GONE : View.VISIBLE);
    }

    /** 键盘上的「下一步」跳到下一个输入框，最后一个收起键盘 */
    private void jumpNext(final EditText e, final EditText next) {
        e.setImeOptions(next == null ? EditorInfo.IME_ACTION_DONE : EditorInfo.IME_ACTION_NEXT);
        e.setOnEditorActionListener((v, action, ev) -> {
            if (next != null) {
                next.requestFocus();
                return true;
            }
            e.clearFocus();
            hideKeyboard();
            return true;
        });
    }

    private void hideKeyboard() {
        View v = getCurrentFocus();
        if (v == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    /** 顶部输入框：圆角白底框，占位文字居中，聚焦变蓝边 */
    private EditText addField(LinearLayout parent, String hint, int type, int maxLen) {
        final EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextSize(14);
        e.setSingleLine(true);
        e.setInputType(type);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLen)});
        e.setTextColor(TEXT);
        e.setHintTextColor(Color.parseColor("#8a94a6"));
        e.setBackground(border(Color.WHITE, Color.parseColor("#d0d5dd"), 10));
        e.setPadding(dp(10), 0, dp(10), 0);
        e.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1);
        if (parent.getChildCount() > 0) lp.leftMargin = dp(8);
        parent.addView(e, lp);

        if (type == InputType.TYPE_CLASS_PHONE) {
            e.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                }

                public void onTextChanged(CharSequence s, int a, int b, int c) {
                }

                public void afterTextChanged(Editable s) {
                    String t = s.toString().replaceAll("[^0-9]", "");
                    if (!t.equals(s.toString())) {
                        e.setText(t);
                        e.setSelection(t.length());
                    }
                }
            });
        }
        // 聚焦边框变蓝 + 切换右下角按钮
        e.setOnFocusChangeListener((v, has) -> {
            e.setBackground(has
                    ? border(Color.WHITE, BLUE, 10)
                    : border(Color.WHITE, Color.parseColor("#d0d5dd"), 10));
            updateFab();
        });
        return e;
    }

    // ==================== 列表 ====================
    private void render() {
        listBox.removeAllViews();
        List<Record> list = new ArrayList<>(records);
        Collections.sort(list, new Comparator<Record>() {
            public int compare(Record a, Record b) {
                return Long.compare(b.time, a.time);
            }
        });
        if (list.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("暂无记录，填写信息后点保存");
            t.setTextSize(14);
            t.setTextColor(LIGHT);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(40), 0, dp(40));
            listBox.addView(t);
            return;
        }
        for (Record r : list) listBox.addView(buildRow(r));
    }

    private View buildRow(final Record r) {
        // 卡片用 FrameLayout：内容在左，✏️🗑 绝对定位在右下角（同原版）
        FrameLayout row = new FrameLayout(this);
        row.setBackground(round(Color.WHITE, 12));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(8);
        row.setLayoutParams(rowLp);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setPadding(dp(12), dp(10), dp(86), dp(10));
        row.addView(left, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout line1 = new LinearLayout(this);
        line1.setGravity(Gravity.CENTER_VERTICAL);
        for (final String p : r.allNumbers()) {
            TextView num = new TextView(this);
            num.setText(p);
            num.setTextSize(16);
            num.setTextColor(BLUE);
            num.setTypeface(null, android.graphics.Typeface.BOLD);
            num.setPadding(0, 0, dp(8), 0);
            num.setOnClickListener(v -> dial(p));
            line1.addView(num);
        }
        TextView time = new TextView(this);
        time.setText(fmt(r.time));
        time.setTextSize(10);
        time.setTextColor(LIGHT);
        line1.addView(time);
        left.addView(line1);

        LinearLayout line2 = new LinearLayout(this);
        line2.setGravity(Gravity.CENTER_VERTICAL);
        line2.setPadding(0, dp(4), 0, 0);

        String[] c = villageColor(r.village);
        TextView tag = new TextView(this);
        tag.setText(r.village);
        tag.setTextSize(10);
        tag.setTextColor(Color.parseColor(c[1]));
        tag.setBackground(round(Color.parseColor(c[0]), 4));
        tag.setPadding(dp(5), dp(1), dp(5), dp(1));
        line2.addView(tag);

        TextView acc = new TextView(this);
        acc.setText(" 账号:" + (r.account.length() > 0 ? r.account : "—"));
        acc.setTextSize(11);
        acc.setTextColor(Color.parseColor("#475467"));
        acc.setOnClickListener(v -> {
            if (r.account.length() > 0) {
                copy(r.account);
                toast("账号已复制");
            }
        });
        line2.addView(acc);

        TextView visits = new TextView(this);
        visits.setText("  上门" + r.visits + "次");
        visits.setTextSize(11);
        visits.setTextColor(BLUE);
        visits.setOnClickListener(v -> showHistory(r));
        line2.addView(visits);
        left.addView(line2);

        // 右侧两个小方块，横排在卡片右下角
        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        Button edit = iconBtn("✏️");
        edit.setOnClickListener(v -> showEditDialog(r));
        acts.addView(edit, new LinearLayout.LayoutParams(dp(32), dp(32)));
        Button del = iconBtn("🗑");
        del.setOnClickListener(v -> confirmDelete(r));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(32), dp(32));
        dlp.leftMargin = dp(5);
        acts.addView(del, dlp);

        FrameLayout.LayoutParams actsLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actsLp.gravity = Gravity.BOTTOM | Gravity.END;
        actsLp.rightMargin = dp(10);
        actsLp.bottomMargin = dp(8);
        row.addView(acts, actsLp);
        return row;
    }

    private String[] villageColor(String village) {
        String k = village.length() >= 2 ? village.substring(0, 2) : village;
        if (!villageColorMap.containsKey(k)) {
            villageColorMap.put(k, VILLAGE_COLORS[villageColorIdx % VILLAGE_COLORS.length]);
            villageColorIdx++;
        }
        return villageColorMap.get(k);
    }

    // ==================== 保存 ====================
    private void onSave() {
        final String account = etAccount.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        String village = etVillage.getText().toString().trim();

        if (account.length() > 0 && account.length() != 11) { toast("宽带账号必须是11位数字"); return; }
        if (phone.length() > 0 && phone.length() != 11) { toast("手机号必须是11位数字"); return; }
        if (village.length() == 0) { toast("村庄地址不能为空"); return; }
        if (account.length() == 0 && phone.length() == 0) { toast("宽带号或者手机号至少填一个"); return; }

        List<String> nums = new ArrayList<>();
        if (account.length() > 0) nums.add(account);
        if (phone.length() > 0 && !nums.contains(phone)) nums.add(phone);

        Record hit = null;
        for (Record r : records) if (sameNumber(r, nums)) { hit = r; break; }
        if (hit != null) {
            hit.village = village;
            if (hit.account.length() == 0) hit.account = account;
            for (String n : nums) if (!n.equals(hit.account) && !hit.phones.contains(n)) hit.phones.add(n);
            hit.time = System.currentTimeMillis();
            hit.history.add(hit.time);
            hit.visits++;
            Store.save(this, false, records);
            clearInput();
            render();
            toast("记录已更新，第" + hit.visits + "次上门");
            return;
        }

        Record back = null;
        for (Record r : trash) if (sameNumber(r, nums)) { back = r; break; }
        if (back != null) {
            trash.remove(back);
            back.village = village;
            if (back.account.length() == 0) back.account = account;
            for (String n : nums) if (!n.equals(back.account) && !back.phones.contains(n)) back.phones.add(n);
            back.time = System.currentTimeMillis();
            back.history.add(back.time);
            back.visits++;
            back.delTime = 0;
            records.add(back);
            Store.save(this, false, records);
            Store.save(this, true, trash);
            clearInput();
            render();
            toast("从回收站恢复，第" + back.visits + "次上门");
            return;
        }

        List<String> ps = new ArrayList<>();
        if (phone.length() > 0) ps.add(phone);
        records.add(new Record(account, ps, village));
        Store.save(this, false, records);
        clearInput();
        render();
        toast("新增客户记录");
    }

    private boolean sameNumber(Record r, List<String> nums) {
        for (String n : nums) if (r.allNumbers().contains(n)) return true;
        return false;
    }

    private void clearInput() {
        etAccount.setText("");
        etPhone.setText("");
        etVillage.setText("");
        etVillage.clearFocus();
        saveFab.setVisibility(View.GONE);
        floatBar.setVisibility(View.VISIBLE);
    }

    // ==================== 编辑 / 删除 / 历史 ====================
    private void showEditDialog(final Record r) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 14));
        box.setPadding(dp(14), dp(14), dp(14), dp(14));

        final EditText a = editLine(box, "账号", r.account, true);
        final EditText p = editLine(box, "联系", join(r.phones), false);
        final EditText v = editLine(box, "村庄", r.village, false);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        Button ok = flatBtn("保存", BLUE);
        Button no = flatBtn("取消", Color.parseColor("#8892a0"));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(44), 1);
        l1.rightMargin = dp(8);
        btns.addView(ok, l1);
        btns.addView(no, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(14);
        box.addView(btns, blp);

        ok.setOnClickListener(x -> {
            String nv = v.getText().toString().trim();
            if (nv.length() == 0) {
                toast("村庄地址不能为空");
                return;
            }
            List<String> ps = new ArrayList<>();
            for (String s : p.getText().toString().trim().split("[,，\\s]+"))
                if (s.trim().length() > 0) ps.add(s.trim());
            r.account = a.getText().toString().trim();
            r.phones = ps;
            r.village = nv;
            Store.save(this, false, records);
            render();
            d.dismiss();
            toast("修改已保存");
        });
        no.setOnClickListener(x -> d.dismiss());

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        d.show();
    }

    /** 编辑弹窗一行：左侧窄标签 + 右侧长输入框 */
    private EditText editLine(LinearLayout parent, String label, String value, boolean digitsOnly) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(13);
        l.setTextColor(Color.parseColor("#475467"));
        line.addView(l, new LinearLayout.LayoutParams(dp(44),
                ViewGroup.LayoutParams.WRAP_CONTENT));

        final EditText e = new EditText(this);
        e.setText(value);
        e.setTextSize(14);
        e.setSingleLine(true);
        e.setTextColor(TEXT);
        e.setBackground(border(Color.parseColor("#f9fafb"), Color.parseColor("#d0d5dd"), 8));
        e.setPadding(dp(10), dp(9), dp(10), dp(9));
        if (digitsOnly) e.setInputType(InputType.TYPE_CLASS_NUMBER);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        line.addView(e, elp);

        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.bottomMargin = dp(10);
        parent.addView(line, llp);
        return e;
    }

    /** 弹窗底部按钮：等宽、圆角、白字 */
    private Button flatBtn(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(15);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(round(color, 8));
        return b;
    }

    private void confirmDelete(final Record r) {
        new AlertDialog.Builder(this).setTitle("删除记录")
                .setMessage("确定删除这条记录？会放进回收站")
                .setPositiveButton("删除", (d, w) -> {
                    records.remove(r);
                    r.delTime = System.currentTimeMillis();
                    trash.add(0, r);
                    Store.save(this, false, records);
                    Store.save(this, true, trash);
                    render();
                    toast("已移入回收站");
                })
                .setNegativeButton("取消", null).show();
    }

    private void showHistory(Record r) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < r.history.size(); i++)
            sb.append("上门").append(r.history.size() - i).append("次：")
                    .append(fmt(r.history.get(i))).append("\n");
        new AlertDialog.Builder(this).setTitle("📅 " + r.village + " 上门记录")
                .setMessage(sb.toString()).setPositiveButton("知道了", null).show();
    }

    // ==================== 说明 ====================
    private void showHelp() {
        String txt = "纯本地工具，无需联网，数据保存在手机内，适合装维外勤登记宽带客户。\n\n"
                + "【录入项】\n"
                + "• 宽带账号（选填）\n"
                + "• 联系手机号（点击号码直接拨号）\n"
                + "• 村庄地址（必填）\n\n"
                + "【操作说明】\n"
                + "1. 自动识别重复客户，地址变更可确认修改，仅恢复才累加上门次数；删除记录进入回收站，支持恢复。\n"
                + "2. 号码点击拨号，点击账号复制。\n"
                + "3. 右下角 📋 = 复制全部，🗑 = 回收站，回收站支持搜索、排序、分页、永久删除。\n\n"
                + "⚠️ 提醒\n"
                + "清除应用数据或卸载会丢失全部记录，建议定期用回收站里的 📤 导出备份。";
        new AlertDialog.Builder(this).setTitle("功能介绍").setMessage(txt)
                .setPositiveButton("知道了", null).show();
    }

    // ==================== 回收站（底部面板） ====================
    private void showTrashSheet() {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(roundTop(Color.WHITE, 20));
        panel.setPadding(dp(12), dp(12), dp(12), dp(16));

        // 标题行：回收站 + 搜索 + 排序 + 导出 + 导入 + 关闭
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView t = new TextView(this);
        t.setText("回收站");
        t.setTextSize(16);
        t.setTextColor(TEXT);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        head.addView(t);

        final EditText search = new EditText(this);
        search.setHint("搜索号码/村庄/账号...");
        search.setTextSize(12);
        search.setSingleLine(true);
        search.setBackground(round(Color.parseColor("#f9fafb"), 8));
        search.setPadding(dp(8), dp(6), dp(8), dp(6));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        slp.leftMargin = dp(8);
        head.addView(search, slp);

        final Button sortBtn = miniBtnText("按时间↓");
        sortBtn.setOnClickListener(v -> {
            sortByVillage = !sortByVillage;
            sortBtn.setText(sortByVillage ? "按地址" : "按时间↓");
            trashPage = 1;
            trashRefresh.run();
        });
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        sbp.leftMargin = dp(6);
        head.addView(sortBtn, sbp);

        Button exp = miniBtn("📤");
        exp.setOnClickListener(v -> exportBackup());
        LinearLayout.LayoutParams ebp = new LinearLayout.LayoutParams(dp(30), dp(30));
        ebp.leftMargin = dp(6);
        head.addView(exp, ebp);

        Button imp = miniBtn("📥");
        imp.setOnClickListener(v -> importBackup());
        LinearLayout.LayoutParams ibp = new LinearLayout.LayoutParams(dp(30), dp(30));
        ibp.leftMargin = dp(6);
        head.addView(imp, ibp);

        Button close = miniBtn("✕");
        close.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(dp(30), dp(30));
        cbp.leftMargin = dp(6);
        head.addView(close, cbp);

        panel.addView(head);

        final LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.addView(holder);
        panel.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(380)));

        // 分页栏
        LinearLayout pageBar = new LinearLayout(this);
        pageBar.setGravity(Gravity.CENTER_VERTICAL);
        pageBar.setPadding(0, dp(10), 0, 0);
        final TextView pageInfo = new TextView(this);
        pageInfo.setTextSize(12);
        pageInfo.setTextColor(SUB);
        pageBar.addView(pageInfo, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button prev = miniBtnText("上一页");
        Button next = miniBtnText("下一页");
        pageBar.addView(prev, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        nlp.leftMargin = dp(6);
        pageBar.addView(next, nlp);
        panel.addView(pageBar);

        prev.setOnClickListener(v -> {
            if (trashPage > 1) {
                trashPage--;
                trashRefresh.run();
            }
        });
        next.setOnClickListener(v -> {
            int total = Math.max(1, (trash.size() + PAGE_SIZE - 1) / PAGE_SIZE);
            if (trashPage < total) {
                trashPage++;
                trashRefresh.run();
            }
        });

        trashRefresh = new Runnable() {
            public void run() {
                holder.removeAllViews();
                String kw = search.getText().toString().trim();
                List<Record> filtered = new ArrayList<>();
                for (Record r : trash)
                    if (kw.length() == 0 || (r.village + r.account + join(r.phones)).contains(kw))
                        filtered.add(r);

                if (sortByVillage) {
                    Collections.sort(filtered, new Comparator<Record>() {
                        public int compare(Record a, Record b) {
                            int c = a.village.compareTo(b.village);
                            if (c != 0) return c;
                            return Long.compare(b.delTime, a.delTime);
                        }
                    });
                } else {
                    Collections.sort(filtered, new Comparator<Record>() {
                        public int compare(Record a, Record b) {
                            return Long.compare(b.delTime, a.delTime);
                        }
                    });
                }

                int totalPage = Math.max(1, (filtered.size() + PAGE_SIZE - 1) / PAGE_SIZE);
                if (trashPage > totalPage) trashPage = totalPage;
                int from = (trashPage - 1) * PAGE_SIZE;
                int to = Math.min(from + PAGE_SIZE, filtered.size());
                pageInfo.setText("共" + filtered.size() + "条 第" + trashPage + "/" + totalPage + "页");
                prev.setEnabled(trashPage > 1);
                next.setEnabled(trashPage < totalPage);

                if (from >= filtered.size()) {
                    TextView e = new TextView(MainActivity.this);
                    e.setText("回收站为空");
                    e.setTextSize(14);
                    e.setTextColor(LIGHT);
                    e.setGravity(Gravity.CENTER);
                    e.setPadding(0, dp(40), 0, dp(40));
                    holder.addView(e);
                    return;
                }

                for (final Record r : filtered.subList(from, to)) {
                    LinearLayout item = new LinearLayout(MainActivity.this);
                    item.setGravity(Gravity.CENTER_VERTICAL);
                    item.setPadding(dp(2), dp(10), dp(2), dp(10));

                    LinearLayout info = new LinearLayout(MainActivity.this);
                    info.setOrientation(LinearLayout.VERTICAL);
                    item.addView(info, new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1));

                    LinearLayout l1 = new LinearLayout(MainActivity.this);
                    l1.setGravity(Gravity.CENTER_VERTICAL);
                    TextView phone = new TextView(MainActivity.this);
                    phone.setText(join(r.allNumbers()));
                    phone.setTextSize(13);
                    phone.setTextColor(BLUE);
                    phone.setTypeface(null, android.graphics.Typeface.BOLD);
                    l1.addView(phone, new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                    TextView date = new TextView(MainActivity.this);
                    date.setText(fmt(r.time));
                    date.setTextSize(10);
                    date.setTextColor(LIGHT);
                    l1.addView(date);
                    info.addView(l1);

                    String[] c = villageColor(r.village);
                    LinearLayout l2 = new LinearLayout(MainActivity.this);
                    l2.setGravity(Gravity.CENTER_VERTICAL);
                    l2.setPadding(0, dp(4), 0, 0);
                    TextView tag = new TextView(MainActivity.this);
                    tag.setText(r.village);
                    tag.setTextSize(10);
                    tag.setTextColor(Color.parseColor(c[1]));
                    tag.setBackground(round(Color.parseColor(c[0]), 4));
                    tag.setPadding(dp(5), dp(1), dp(5), dp(1));
                    l2.addView(tag);
                    TextView acc = new TextView(MainActivity.this);
                    acc.setText("账号：" + (r.account.length() > 0 ? r.account : "—")
                            + "　上门" + r.visits + "次");
                    acc.setTextSize(11);
                    acc.setTextColor(SUB);
                    l2.addView(acc);
                    info.addView(l2);

                    Button restore = circleBtn("恢", GREEN);
                    restore.setOnClickListener(v -> {
                        trash.remove(r);
                        r.delTime = 0;
                        records.add(r);
                        Store.save(MainActivity.this, false, records);
                        Store.save(MainActivity.this, true, trash);
                        render();
                        trashRefresh.run();
                        toast("已恢复到列表");
                    });
                    item.addView(restore, new LinearLayout.LayoutParams(dp(30), dp(30)));

                    Button del = circleBtn("删", Color.parseColor("#ef4444"));
                    del.setOnClickListener(v -> new AlertDialog.Builder(MainActivity.this)
                            .setTitle("永久删除").setMessage("删除后无法找回，确定？")
                            .setPositiveButton("删除", (d, w) -> {
                                trash.remove(r);
                                Store.save(MainActivity.this, true, trash);
                                trashRefresh.run();
                                toast("已永久删除");
                            })
                            .setNegativeButton("取消", null).show());
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(30), dp(30));
                    dlp.leftMargin = dp(6);
                    item.addView(del, dlp);

                    holder.addView(item);
                }
            }
        };

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
                trashPage = 1;
                trashRefresh.run();
            }

            public void afterTextChanged(Editable s) {
            }
        });

        dialog.setContentView(panel);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.45f);
        }
        dialog.show();
        trashRefresh.run();
    }

    // ==================== 同事（只读查看） ====================
    private void showPeerSheet() {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(roundTop(Color.WHITE, 20));
        panel.setPadding(dp(12), dp(12), dp(12), dp(16));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText("👥 同事记录");
        t.setTextSize(16);
        t.setTextColor(TEXT);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        head.addView(t);

        final EditText url = new EditText(this);
        url.setHint("共享JSON链接(选填)");
        url.setTextSize(12);
        url.setSingleLine(true);
        url.setBackground(round(Color.parseColor("#f9fafb"), 8));
        url.setPadding(dp(8), dp(6), dp(8), dp(6));
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        ulp.leftMargin = dp(8);
        head.addView(url, ulp);

        Button pull = miniBtnText("🔄拉取");
        head.addView(pull, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));

        Button openFile = miniBtn("📥");
        LinearLayout.LayoutParams ofp = new LinearLayout.LayoutParams(dp(30), dp(30));
        ofp.leftMargin = dp(6);
        head.addView(openFile, ofp);

        Button close = miniBtn("✕");
        close.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(dp(30), dp(30));
        cbp.leftMargin = dp(6);
        head.addView(close, cbp);
        panel.addView(head);

        final LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.addView(holder);
        panel.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(340)));

        TextView note = new TextView(this);
        note.setText("只读查看：不会改动你自己手机上的记录");
        note.setTextSize(11);
        note.setTextColor(LIGHT);
        note.setPadding(0, dp(10), 0, 0);
        panel.addView(note);

        showPeerEmpty(holder);

        pull.setOnClickListener(v -> {
            final String link = url.getText().toString().trim();
            if (link.length() == 0) { toast("先填共享JSON链接"); return; }
            toast("正在拉取…");
            new Thread(() -> {
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(link).openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    final List<Record> list = parsePeer(sb.toString());
                    runOnUiThread(() -> fillPeer(holder, list));
                } catch (Exception e) {
                    runOnUiThread(() -> toast("拉取失败：链接打不开或不允许读取"));
                }
            }).start();
        });

        openFile.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_PEER_FILE);
            peerHolder = holder;
        });

        dialog.setContentView(panel);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.45f);
        }
        dialog.show();
    }

    private static final int REQ_PEER_FILE = 202;
    private LinearLayout peerHolder;

    private void showPeerEmpty(LinearLayout holder) {
        TextView e = new TextView(this);
        e.setText("暂无同事记录\n点「🔄拉取」从共享链接获取，或 📥 打开同事发来的备份文件");
        e.setTextSize(13);
        e.setTextColor(LIGHT);
        e.setGravity(Gravity.CENTER);
        e.setPadding(0, dp(40), 0, dp(40));
        holder.removeAllViews();
        holder.addView(e);
    }

    private List<Record> parsePeer(String text) throws Exception {
        List<Record> out = new ArrayList<>();
        JSONArray arr = null;
        try {
            JSONObject root = new JSONObject(text);
            arr = root.optJSONArray("records");
        } catch (Exception ignored) {
        }
        if (arr == null) arr = new JSONArray(text);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) out.add(Record.fromJson(o));
        }
        return out;
    }

    private void fillPeer(LinearLayout holder, List<Record> list) {
        holder.removeAllViews();
        if (list == null || list.isEmpty()) {
            showPeerEmpty(holder);
            return;
        }
        for (Record r : list) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(2), dp(8), dp(2), dp(8));

            LinearLayout l1 = new LinearLayout(this);
            l1.setGravity(Gravity.CENTER_VERTICAL);
            final String phone = join(r.allNumbers());
            TextView p = new TextView(this);
            p.setText(phone);
            p.setTextSize(13);
            p.setTextColor(BLUE);
            p.setTypeface(null, android.graphics.Typeface.BOLD);
            p.setOnClickListener(v -> dial(phone));
            l1.addView(p, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView d = new TextView(this);
            d.setText(fmt(r.time));
            d.setTextSize(10);
            d.setTextColor(LIGHT);
            l1.addView(d);
            item.addView(l1);

            String[] c = villageColor(r.village);
            LinearLayout l2 = new LinearLayout(this);
            l2.setGravity(Gravity.CENTER_VERTICAL);
            l2.setPadding(0, dp(4), 0, 0);
            TextView tag = new TextView(this);
            tag.setText(r.village);
            tag.setTextSize(10);
            tag.setTextColor(Color.parseColor(c[1]));
            tag.setBackground(round(Color.parseColor(c[0]), 4));
            tag.setPadding(dp(5), dp(1), dp(5), dp(1));
            l2.addView(tag);
            TextView a = new TextView(this);
            a.setText("账号:" + (r.account.length() > 0 ? r.account : "—") + "　上门" + r.visits + "次");
            a.setTextSize(11);
            a.setTextColor(SUB);
            l2.addView(a);
            item.addView(l2);
            holder.addView(item);
        }
        toast("已载入同事记录 " + list.size() + " 条");
    }

    // ==================== 复制 / 拨号 ====================
    private void copyAll() {
        StringBuilder sb = new StringBuilder();
        for (Record r : records)
            sb.append("账号:").append(r.account).append("\n电话:").append(join(r.phones))
                    .append("\n村庄:").append(r.village).append("\n\n");
        copy(sb.toString().trim());
        toast("全部记录已复制");
    }

    private void dial(String number) {
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + number)));
        } catch (Exception e) {
            toast("无法拨打：" + number);
        }
    }

    private void copy(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("weixiu", text));
    }

    // ==================== 备份 ====================
    private void exportBackup() {
        try {
            pendingExport = Store.buildBackup(this);
        } catch (Exception e) {
            toast("生成备份失败");
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "维护记录备份_"
                + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.CHINA).format(new Date()) + ".json");
        startActivityForResult(i, REQ_EXPORT);
    }

    private void importBackup() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_IMPORT);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();

        if (req == REQ_EXPORT) {
            if (pendingExport == null) return;
            try {
                OutputStream os = getContentResolver().openOutputStream(uri);
                os.write(pendingExport.getBytes("UTF-8"));
                os.flush();
                os.close();
                toast("备份已保存");
            } catch (Exception e) {
                toast("保存失败");
            }
            pendingExport = null;
            return;
        }

        try {
            InputStream is = getContentResolver().openInputStream(uri);
            byte[] buf = new byte[8192];
            StringBuilder sb = new StringBuilder();
            int n;
            while ((n = is.read(buf)) > 0) sb.append(new String(buf, 0, n, "UTF-8"));
            is.close();
            String text = sb.toString();

            if (req == REQ_PEER_FILE) {
                fillPeer(peerHolder, parsePeer(text));
                return;
            }

            JSONArray recArr;
            JSONArray trashArr = null;
            try {
                JSONObject root = new JSONObject(text);
                recArr = root.optJSONArray("records");
                trashArr = root.optJSONArray("trash");
                if (recArr == null) recArr = new JSONArray(text);
            } catch (Exception e) {
                recArr = new JSONArray(text);
            }
            final List<Record> newRec = new ArrayList<>();
            for (int i = 0; i < recArr.length(); i++) {
                JSONObject o = recArr.optJSONObject(i);
                if (o != null) newRec.add(Record.fromJson(o));
            }
            final List<Record> newTrash = new ArrayList<>();
            if (trashArr != null)
                for (int i = 0; i < trashArr.length(); i++) {
                    JSONObject o = trashArr.optJSONObject(i);
                    if (o != null) newTrash.add(Record.fromJson(o));
                }

            new AlertDialog.Builder(this).setTitle("导入备份")
                    .setMessage("即将导入备份文件：\n记录 " + newRec.size() + " 条 · 回收站 "
                            + newTrash.size() + " 条\n\n【确定】= 覆盖现有全部数据\n【取消】= 放弃导入")
                    .setPositiveButton("确定", (d, w) -> {
                        records = newRec;
                        trash = newTrash;
                        Store.save(MainActivity.this, false, records);
                        Store.save(MainActivity.this, true, trash);
                        render();
                        if (trashRefresh != null) trashRefresh.run();
                        toast("导入完成：记录 " + records.size() + " 条 · 回收站 " + trash.size() + " 条");
                    })
                    .setNegativeButton("取消", null).show();
        } catch (Exception e) {
            toast("文件格式错误，不是有效备份");
        }
    }

    // ==================== 控件小工具 ====================
    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(Color.WHITE, 14));
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        c.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams) c.getLayoutParams()).bottomMargin = dp(8);
        return c;
    }

    private Button smallBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(11);
        b.setTextColor(Color.parseColor("#344054"));
        b.setAllCaps(false);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setBackground(border(Color.parseColor("#f6f8fb"), Color.parseColor("#d6e0ee"), 8));
        return b;
    }

    private Button miniBtn(String emoji) {
        Button b = new Button(this);
        b.setText(emoji);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(border(Color.parseColor("#f9fafb"), Color.parseColor("#d0d5dd"), 8));
        return b;
    }

    private Button miniBtnText(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(11);
        b.setTextColor(Color.parseColor("#344054"));
        b.setAllCaps(false);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setBackground(border(Color.parseColor("#f9fafb"), Color.parseColor("#d0d5dd"), 8));
        return b;
    }

    private Button floatBtn(String emoji) {
        Button b = new Button(this);
        b.setText(emoji);
        b.setTextSize(20);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(round(FLOAT_BG, 13));
        return b;
    }

    private Button iconBtn(String emoji) {
        Button b = new Button(this);
        b.setText(emoji);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(round(ICON_BG, 8));
        return b;
    }

    private Button circleBtn(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(11);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(round(color, 15));
        return b;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable roundTop(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        float r = dp(radiusDp);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    private GradientDrawable border(int fill, int stroke, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(1), stroke);
        return g;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private String fmt(long ts) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(ts));
    }

    private String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append("/");
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
