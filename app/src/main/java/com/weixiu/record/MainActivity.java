package com.weixiu.record;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.ParcelFileDescriptor;
import android.provider.Settings;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** 维护记录：界面 1:1 复刻原网页版（蓝白卡片 + 右下浮动按钮 + 底部回收站面板） */
public class MainActivity extends Activity {

    private static final int REQ_EXPORT = 200, REQ_IMPORT = 201, REQ_PHOTO = 202;
    private static final int PAGE_SIZE = 10;

    /** 反馈附带的照片（最多 3 张） */
    private final List<Uri> fbPhotos = new ArrayList<>();
    private LinearLayout fbThumbRow;
    /** 内置的共用仓库和 Token：四个伙计都不用填，装上就能用 */
    private static final String DEFAULT_REPO = defaultRepo();
    // 同步凭证只存密文，运行的时候才在内存里还原，解包用 strings 搜不到明文
    private static final String TOK_C = "9Is+HMgV6vHRT29PUcSbgNaGJn6hFsc3I18u83j2EHBqS1naLPXT5qcmCHa9Fnfl";
    private static final String[] K_HEX = {"805a5183", "6e55501f8571f38976b4b402"};
    /** 自己实现的安装包共享通道（不用 androidx，避免动 gradle 依赖） */
    private static final String APK_AUTHORITY = "com.weixiu.record.apk";
    // 更新信息依次尝试：GitHub 原始地址 → jsDelivr CDN → 国内代理（raw 被墙时兜底）
    private static final String[] UPDATE_URLS = {
            "https://raw.githubusercontent.com/roumo6/weixiu/main/update.json",
            "https://cdn.jsdelivr.net/gh/roumo6/weixiu@main/update.json",
            "https://ghproxy.net/https://raw.githubusercontent.com/roumo6/weixiu/main/update.json",
            "https://gh-proxy.com/https://raw.githubusercontent.com/roumo6/weixiu/main/update.json"
    };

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

    private LinearLayout listBox, floatBar, pullSlot;
    private TextView tvAvatar, tvMyName;
    private final java.util.Map<String, List<Record>> peerRecs = new java.util.LinkedHashMap<>();
    private final java.util.Map<String, List<Record>> peerTrashes = new java.util.LinkedHashMap<>();
    private final java.util.Map<String, String> peerShare = new java.util.HashMap<>();
    private final java.util.Map<String, String> peerShareKey = new java.util.HashMap<>();
    private final java.util.Set<String> peerUnlocked = new java.util.HashSet<>();
    /** 侧边栏里打了√的同事：只有他们会显示在同事列表 */
    private final java.util.Set<String> peerChecked = new java.util.LinkedHashSet<>();
    private String unlockedRaw = "";
    private String peerViewOwner = "";
    private boolean peerViewTrash = false;
    private FrameLayout rootWrap;
    private View peerOverlay;
    private Button saveFab;
    private EditText etAccount, etPhone, etVillage;

    private List<Record> records = new ArrayList<>();
    private List<Record> trash = new ArrayList<>();

    private int trashPage = 1;
    private boolean sortByVillage = false;
    private Runnable trashRefresh;
    private String pendingExport;
    /** 主界面下拉时浮出来的小圆点 */
    private TextView tvPull;
    private boolean pulling = false;
    private volatile boolean syncing = false;
    private ScrollView pullSv;
    private TextView pullDot;
    private long lastAutoCheck = 0;
    private int autoRetry = 0;
    /** 本机彻底删掉（回收站里又删一次）的记录 id：云端和别的手机都别再送回来 */
    private final java.util.Set<Long> permDeleted = new java.util.HashSet<>();
    /** 同一批彻底删除记录的号码指纹：别的手机上这条是另一个 id，只能靠号码认人 */
    private final java.util.Set<String> permNums = new java.util.HashSet<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        records = Store.load(this, false);
        trash = Store.load(this, true);
        loadPermDeleted();
        upgradePermNums();
        // 之前输对口令解锁过的同事，记住不用再输
        String ck = cfg("peer_checked");
        if (ck.length() > 0) {
            for (String x : ck.split(",")) {
                x = x.trim();
                if (x.length() > 0) peerChecked.add(x);
            }
        }
        String un = cfg("peer_unlocked");
        if (un.length() > 0) {
            for (String x : un.split(",")) {
                x = x.trim();
                if (x.length() > 0) peerUnlocked.add(x);
            }
        }
        setContentView(buildUi());
        render();
        // 第一次打开：先让它给自己起个拼音名字，起完才开始同步
        new Handler(Looper.getMainLooper()).postDelayed(this::ensureName, 500);
        new Handler(Looper.getMainLooper()).postDelayed(this::pullOnStart, 1200);
        // 老账号第一次跑新版：把「这台手机 ↔ 当前账号」补记到云端，堵住卸载重装再注册
        new Handler(Looper.getMainLooper()).postDelayed(this::adoptDeviceOnce, 2500);
    }

    /** 已经在用、但还没绑定过的账号，补一次绑定（只做一次） */
    private void adoptDeviceOnce() {
        try {
            if (myName().length() == 0) return;
            if (cfg("dev_bound").length() > 0) return;
            if (syncRepo().length() == 0) return;
            setCfg("dev_bound", myName());
            deviceBind(myName());
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 回到前台就开始定时自动同步：另一台删了/加了，这边自己跟上，不用手动下拉
        startAutoSync();
        // 打开 App / 切回前台都自动查一次；30 分钟内不重复，避免来回弹
        long now = System.currentTimeMillis();
        if (lastAutoCheck > 0 && now - lastAutoCheck < 30L * 60 * 1000) return;
        lastAutoCheck = now;
        new Handler(Looper.getMainLooper()).postDelayed(this::checkUpdate, 800);
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopAutoSync();     // 退到后台就别再轮询，省电省流量
    }

    // ==================== 自动同步（前台一分钟对一次，失败就往后拖）====================
    private static final long AUTO_SYNC_MS = 60000;
    private static final long AUTO_SYNC_MAX = 480000;
    private long autoGap = AUTO_SYNC_MS;
    private final Handler autoHandler = new Handler(Looper.getMainLooper());
    private final Runnable autoSyncTask = new Runnable() {
        public void run() {
            autoHandler.postDelayed(this, autoGap);
            if (!hasSyncCfg() || myFile().length() == 0) return;
            if (syncing || pulling) return;
            new Thread(() -> {
                if (syncing) return;
                syncing = true;
                boolean ok = false;
                try {
                    ok = mergeSelf(syncRepo(), syncToken(), myFile());
                    if (ok) {
                        runOnUiThread(() -> {
                            render();
                            if (peerOpen && peerRefresh != null) peerRefresh.run();
                        });
                    }
                } catch (Exception ignored) {
                } finally {
                    syncing = false;
                }
                // 云端连不上就别一直敲：间隔翻倍，最多 8 分钟；通了再退回一分钟
                if (lastMergeOk) {
                    autoGap = AUTO_SYNC_MS;
                } else {
                    autoGap = Math.min(autoGap * 2, AUTO_SYNC_MAX);
                }
            }).start();
        }
    };

    private void startAutoSync() {
        autoHandler.removeCallbacks(autoSyncTask);
        autoHandler.postDelayed(autoSyncTask, 2500);
    }

    private void stopAutoSync() {
        autoHandler.removeCallbacks(autoSyncTask);
    }

    // ==================== 彻底删除的墓碑（回收站里再删一次）====================
    private void loadPermDeleted() {
        String v = cfg("perm_deleted");
        if (v.length() > 0) {
            for (String s : v.split(",")) {
                try {
                    permDeleted.add(Long.parseLong(s.trim()));
                } catch (Exception ignored) {
                }
            }
        }
        String n = cfg("perm_nums");
        if (n.length() > 0) {
            for (String s : n.split(";")) {
                if (s.trim().length() > 0) permNums.add(s.trim());
            }
        }
    }

    private void savePermDeleted() {
        StringBuilder sb = new StringBuilder();
        synchronized (permDeleted) {
            for (Long id : permDeleted) {
                if (sb.length() > 0) sb.append(",");
                sb.append(id);
            }
        }
        setCfg("perm_deleted", sb.toString());
        StringBuilder nb = new StringBuilder();
        synchronized (permNums) {
            for (String k : permNums) {
                if (nb.length() > 0) nb.append(";");
                nb.append(k);
            }
        }
        setCfg("perm_nums", nb.toString());
    }

    private void markPermDeleted(Record r) {
        synchronized (permDeleted) {
            permDeleted.add(r.id);
        }
        synchronized (permNums) {
            permNums.add(numKey(r));
        }
        savePermDeleted();
    }

    private boolean isPermDeleted(long id) {
        synchronized (permDeleted) {
            return permDeleted.contains(id);
        }
    }

    /** id 或号码任一命中，都算这条被彻底删掉了（别的手机上号码一样、id 不一样） */
    private boolean isPermDeleted(Record r) {
        if (r == null) return false;
        if (isPermDeleted(r.id)) return true;
        synchronized (permNums) {
            return permNums.contains(numKey(r));
        }
    }

    private String numKeyOf(List<String> nums) {        List<String> c = new ArrayList<>(nums);
        Collections.sort(c);
        return join(c);
    }

    /** 又录入了这个号码：把墓碑撤掉，不然下次同步又把它删了 */
    private void unPermDeleted(Record r) {
        boolean had = false;
        synchronized (permDeleted) {
            if (permDeleted.remove(r.id)) had = true;
        }
        synchronized (permNums) {
            if (permNums.remove(numKey(r))) had = true;
        }
        if (had) savePermDeleted();
    }

    private void unPermDeleted(List<String> nums) {
        if (nums == null || nums.isEmpty()) return;
        String k = numKeyOf(nums);
        boolean had = false;
        synchronized (permNums) {
            if (permNums.remove(k)) had = true;
        }
        if (had) savePermDeleted();
    }

    /**
     * 老版本只记了 id，这轮补上号码指纹：
     * 这样别的手机上那条（id 不同）也会被认出来，不会再送回来。
     */
    private void upgradePermNums() {
        boolean add = false;
        synchronized (permNums) {
            for (Record r : records) if (isPermDeleted(r.id) && permNums.add(numKey(r))) add = true;
            for (Record r : trash) if (isPermDeleted(r.id) && permNums.add(numKey(r))) add = true;
        }
        if (add) savePermDeleted();
    }

    // ==================== 主界面 ====================
    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);

        ScrollView sv = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(10), dp(10), dp(10), dp(110));

        // ---- 顶部卡片 ----
        LinearLayout head = card();

        LinearLayout headTop = new LinearLayout(this);
        headTop.setGravity(Gravity.CENTER_VERTICAL);
        // QQ 头像式：左边圆形头像（名字首字母），右边我自己的名字，点一下能改名字
        LinearLayout meBox = new LinearLayout(this);
        meBox.setOrientation(LinearLayout.HORIZONTAL);
        meBox.setGravity(Gravity.CENTER_VERTICAL);
        meBox.setOnClickListener(v -> openSide());   // 点名字/头像：打开侧栏
        meBox.setOnLongClickListener(v -> {
            showSyncConfig();      // 长按：改名字
            return true;
        });

        tvAvatar = new TextView(this);
        tvAvatar.setTextSize(15);
        tvAvatar.setGravity(Gravity.CENTER);
        meBox.addView(tvAvatar, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout nameCol = new LinearLayout(this);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        tvMyName = new TextView(this);
        tvMyName.setTextSize(17);
        tvMyName.setTypeface(null, android.graphics.Typeface.BOLD);
        tvMyName.setSingleLine(true);
        tvMyName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameCol.addView(tvMyName);
        LinearLayout.LayoutParams nclp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nclp.leftMargin = dp(8);
        meBox.addView(nameCol, nclp);
        headTop.addView(meBox, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        tvMyName.setOnClickListener(v -> openSide());
        tvMyName.setOnLongClickListener(v -> {
            showSyncConfig();       // 长按名字：改名字
            return true;
        });
        tvAvatar.setOnClickListener(v -> openSide());
        updateAvatar();

        Button peerBtn = smallBtn("👥同事");
        peerBtn.setOnClickListener(v -> showPeerSheet());
        headTop.addView(peerBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));

        Button helpBtn = miniBtn("📖");
        helpBtn.setOnClickListener(v -> showHelp());
        LinearLayout.LayoutParams hbp = new LinearLayout.LayoutParams(dp(32), dp(30));
        hbp.leftMargin = dp(4);
        headTop.addView(helpBtn, hbp);
        head.addView(headTop, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- 三个输入框横排 ----
        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams irp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        irp.topMargin = dp(8);

        etAccount = addField(inputRow, "宽带账号", InputType.TYPE_CLASS_PHONE, 11);
        etPhone = addField(inputRow, "联系手机号", InputType.TYPE_CLASS_PHONE, 11);
        etVillage = addField(inputRow, "村庄/地址", InputType.TYPE_CLASS_TEXT, 30);
        head.addView(inputRow, irp);
        jumpNext(etAccount, etPhone);
        jumpNext(etPhone, etVillage);
        jumpNext(etVillage, null);

        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.bottomMargin = dp(8);
        content.addView(head, headLp);

        // ---- 下拉同步提示：位置在输入框下面，撑开多少，下面的列表就整体下移多少 ----
        pullSlot = new LinearLayout(this);
        pullSlot.setOrientation(LinearLayout.VERTICAL);
        pullSlot.setGravity(Gravity.CENTER_HORIZONTAL);
        content.addView(pullSlot, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0));

        tvPull = new TextView(this);
        tvPull.setTextSize(12);
        tvPull.setTextColor(Color.parseColor("#475467"));
        tvPull.setGravity(Gravity.CENTER);
        tvPull.setBackground(round(Color.WHITE, 20));
        tvPull.setPadding(dp(16), 0, dp(16), 0);
        tvPull.setText("下拉同步");
        tvPull.setAlpha(0f);
        LinearLayout.LayoutParams pullLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        pullSlot.addView(tvPull, pullLp);

        // ---- 列表 ----
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(listBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sv.addView(content);
        root.addView(sv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        attachPullToSync(sv);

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

        rootWrap = root;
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

    /** 点输入框以外的空白处：收起键盘、清掉焦点（等于保存这一条） */
    /** 这一下是不是点在右下角那个💾保存键上（点它不算点空白，不然按钮会在手指按下的瞬间消失） */
    private boolean onSaveFab(float rawX, float rawY) {
        if (saveFab == null || saveFab.getVisibility() != View.VISIBLE) return false;
        int[] loc = new int[2];
        saveFab.getLocationOnScreen(loc);
        return rawX >= loc[0] && rawX <= loc[0] + saveFab.getWidth()
                && rawY >= loc[1] && rawY <= loc[1] + saveFab.getHeight();
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN
                && !onSaveFab(ev.getRawX(), ev.getRawY())) {
            View v = getCurrentFocus();
            if (v instanceof EditText) {
                android.graphics.Rect r = new android.graphics.Rect();
                v.getGlobalVisibleRect(r);
                if (!r.contains((int) ev.getRawX(), (int) ev.getRawY())) {
                    v.clearFocus();
                    hideKeyboard();
                }
            }
        }
        return super.dispatchTouchEvent(ev);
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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1);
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
        schedulePush();   // 数据一变就排队推送（没配置上传时什么都不做）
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
        return buildRow(r, true, false, false);
    }

    /**
     * 记录卡片。主页那张带 ✏️🗑；同事那边只给看、拨号、复制。
     * showOwner=标出是谁的记录；showDelTime=显示删除时间（同事回收站）。
     */
    private View buildRow(final Record r, boolean withActions, boolean showOwner, boolean showDelTime) {
        FrameLayout row = new FrameLayout(this);
        row.setBackground(round(Color.WHITE, 12));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(5);
        row.setLayoutParams(rowLp);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setPadding(dp(12), dp(7), dp(12), dp(7));
        row.addView(left, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout line1 = new LinearLayout(this);
        line1.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout nums = new LinearLayout(this);
        nums.setOrientation(LinearLayout.HORIZONTAL);
        nums.setGravity(Gravity.CENTER_VERTICAL);
        for (final String p : r.allNumbers()) {
            TextView num = new TextView(this);
            num.setText(p);
            num.setTextSize(16);
            num.setTextColor(showDelTime ? Color.parseColor("#98a2b3") : BLUE);
            num.setTypeface(null, android.graphics.Typeface.BOLD);
            num.setSingleLine(true);                 // 号码永远一行，不许竖着折
            num.setPadding(0, 0, dp(9), 0);
            num.setOnClickListener(v -> dial(p));
            num.setOnLongClickListener(v -> {
                copy(p);
                toast("号码已复制");
                return true;
            });
            nums.addView(num);
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setFillViewport(true);   // 号码少时日期贴右，号码多时跟号码一起滚
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.addView(nums, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // 日期排在号码后面，跟着号码一起左右拖动
        TextView time = new TextView(this);
        time.setText(showDelTime ? "删于 " + fmt(r.delTime) : fmt(r.time));
        time.setTextSize(10);
        time.setTextColor(LIGHT);
        time.setSingleLine(true);
        time.setPadding(dp(4), 0, dp(6), 0);
        View gap = new View(this);
        nums.addView(gap, new LinearLayout.LayoutParams(0, 0, 1f));
        nums.addView(time);

        line1.addView(hs, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        left.addView(line1);

        LinearLayout line2 = new LinearLayout(this);
        line2.setGravity(Gravity.CENTER_VERTICAL);
        line2.setPadding(0, dp(2), withActions ? dp(66) : 0, 0);

        if (showOwner && r.owner != null && r.owner.length() > 0) {
            TextView who = new TextView(this);
            who.setText(r.owner);
            who.setTextSize(10);
            who.setTextColor(Color.WHITE);
            who.setBackground(round(Color.parseColor("#475467"), 4));
            who.setPadding(dp(5), dp(1), dp(5), dp(1));
            line2.addView(who);
        }

        String[] c = villageColor(r.village);
        TextView tag = new TextView(this);
        tag.setText(r.village);
        tag.setTextSize(10);
        tag.setTextColor(Color.parseColor(c[1]));
        tag.setBackground(round(Color.parseColor(c[0]), 4));
        tag.setPadding(dp(5), dp(1), dp(5), dp(1));
        LinearLayout.LayoutParams tgp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (showOwner && r.owner != null && r.owner.length() > 0) tgp.leftMargin = dp(5);
        line2.addView(tag, tgp);

        TextView acc = new TextView(this);
        acc.setText(" 账号:" + (r.account.length() > 0 ? r.account : "—"));
        acc.setTextSize(11);
        acc.setSingleLine(true);
        acc.setEllipsize(android.text.TextUtils.TruncateAt.END);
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

        if (withActions) {
            // 右侧两个小方块，横排在卡片右下角
            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            Button edit = iconBtn("✏️");
            edit.setOnClickListener(v -> showEditDialog(r));
            acts.addView(edit, new LinearLayout.LayoutParams(dp(26), dp(26)));
            Button del = iconBtn("🗑");
            del.setOnClickListener(v -> confirmDelete(r));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(26), dp(26));
            dlp.leftMargin = dp(4);
            acts.addView(del, dlp);

            FrameLayout.LayoutParams actsLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            actsLp.gravity = Gravity.BOTTOM | Gravity.END;
            actsLp.rightMargin = dp(9);
            actsLp.bottomMargin = dp(6);
            row.addView(acts, actsLp);
        }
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
        unPermDeleted(nums);                     // 手动又录了这个号：撤掉墓碑，别再被同步删掉

        Record hit = null;
        for (Record r : records) if (sameNumber(r, nums)) { hit = r; break; }
        if (hit != null) {
            hit.village = village;
            if (hit.account.length() == 0) hit.account = account;
            for (String n : nums) if (!n.equals(hit.account) && !hit.phones.contains(n)) hit.phones.add(n);
            hit.time = System.currentTimeMillis();
            hit.updTime = hit.time;
            hit.history.add(hit.time);
            hit.visits++;
            Store.save(this, false, records);
            clearInput();
            render();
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
            back.updTime = back.time;
            back.history.add(back.time);
            back.visits++;
            back.delTime = 0;
            records.add(back);
            Store.save(this, false, records);
            Store.save(this, true, trash);
            clearInput();
            render();
            return;
        }

        List<String> ps = new ArrayList<>();
        if (phone.length() > 0) ps.add(phone);
        records.add(new Record(account, ps, village));
        Store.save(this, false, records);
        clearInput();
        render();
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
            r.updTime = System.currentTimeMillis();     // 打上改动时间，另一台才知道这条被改过
            Store.save(this, false, records);
            render();
            d.dismiss();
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
    /** 功能介绍的地道文案放在仓库根目录的 help.txt，改它不用重新打包；这里只是断网时的兜底 */
    private static final String[] HELP_URLS = {
            "https://raw.githubusercontent.com/roumo6/weixiu/main/help.txt",
            "https://cdn.jsdelivr.net/gh/roumo6/weixiu@main/help.txt",
            "https://ghproxy.net/https://raw.githubusercontent.com/roumo6/weixiu/main/help.txt",
            "https://gh-proxy.com/https://raw.githubusercontent.com/roumo6/weixiu/main/help.txt"
    };

    private static final String HELP_FALLBACK =
            "多人协作的维修记录工具：记录先存在本机，也能通过云端在几位同事之间同步，断网照常录入。\n\n"
            + "【录入项】\n"
            + "• 宽带账号（选填）\n"
            + "• 联系手机号（可填多个，点击直接拨号）\n"
            + "• 村庄地址（必填）\n\n"
            + "【常用操作】\n"
            + "1. 同一个号再录入会自动认成同一位客户，地址变更可确认修改，上门次数累加。\n"
            + "2. 点号码拨号，点账号复制，长按卡片可复制整条。\n"
            + "3. 删除先放回收站，随时可恢复；回收站里再删就是彻底删除，各手机都不会再出现。\n"
            + "4. 右下角 📋 复制全部，🗑 回收站，支持搜索、排序、每页 10 条翻页。\n"
            + "5. 顶部「同事」看已勾选同事的记录和回收站，进他回收站要他的分享密钥。\n"
            + "6. 下拉列表立即同步一次，打开着 App 时也会自动同步，连不上会自动重试。\n\n"
            + "⚠️ 提醒\n"
            + "卸载或清数据会清空本机记录；重新用同一个名字登录，云端那份会自动拉回来。";

    private void showHelp() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 16));
        box.setPadding(dp(18), dp(16), dp(18), dp(10));

        TextView title = new TextView(this);
        title.setText("功能介绍");
        title.setTextSize(17);
        title.setTextColor(TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(title);

        final TextView body = new TextView(this);
        body.setText(HELP_FALLBACK);
        body.setTextSize(13);
        body.setTextColor(Color.parseColor("#475467"));
        body.setLineSpacing(dp(3), 1f);
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        slp.topMargin = dp(10);
        box.addView(sv, slp);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        Button fb = new Button(this);
        fb.setText("问题反馈");
        fb.setTextSize(15);
        fb.setAllCaps(false);
        fb.setTextColor(BLUE);
        fb.setPadding(0, 0, 0, 0);
        fb.setBackground(border(Color.WHITE, BLUE, 8));
        Button ok = flatBtn("知道了", BLUE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(42), 1);
        blp.topMargin = dp(10);
        blp.rightMargin = dp(10);
        btns.addView(fb, blp);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, dp(42), 1);
        olp.topMargin = dp(10);
        btns.addView(ok, olp);
        box.addView(btns);
        ok.setOnClickListener(v -> d.dismiss());
        fb.setOnClickListener(v -> {
            d.dismiss();
            showFeedback();
        });

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.72f));
        }
        d.show();

        // 后台去仓库拿最新文案，拿到了就换掉，拿不到就继续用兜底那份
        new Thread(() -> {
            final String remote = fetchFirstOk(HELP_URLS);
            if (remote == null || remote.trim().length() == 0) return;
            final String clean = remote.replace("\r", "");
            runOnUiThread(() -> body.setText(clean));
        }).start();
    }

    /** 问题反馈：写好直接存到 Gitee 私库的 feedback 目录，照片一起传 */
    private void showFeedback() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 16));
        box.setPadding(dp(18), dp(16), dp(18), dp(12));

        TextView title = new TextView(this);
        title.setText("问题反馈");
        title.setTextSize(17);
        title.setTextColor(TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(title);

        TextView tip = new TextView(this);
        tip.setText("写清楚在哪里、做了什么、出现什么问题；会带上版本号和你的名字一起发过去。");
        tip.setTextSize(11);
        tip.setTextColor(LIGHT);
        tip.setPadding(0, dp(6), 0, dp(8));
        box.addView(tip);

        final EditText et = new EditText(this);
        et.setHint("比如：主页点编辑改手机号后，同事那边看不到新号码");
        et.setTextSize(13);
        et.setMinLines(4);
        et.setGravity(Gravity.TOP);
        et.setBackground(border(Color.parseColor("#f9fafb"), Color.parseColor("#d0d5dd"), 8));
        et.setPadding(dp(10), dp(8), dp(10), dp(8));
        box.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));

        // 描述下面：附图（选填，最多 3 张）
        fbPhotos.clear();
        fbThumbRow = new LinearLayout(this);
        fbThumbRow.setOrientation(LinearLayout.HORIZONTAL);
        fbThumbRow.setVisibility(View.GONE);
        fbThumbRow.setPadding(0, dp(8), 0, 0);
        box.addView(fbThumbRow);
        Button addPic = new Button(this);
        addPic.setText("＋ 照片");
        addPic.setTextSize(13);
        addPic.setAllCaps(false);
        addPic.setTextColor(BLUE);
        addPic.setPadding(0, 0, 0, 0);
        addPic.setBackground(border(Color.WHITE, BLUE, 8));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(88), dp(34));
        plp.topMargin = dp(8);
        box.addView(addPic, plp);
        addPic.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, REQ_PHOTO);
        });

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        Button send = flatBtn("发送", BLUE);
        Button no = flatBtn("取消", Color.parseColor("#8892a0"));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(42), 1);
        l1.rightMargin = dp(10);
        l1.topMargin = dp(12);
        btns.addView(send, l1);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, dp(42), 1);
        l2.topMargin = dp(12);
        btns.addView(no, l2);
        box.addView(btns);

        no.setOnClickListener(v -> d.dismiss());
        send.setOnClickListener(v -> {
            final String text = et.getText().toString().trim();
            if (text.length() < 5) {
                toast("写两句吧，方便我定位问题");
                return;
            }
            send.setEnabled(false);
            send.setText("提交中…");
            new Thread(() -> {
                String err = null;
                try {
                    String body = "问题描述：\n" + text
                            + "\n\n———— 自动带上 ————\n"
                            + "版本：" + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")\n"
                            + "名字：" + (myName().length() > 0 ? myName() : "未命名") + "\n"
                            + "手机：" + Build.MANUFACTURER + " " + Build.MODEL
                            + "，Android " + Build.VERSION.RELEASE + "\n"
                            + "时间：" + fmt(System.currentTimeMillis());
                    // 主通道：写进仓库的 feedback 文件夹，稳、快、随时能看
                    String stamp = fmt(System.currentTimeMillis())
                            .replace(" ", "_").replace(":", "").replace("-", "");
                    String who = myName().length() > 0 ? myName() : "unnamed";
                    int pics = 0;
                    for (int i = 0; i < fbPhotos.size(); i++) {
                        try {
                            byte[] jpg = compressPhoto(fbPhotos.get(i));
                            int code = postBytes(syncRepo(),
                                    "feedback/" + stamp + "_" + who + "_" + (i + 1) + ".jpg",
                                    syncToken(), jpg);
                            if (code == 200 || code == 201) pics++;
                        } catch (Exception ignored) {
                        }
                    }
                    if (pics > 0) body = body + "\n附图：" + pics + " 张（同名前缀的 .jpg）";
                    giteePut(syncRepo(), "feedback/" + stamp + "_" + who + ".txt", syncToken(), body);
                    // 主通道成了，先让用户松手，邮件在后台慢慢试
                    runOnUiThread(() -> {
                        send.setEnabled(true);
                        send.setText("发送");
                        d.dismiss();
                        toast("已提交，在 Gitee 的 feedback 文件夹里能看到");
                    });
                } catch (Exception e) {
                    err = msgOf(e);
                }
                final String why = err;
                if (why != null) {
                    runOnUiThread(() -> {
                        send.setEnabled(true);
                        send.setText("发送");
                        toast("没提交上：" + why + "，网络好了再点一次");
                    });
                }
            }).start();
        });

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    /** 反馈附图：横向缩略图，点一下删掉 */
    private void renderFbPhotos() {
        if (fbThumbRow == null) return;
        fbThumbRow.removeAllViews();
        fbThumbRow.setVisibility(fbPhotos.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < fbPhotos.size(); i++) {
            final int idx = i;
            FrameLayout cell = new FrameLayout(this);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(loadThumb(fbPhotos.get(i)));
            iv.setBackground(border(Color.WHITE, Color.parseColor("#d0d5dd"), 6));
            cell.addView(iv, new FrameLayout.LayoutParams(dp(56), dp(56)));
            TextView x = new TextView(this);
            x.setText("×");
            x.setTextSize(13);
            x.setTextColor(Color.WHITE);
            x.setGravity(Gravity.CENTER);
            x.setBackground(round(Color.parseColor("#66000000"), 20));
            FrameLayout.LayoutParams xp = new FrameLayout.LayoutParams(dp(18), dp(18));
            xp.gravity = Gravity.TOP | Gravity.END;
            xp.topMargin = dp(2);
            xp.rightMargin = dp(2);
            cell.addView(x, xp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(56), dp(56));
            lp.rightMargin = dp(8);
            fbThumbRow.addView(cell, lp);
            View.OnClickListener del = v -> {
                if (idx < fbPhotos.size()) fbPhotos.remove(idx);
                renderFbPhotos();
            };
            iv.setOnClickListener(del);
            x.setOnClickListener(del);
        }
    }

    /** 小缩略图，别把大图整个读进内存 */
    private Bitmap loadThumb(Uri u) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream is = getContentResolver().openInputStream(u);
            BitmapFactory.decodeStream(is, null, o);
            is.close();
            int s = 1;
            int big = Math.max(o.outWidth, o.outHeight);
            while (big / s > 240) s *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = s;
            is = getContentResolver().openInputStream(u);
            Bitmap bm = BitmapFactory.decodeStream(is, null, o);
            is.close();
            return bm;
        } catch (Exception e) {
            return null;
        }
    }

    /** 压缩到短边够看、体积压到 450KB 以内 */
    private byte[] compressPhoto(Uri u) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        InputStream is = getContentResolver().openInputStream(u);
        BitmapFactory.decodeStream(is, null, o);
        is.close();
        int s = 1;
        int big = Math.max(o.outWidth, o.outHeight);
        while (big / s > 1600) s *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = s;
        is = getContentResolver().openInputStream(u);
        Bitmap bm = BitmapFactory.decodeStream(is, null, o);
        is.close();
        if (bm == null) throw new Exception("图片读不出来");
        int q = 70;
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        bm.compress(Bitmap.CompressFormat.JPEG, q, bo);
        while (bo.size() > 450000 && q > 30) {
            q -= 15;
            bo = new ByteArrayOutputStream();
            bm.compress(Bitmap.CompressFormat.JPEG, q, bo);
        }
        byte[] out = bo.toByteArray();
        bm.recycle();
        return out;
    }

    /** 传一张图（二进制）到仓库，返回 HTTP 码 */
    private int postBytes(String repo, String path, String token, byte[] data) throws Exception {
        StringBuilder body = new StringBuilder();
        body.append("access_token=").append(enc(token));
        body.append("&content=").append(enc(Base64.encodeToString(data, Base64.NO_WRAP)));
        body.append("&message=").append(enc("维护记录反馈附图"));
        body.append("&branch=").append(enc("main"));
        String url = "https://gitee.com/api/v5/repos/" + repo + "/contents/" + enc(path);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(8000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        OutputStream os = c.getOutputStream();
        os.write(body.toString().getBytes("UTF-8"));
        os.flush();
        os.close();
        int code = c.getResponseCode();
        try {
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in != null) {
                byte[] buf = new byte[4096];
                while (in.read(buf) > 0) ;
                in.close();
            }
        } catch (Exception ignored) {
        }
        c.disconnect();
        return code;
    }

    /** 用 QQ 邮箱发反馈：先走 465 加密，不通再走 587 升级加密，两条都试 */
    private void sendMail(String user, String code, String to, String subject, String body) throws Exception {
        Exception first;
        try {
            sendVia(user, code, to, subject, body, 465, false);
            return;
        } catch (Exception e) {
            first = e;
        }
        try {
            sendVia(user, code, to, subject, body, 587, true);
        } catch (Exception e) {
            throw new Exception("465 和 587 都没通（" + msgOf(first) + " / " + msgOf(e) + "）");
        }
    }

    private void sendVia(String user, String code, String to, String subject, String body,
                         int port, boolean startTls) throws Exception {
        Smtp smtp = new Smtp("smtp.qq.com", port, startTls);
        try {
            if (!startTls) smtp.read();
            smtp.cmd("EHLO weixiu");
            smtp.cmd("AUTH LOGIN");
            smtp.cmd(b64(user));
            String auth = smtp.cmd(b64(code));
            if (!auth.startsWith("235")) {
                if (auth.contains("535")) throw new Exception("邮箱授权码不对");
                throw new Exception("登录被拒：" + auth.trim());
            }
            smtp.cmd("MAIL FROM:<" + user + ">");
            smtp.cmd("RCPT TO:<" + to + ">");
            String data = smtp.cmd("DATA");
            if (!data.startsWith("354")) throw new Exception("对方邮箱不收：" + data.trim());
            String head = "From: " + user + "\r\n"
                    + "To: " + to + "\r\n"
                    + "Subject: =?UTF-8?B?" + b64(subject) + "?=\r\n"
                    + "MIME-Version: 1.0\r\n"
                    + "Content-Type: text/plain; charset=UTF-8\r\n"
                    + "Content-Transfer-Encoding: base64\r\n\r\n";
            String sent = smtp.cmd(head + wrapB64(b64(body)));
            if (!sent.startsWith("250")) throw new Exception("邮件没被接收：" + sent.trim());
            smtp.bye();                      // 邮局常常已经断开了，收到没收到都不影响这封信 */

        } finally {
            smtp.close();
        }
    }

    private static String b64(String s) throws Exception {
        return android.util.Base64.encodeToString(s.getBytes("UTF-8"), android.util.Base64.NO_WRAP);
    }

    /** base64 正文按 76 字符折行，邮局规范要求 */
    private static String wrapB64(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i += 76) {
            sb.append(s, i, Math.min(i + 76, s.length())).append("\r\n");
        }
        return sb.toString();
    }

    /** 极简 SMTP 客户端：465 直接加密，587 用 STARTTLS 升级 */
    private static class Smtp {
        private java.net.Socket sock;
        private java.io.BufferedReader in;
        private java.io.BufferedWriter out;

        Smtp(String host, int port, boolean startTls) throws Exception {
            javax.net.ssl.SSLSocketFactory f =
                    (javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault();
            if (!startTls) {
                // 带上主机名建连：邮局靠 SNI 认人，缺了会被直接断开
                javax.net.ssl.SSLSocket ssl = (javax.net.ssl.SSLSocket) f.createSocket(host, port);
                ssl.setSoTimeout(8000);
                ssl.startHandshake();
                sock = ssl;
                init();
                return;
            }
            java.net.Socket plain = new java.net.Socket();
            plain.connect(new java.net.InetSocketAddress(host, port), 8000);
            plain.setSoTimeout(8000);
            sock = plain;
            init();
            read();                                  // 220 问候
            cmd("EHLO weixiu");
            String r = cmd("STARTTLS");
            if (!r.startsWith("220")) throw new Exception("对方不支持升级加密");
            javax.net.ssl.SSLSocket ssl =
                    (javax.net.ssl.SSLSocket) f.createSocket(plain, host, port, true);
            ssl.setSoTimeout(8000);
            ssl.startHandshake();
            sock = ssl;
            init();
            cmd("EHLO weixiu");                      // 升级后要重新打招呼
        }

        private void init() throws Exception {
            in = new java.io.BufferedReader(
                    new java.io.InputStreamReader(sock.getInputStream(), "UTF-8"));
            out = new java.io.BufferedWriter(
                    new java.io.OutputStreamWriter(sock.getOutputStream(), "UTF-8"));
        }

        String read() throws Exception {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = in.readLine()) != null) {
                sb.append(line);
                if (line.length() >= 4 && line.charAt(3) == ' ') break;
                if (line.length() < 4) break;
            }
            if (sb.length() == 0) throw new Exception("邮箱服务器把连接断了");
            return sb.toString();
        }

        String cmd(String c) throws Exception {
            out.write(c + "\r\n");
            out.flush();
            return read();
        }

        /** 道个别就走：不读回应，邮局这时候多半已经关了连接 */
        void bye() {
            try {
                out.write("QUIT\r\n");
                out.flush();
            } catch (Exception ignored) {
            }
        }

        void close() {
            try { if (sock != null) sock.close(); } catch (Exception ignored) {
            }
        }
    }

    /** 依次试几个源，取第一个能读到的文本（功能介绍用） */
    private String fetchFirstOk(String[] urls) {
        for (String u : urls) {
            try {
                String s = fetchTextFast(u + (u.contains("?") ? "&" : "?") + "t=" + System.currentTimeMillis());
                if (s != null && s.trim().length() > 20) return s;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    // ==================== 回收站（底部面板） ====================
    private void showTrashSheet() {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(roundTop(Color.WHITE, 20));
        panel.setPadding(dp(12), dp(12), dp(12), dp(16));

        // 标题行：回收站 + 搜索 + 排序 + 关闭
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
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));      // 撑满，面板拉到屏幕顶

        // 底部一行：共N条 + 第x/y页 + 上/下一页
        LinearLayout pageBar = new LinearLayout(this);
        pageBar.setGravity(Gravity.CENTER_VERTICAL);
        pageBar.setPadding(0, dp(8), 0, 0);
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
                if (trashPage < 1) trashPage = 1;
                int from = (trashPage - 1) * PAGE_SIZE;
                int to = Math.min(from + PAGE_SIZE, filtered.size());
                pageInfo.setText("共" + filtered.size() + "条 · 第" + trashPage + "/" + totalPage + "页");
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
                    final String oneNum = r.allNumbers().isEmpty() ? "" : r.allNumbers().get(0);
                    phone.setOnClickListener(v -> {
                        if (oneNum.length() > 0) dial(oneNum);
                    });
                    phone.setOnLongClickListener(v -> {
                        copy(join(r.allNumbers()));
                        toast("号码已复制");
                        return true;
                    });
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
                        unPermDeleted(r);                      // 恢复就不算彻底删除了
                        r.delTime = 0;
                        r.time = System.currentTimeMillis();   // 恢复算一次改动，盖过云端那条旧的删除记录
                        r.updTime = r.time;
                        records.add(r);
                        Store.save(MainActivity.this, false, records);
                        Store.save(MainActivity.this, true, trash);
                        render();
                        trashRefresh.run();
                    });
                    item.addView(restore, new LinearLayout.LayoutParams(dp(30), dp(30)));

                    Button del = circleBtn("删", Color.parseColor("#ef4444"));
                    del.setOnClickListener(v -> new AlertDialog.Builder(MainActivity.this)
                            .setTitle("永久删除").setMessage("删除后无法找回，确定？")
                            .setPositiveButton("删除", (d, w) -> {
                                trash.remove(r);
                                markPermDeleted(r);      // 记住“这条彻底删了”，云端和别的手机都别再送回来
                                Store.save(MainActivity.this, true, trash);
                                trashRefresh.run();
                                schedulePush();          // 马上把这条墓碑传上去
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

        prev.setOnClickListener(v -> {
            if (trashPage > 1) {
                trashPage--;
                trashRefresh.run();
                sv.scrollTo(0, 0);
            }
        });
        next.setOnClickListener(v -> {
            int total = Math.max(1, (trash.size() + PAGE_SIZE - 1) / PAGE_SIZE);
            if (trashPage < total) {
                trashPage++;
                trashRefresh.run();
                sv.scrollTo(0, 0);
            }
        });

        dialog.setContentView(panel);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
            w.setGravity(Gravity.BOTTOM);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.45f);
        }
        dialog.show();
        trashRefresh.run();
    }

    // ==================== 同事（只读查看） ====================

    /** 固定的同事同步地址（填一次就一直记住，比如 NAS 上的 weixiu.json） */
    private String peerUrl() {
        return getSharedPreferences("weixiu_store", MODE_PRIVATE).getString("peer_url", "");
    }

    private void savePeerUrl(String u) {
        getSharedPreferences("weixiu_store", MODE_PRIVATE).edit().putString("peer_url", u).apply();
    }

    /** 仓库名运行时才拼出来，dex 里不会出现完整字符串 */
    private static String defaultRepo() {
        StringBuilder sb = new StringBuilder();
        sb.append("ro").append("u").append("-").append("mo").append("/");
        sb.append("wei").append("xiu").append("-").append("sy").append("nc");
        return sb.toString();
    }

    /** 还原同步令牌：只在内存里出现，不落日志 */
    private static String defaultToken() {
        try {
            String hex = K_HEX[0] + K_HEX[1];
            byte[] key = new byte[16];
            for (int i = 0; i < 16; i++)
                key[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding");
            c.init(javax.crypto.Cipher.DECRYPT_MODE,
                    new javax.crypto.spec.SecretKeySpec(key, "AES"));
            byte[] d = c.doFinal(android.util.Base64.decode(TOK_C, android.util.Base64.DEFAULT));
            return new String(d, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private void checkUpdate() {
        checkUpdate(false);
    }

    /** manual=true 时由用户手动点「检查更新」触发，会给出结果提示；自动检查静默失败 */
    private void checkUpdate(final boolean manual) {
        final Dialog busy = manual ? showBusy("正在检查更新…") : null;
        new Thread(() -> {
            String json;
            try {
                json = fetchUpdateJson();
            } catch (Exception e) {
                if (busy != null) runOnUiThread(busy::dismiss);
                if (manual) {
                    runOnUiThread(() -> toast("检查更新失败：" + msgOf(e)
                            + "\n可换个网络（如流量/WiFi）再试"));
                    return;
                }
                // 自动检查第一次失败时，过 6 秒再补一次（常见于刚开 App 网络还没连上）
                if (autoRetry < 1) {
                    autoRetry++;
                    new Handler(Looper.getMainLooper())
                            .postDelayed(this::checkUpdate, 6000);
                }
                return;
            }
            autoRetry = 0;
            if (busy != null) runOnUiThread(busy::dismiss);
            try {
                JSONObject root = new JSONObject(json);
                int remoteCode = root.optInt("versionCode", 0);
                String remoteName = root.optString("versionName", "");
                String apkUrl = root.optString("apkUrl", "");
                String log = root.optString("updateLog", "");
                if (remoteCode <= BuildConfig.VERSION_CODE || apkUrl.length() == 0) {
                    if (manual) runOnUiThread(() ->
                            toast("已是最新版本 " + BuildConfig.VERSION_NAME));
                    return;
                }
                // 自动检查时，用户选过「本版不再提示」就跳过；手动检查不受此限制
                int skip = getSharedPreferences("weixiu_store", MODE_PRIVATE)
                        .getInt("skip_ver", 0);
                if (!manual && remoteCode == skip) return;
                final int code = remoteCode;
                runOnUiThread(() -> showUpdateDialog(remoteName, log, apkUrl, code));
            } catch (Exception e) {
                if (manual) runOnUiThread(() -> toast("更新信息解析失败：" + msgOf(e)));
            }
        }).start();
    }

    private String msgOf(Throwable t) {
        String m = t.getMessage();
        return (m == null || m.length() == 0) ? t.getClass().getSimpleName() : m;
    }

    /** 几个更新源同时请求，谁先拿到有效内容就用谁；单个源卡住也不会拖慢整体 */
    private String fetchUpdateJson() throws Exception {
        final long stamp = System.currentTimeMillis();
        final ExecutorService pool = Executors.newFixedThreadPool(UPDATE_URLS.length);
        final LinkedBlockingQueue<Object> done = new LinkedBlockingQueue<>();
        for (final String u : UPDATE_URLS) {
            pool.execute(() -> {
                try {
                    // 加时间戳，绕开 CDN 缓存，刚发布的新版本也能立刻读到
                    String s = fetchTextFast(u + (u.contains("?") ? "&" : "?") + "t=" + stamp);
                    if (s != null && s.trim().startsWith("{")) done.offer(s);
                    else done.offer(new Exception("返回内容异常"));
                } catch (Exception e) {
                    done.offer(e);
                }
            });
        }
        String result = null;
        Exception last = null;
        int failed = 0;
        final long deadline = System.currentTimeMillis() + 7000;
        while (failed < UPDATE_URLS.length) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 0) break;
            Object o = done.poll(left, TimeUnit.MILLISECONDS);
            if (o == null) break;
            if (o instanceof String) {
                result = (String) o;
                break;
            }
            last = (Exception) o;
            failed++;
        }
        pool.shutdownNow();
        if (result == null) throw (last != null ? last : new Exception("连接超时"));
        return result;
    }

    /** 轻量取文本：超时短，边读边断，避免一个坏源拖住整个检查 */
    private String fetchTextFast(String link) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(link).openConnection();
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(4000);
        conn.setRequestProperty("Cache-Control", "no-cache");
        try {
            BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    private void showUpdateDialog(String remoteName, String log, String apkUrl, int remoteCode) {
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("发现新版本 " + remoteName);
        b.setMessage("更新内容：\n" + log);
        b.setPositiveButton("下载更新", (d, w) -> {
            if (!askInstallPermission()) return;      // 没开安装权限：先去开，别等下载完才拦
            downloadUpdate(apkUrl);
        });
        b.setNeutralButton("本版不再提示", (d, w) ->
                getSharedPreferences("weixiu_store", MODE_PRIVATE)
                        .edit().putInt("skip_ver", remoteCode).apply());
        b.setNegativeButton("稍后", null);
        b.setCancelable(false);
        b.show();
    }

    /** App 内下载，下完直接弹系统安装界面，不用再去通知栏 */
    private void downloadUpdate(final String url) {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 14));
        box.setPadding(dp(18), dp(16), dp(18), dp(16));

        final TextView tv = new TextView(this);
        tv.setText("正在下载更新…0%");
        tv.setTextSize(13);
        tv.setTextColor(TEXT);
        box.addView(tv);

        final ProgressBar pb = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(0);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        plp.topMargin = dp(12);
        box.addView(pb, plp);

        TextView tip = new TextView(this);
        tip.setText("下完会自动弹出安装界面");
        tip.setTextSize(11);
        tip.setTextColor(LIGHT);
        tip.setPadding(0, dp(8), 0, 0);
        box.addView(tip);

        dlg.setContentView(box);
        dlg.setCancelable(true);
        final boolean[] cancelled = {false};
        dlg.setOnCancelListener(d -> cancelled[0] = true);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.78f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();

        // 国内有些网络连不上 github.com，就按顺序换几条加速线路再试
        final java.util.List<String> links = new java.util.ArrayList<>();
        links.add(url);
        if (url.contains("github.com")) {
            links.add("https://gh-proxy.com/" + url);
            links.add("https://ghproxy.net/" + url);
            links.add("https://ghfast.top/" + url);
        }

        new Thread(() -> {
            final File out = new File(getCacheDir(), "weixiu-update.apk");
            for (int i = 0; i < links.size(); i++) {
                final int line = i + 1;
                final int lines = links.size();
                runOnUiThread(() -> {
                    pb.setProgress(0);
                    tv.setText("正在下载更新…0%" + (lines > 1 ? "（线路" + line + "/" + lines + "）" : ""));
                });
                boolean done = pullApk(links.get(i), out, dlg, cancelled, pb, tv);
                if (done) return;                       // 成功（或用户主动取消）就结束
            }
            runOnUiThread(() -> {
                dlg.dismiss();
                toast("几条线路都连不上，让同事先把安装包直接发过去装一次");
            });
        }).start();
    }

    /** 从一条线路下载安装包；成功就拉起安装并返回 true，失败返回 false 交给下一条线路 */
    private boolean pullApk(final String link, final File out, final Dialog dlg,
                            final boolean[] cancelled, final ProgressBar pb, final TextView tv) {
        HttpURLConnection conn = null;
        InputStream in = null;
        FileOutputStream fos = null;
        try {
            conn = (HttpURLConnection) new URL(link).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(20000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            final int total = conn.getContentLength();
            in = conn.getInputStream();
            fos = new FileOutputStream(out);
            byte[] buf = new byte[8192];
            int n, sum = 0, lastShown = -1;
            while ((n = in.read(buf)) > 0) {
                if (cancelled[0]) break;
                fos.write(buf, 0, n);
                sum += n;
                if (total > 0) {
                    final int pct = (int) (sum * 100L / total);
                    if (pct != lastShown) {
                        lastShown = pct;
                        runOnUiThread(() -> {
                            pb.setProgress(pct);
                            tv.setText("正在下载更新…" + pct + "%");
                        });
                    }
                }
            }
            fos.flush();
            fos.close();
            fos = null;
            if (cancelled[0]) {
                runOnUiThread(() -> toast("已取消下载"));
                return true;
            }
            if (total > 0 && sum < total) return false;     // 下不全，换条线路
            runOnUiThread(() -> {
                dlg.dismiss();
                installApk(out);
            });
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            try { if (fos != null) fos.close(); } catch (Exception ignored) { }
            try { if (in != null) in.close(); } catch (Exception ignored) { }
            if (conn != null) conn.disconnect();
        }
    }

    /** 下载之前先确认能装：没开「安装未知应用」直接引导去开，返回 false 表示先别下 */
    private boolean askInstallPermission() {
        if (Build.VERSION.SDK_INT < 26) return true;
        try {
            if (getPackageManager().canRequestPackageInstalls()) return true;
        } catch (Exception ignored) {
        }
        new AlertDialog.Builder(this)
                .setTitle("先开安装权限")
                .setMessage("更新要先允许「维护记录」安装应用。\n点「去开启」把开关打开，回来再点「下载更新」就会直接下、下完自动装。")
                .setPositiveButton("去开启", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception e) {
                        toast("请到系统设置里打开「安装未知应用」");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
        return false;
    }

    /** 拉起系统安装界面；没开「安装未知应用」时引导去开 */
    private void installApk(File apk) {
        if (!apk.exists() || apk.length() < 1024 * 10) {
            toast("安装包不完整，请重新点「下载更新」");
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                    .setTitle("还差一步")
                    .setMessage("系统需要允许「维护记录」安装应用。\n点「去开启」，把开关打开后回来再点一次「下载更新」。")
                    .setPositiveButton("去开启", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            toast("请到系统设置里打开「安装未知应用」");
                        }
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        try {
            Uri uri = Uri.parse("content://" + APK_AUTHORITY + apk.getAbsolutePath());
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("打不开安装界面：" + msgOf(e));
        }
    }

    /** 小号的「处理中」弹窗 */
    private Dialog showBusy(String text) {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(round(Color.parseColor("#ee000000"), 12));
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminate(true);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(22), dp(22));
        box.addView(pb, plp);
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(10);
        box.addView(tv, tlp);
        d.setContentView(box);
        d.setCancelable(false);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
        return d;
    }

    /** 下载并解析同事的 JSON（同时兼容共享链接和备份文件两种格式） */
    private List<Record> fetchPeer(String link) throws Exception {
        return parsePeer(fetchUrlText(link));
    }

    /** 直接 URL 取文本（NAS / catbox 这类直链用它） */
    private String fetchUrlText(String link) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(link).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return sb.toString();
    }

    /** 用「条数 + 最新时间 + 总上门次数」当指纹，判断同事那边有没有新东西 */
    private String peerSig(List<Record> list) {
        long maxT = 0;
        int visits = 0;
        for (Record r : list) {
            if (r.time > maxT) maxT = r.time;
            visits += r.visits;
        }
        return list.size() + "-" + maxT + "-" + visits;
    }

    /** 后台拉一次所有人的记录（没配置就什么都不做） */
    private void autoPullPeers() {
        final boolean useApi = hasSyncCfg();
        final String link = peerUrl();
        if (!useApi && link.length() == 0) return;
        new Thread(() -> {
            try {
                final List<Record> list = useApi
                        ? pullEveryone(syncRepo(), syncToken(), myFile())
                        : parsePeer(fetchUrlText(link));
                if (list == null) return;
                final String sig = peerSig(list);
                final String old = getSharedPreferences("weixiu_store", MODE_PRIVATE)
                        .getString("peer_sig", "");
                peerCache = list;
                runOnUiThread(() -> {
                    if (!sig.equals(old)) {
                        getSharedPreferences("weixiu_store", MODE_PRIVATE)
                                .edit().putString("peer_sig", sig).apply();
                        if (old.length() > 0) toast("同事记录有更新，共 " + list.size() + " 条");
                    }
                });
            } catch (Exception ignored) {
                // 没网/NAS 没开就不提示，避免每次开 App 都弹错
            }
        }).start();
    }

    private List<Record> peerCache = new ArrayList<>();

    // ==================== Gitee 私有仓库云同步（多人共用一个仓库） ====================
    // 规则：每人只写自己名字的 json（kunpeng.json / yupeng.json …），
    // 拉取时把仓库里所有人的 json 合起来看，每条记录都标着是谁上传的。

    /** 口令（至少6位）只存哈希，云端 json 里也只放哈希，不存明文 */
    private static String hash(String s) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(s.hashCode());
        }
    }

    /** 这台手机的指纹：厂商+型号+系统给的设备号，取一段哈希当身份证（一机一号靠它） */
    private String deviceTag() {
        String id = "";
        try {
            id = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        } catch (Exception ignored) {
        }
        String raw = Build.MANUFACTURER + "|" + Build.MODEL + "|" + (id == null ? "" : id);
        String h = hash(raw);
        return h.length() >= 16 ? h.substring(0, 16) : h;
    }

    private String deviceModel() {
        return Build.MANUFACTURER + " " + Build.MODEL;
    }

    /** 云端 devices.json：哪台手机注册了哪个账号 */
    private JSONObject devicesMap(String repo, String token) {
        try {
            String t = giteeGet(repo, "devices.json", token);
            if (t != null && t.trim().startsWith("{")) return new JSONObject(t);
        } catch (Exception ignored) {
        }
        return new JSONObject();
    }

    /** 把「这台手机 ↔ 这个账号」记到云端（后台写，失败不打扰） */
    private void deviceBind(final String nm) {
        final String repo = syncRepo(), token = syncToken();
        new Thread(() -> {
            try {
                JSONObject map = devicesMap(repo, token);
                JSONObject me = new JSONObject();
                me.put("name", nm);
                me.put("model", deviceModel());
                me.put("at", fmt(System.currentTimeMillis()));
                map.put(deviceTag(), me);
                giteePut(repo, "devices.json", token, map.toString(2));
            } catch (Exception ignored) {
            }
        }).start();
    }

    /** 注销时把这台手机的绑定也从云端抹掉，以后可以在这台手机上重新注册 */
    private void deviceUnbind(final String nm) {
        final String repo = syncRepo(), token = syncToken();
        new Thread(() -> {
            try {
                JSONObject map = devicesMap(repo, token);
                JSONObject me = map.optJSONObject(deviceTag());
                if (me != null && (nm.length() == 0 || nm.equals(me.optString("name", "")))) {
                    map.remove(deviceTag());
                    giteePut(repo, "devices.json", token, map.toString(2));
                }
            } catch (Exception ignored) {
            }
        }).start();
    }

    /** 现在有没有网。没网就别让人新建/改名，免得本地起了名字云端却没文件 */
    private boolean offline() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni == null || !ni.isConnected();
        } catch (Exception e) {
            return false;
        }
    }

    private String myPwdHash() {
        return cfg("sync_pwd");
    }

    /** 我的密码明文（本机也留一份，方便写进云端给别人看） */
    private String myPwdText() {
        return cfg("sync_pwd_text");
    }

    /** 设置我的密码：哈希 + 明文都存 */
    private void setMyPwd(final String plain) {
        setCfg("sync_pwd", hash(plain));
        setCfg("sync_pwd_text", plain);
    }

    /** 输入的密码是不是我现在这个密码（老的只有哈希也认） */
    private boolean isMyPwd(final String in) {
        if (in == null || in.length() == 0) return false;
        String t = myPwdText();
        if (t.length() > 0) return in.equals(t);
        return myPwdHash().length() > 0 && hash(in).equals(myPwdHash());
    }

    /** 云端这个账号的密码是不是 in：pwd 是明文就比明文，是老的 64 位哈希就比哈希 */
    private boolean cloudPwdOk(final JSONObject o, final String in, final String knownHash) {
        String text = o.optString("pwd_text", "");      // 过渡版本写过的字段，读到也认
        if (text.length() > 0) {
            if (in != null && in.length() > 0) return text.equals(in);
            return knownHash.length() > 0 && hash(text).equals(knownHash);
        }
        String p = o.optString("pwd", "");
        if (p.length() == 0) return true;                                  // 老账号没设过密码
        boolean hex = p.matches("[0-9a-f]{64}");
        if (hex) {
            if (in != null && in.length() > 0) return p.equals(hash(in));
            return knownHash.length() == 0 || p.equals(knownHash);
        }
        if (in != null && in.length() > 0) return p.equals(in);             // 明文直接比
        return knownHash.length() == 0 || hash(p).equals(knownHash);
    }

    /** 我的备份内容（带 owner + pwd 哈希） */
    private String myBackup() throws Exception {
        JSONObject o = new JSONObject(Store.buildBackup(this, myName()));
        // pwd 就一份：知道明文就写明文（别人在 Gitee 上直接能看到、照着输），
        // 老账号暂时不知道明文就仍写哈希，改一次密码就会变成明文
        String pt = myPwdText();
        String h = myPwdHash();
        if (pt.length() > 0) o.put("pwd", pt);
        else if (h.length() > 0) o.put("pwd", h);
        String sk = cfg("share_key");
        if (sk.length() > 0) {
            o.put("share", hash(sk));      // 老版本认这个哈希
            o.put("share_key", sk);        // 新版本直接显示 6 位数字
        } else {
            String sh = cfg("share_pwd");  // 老配置里只有哈希，先沿用
            if (sh.length() > 0) o.put("share", sh);
        }
        // 彻底删掉的记录：id + 号码指纹都写进去，自己这份文件里也不再带上这些记录
        JSONArray perm = new JSONArray();
        synchronized (permDeleted) {
            for (Long id : permDeleted) perm.put(id);
        }
        o.put("deleted", perm);
        JSONArray permNum = new JSONArray();
        synchronized (permNums) {
            for (String k : permNums) permNum.put(k);
        }
        o.put("deletedNum", permNum);
        // 勾了哪几位同事、解锁过哪几位：跟着自己那份文件走，换账号/换手机拉回来就自动勾上
        JSONArray ckArr = new JSONArray();
        for (String w : peerChecked) {
            if (w.length() > 0) ckArr.put(w);
        }
        o.put("checked", ckArr);
        // 解锁名单不上云：密钥一换就必须重新输，上云会让「换密钥断开」永远失效
        o.put("unlocked", new JSONArray());
        o.put("records", dropPermDeleted(o.optJSONArray("records")));
        o.put("trash", dropPermDeleted(o.optJSONArray("trash")));
        return o.toString(2);
    }

    /** 上传前把已彻底删除的从数组里剔掉 */
    private JSONArray dropPermDeleted(JSONArray arr) {
        JSONArray out = new JSONArray();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject j = arr.optJSONObject(i);
            if (j == null) continue;
            Record r = Record.fromJson(j);
            if (isPermDeleted(r)) continue;
            out.put(j);
        }
        return out;
    }

    /** 云端某个名字的文件是否被占用：null=没人用；""=能用；否则返回占用原因 */
    private String nameTaken(String nm, String pwd) {
        try {
            String old = giteeGet(syncRepo(), nm + ".json", syncToken());
            if (old == null || old.trim().length() == 0) return null;
            JSONObject o = new JSONObject(old);
            String p = o.optString("pwd", "");
            String pt = o.optString("pwd_text", "");
            if (p.length() == 0 && pt.length() == 0) return null;   // 老文件没设密码，允许接管
            if (cloudPwdOk(o, pwd, "")) return null;                // 密码对得上，是自己
            return "taken";
        } catch (Exception e) {
            return "offline";                           // 真连不上：不许新建，别建出个云端没文件的空账号
        }
    }

    /** 头像和名字（QQ 那种：圆形头像里放名字首字母） */
    private void updateAvatar() {
        if (tvAvatar == null || tvMyName == null) return;
        String n = myName();
        if (n.length() > 0) {
            tvAvatar.setText(n.substring(0, 1).toUpperCase());
            tvAvatar.setTextColor(Color.WHITE);
            tvAvatar.setBackground(round(BLUE, 100));
            tvMyName.setText(n);
            tvMyName.setTextColor(TEXT);
        } else {
            tvAvatar.setText("?");
            tvAvatar.setTextColor(Color.WHITE);
            tvAvatar.setBackground(round(Color.parseColor("#c0c7d2"), 100));
            tvMyName.setText("");
            tvMyName.setTextColor(LIGHT);
        }
    }

    /** 删除 Gitee 上的某个文件（改名时清理旧文件用） */
    private void giteeDel(String repo, String path, String token) throws Exception {
        forgetMeta(repo + "/" + path);
        JSONObject meta = giteeMeta(repo, path, token);
        if (meta == null) return;
        String sha = meta.optString("sha", "");
        if (sha.length() == 0) return;
        String url = "https://gitee.com/api/v5/repos/" + repo + "/contents/" + enc(path)
                + "?access_token=" + enc(token) + "&sha=" + enc(sha)
                + "&message=" + enc("改名清理旧文件 " + path);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("DELETE");
        c.setConnectTimeout(6000);
        c.setReadTimeout(8000);
        int code = c.getResponseCode();
        if (code != 200 && code != 204) throw new Exception("HTTP " + code);
        forgetMeta(repo + "/" + path);
    }

    private String cfg(String k) {
        String v = getSharedPreferences("weixiu_store", MODE_PRIVATE).getString(k, "");
        return v == null ? "" : v;
    }

    private void setCfg(String k, String v) {
        getSharedPreferences("weixiu_store", MODE_PRIVATE).edit().putString(k, v).apply();
    }

    /** 名字只留字母数字下划线横线，全小写：填「Kun Peng」也会变成 kunpeng */
    private String safeName(String n) {
        if (n == null) return "";
        n = n.trim().toLowerCase(Locale.US);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n.length(); i++) {
            char ch = n.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')
                    || ch == '_' || ch == '-') sb.append(ch);
        }
        return sb.toString();
    }

    /** 我的名字（拼音），没填就从旧配置里的文件名反推 */
    private String myName() {
        String n = cfg("sync_name");
        if (n.length() == 0) {
            String old = cfg("up_path");
            if (old.endsWith(".json")) n = old.substring(0, old.length() - 5);
            if ("weixiu".equals(safeName(n))) n = "";   // 旧版共用的那个文件不算名字
        }
        return safeName(n);
    }

    /** 我上传的文件名，比如 kunpeng.json */
    private String myFile() {
        String n = myName();
        return n.length() == 0 ? "" : n + ".json";
    }

    private String syncRepo() {
        String r = cfg("sync_repo");
        if (r.length() == 0) r = cfg("up_repo").length() > 0 ? cfg("up_repo") : cfg("dl_repo");
        if (r.length() == 0) r = DEFAULT_REPO;
        return r.trim();
    }

    private String syncToken() {
        String t = cfg("sync_token");
        if (t.length() == 0) t = cfg("up_token").length() > 0 ? cfg("up_token") : cfg("dl_token");
        if (t.length() == 0) t = defaultToken();
        return t.trim();
    }

    private boolean hasSyncCfg() {
        return syncRepo().length() > 0 && syncToken().length() > 0 && myFile().length() > 0;
    }

    private String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    /** 刚拉过的文件短暂记住 8 秒，避免下拉时对同一个文件连发两次请求 */
    private final Map<String, String> metaCache = new HashMap<>();
    private final Map<String, Long> metaCacheAt = new HashMap<>();
    /** 每个文件最近一次写入后的 sha，上传时直接带上，省掉一次「先查 sha」的请求 */
    private final Map<String, String> shaCache = new HashMap<>();

    private String shaOf(String key) {
        synchronized (shaCache) {
            String v = shaCache.get(key);
            return v == null ? "" : v;
        }
    }

    private void rememberMeta(String key, String body, String sha) {
        synchronized (metaCache) {
            metaCache.put(key, body);
            metaCacheAt.put(key, System.currentTimeMillis());
            if (sha.length() > 0) shaCache.put(key, sha);
        }
    }

    private void forgetMeta(String key) {
        synchronized (metaCache) {
            metaCache.remove(key);
            metaCacheAt.remove(key);
        }
        synchronized (shaCache) {
            shaCache.remove(key);       // sha 也一起清，免得拿着过期的去写，一直 409
        }
    }

    /** 读取 Gitee 仓库里某个文件的元信息（含 sha 和 base64 内容），读不到返回 null */
    private JSONObject giteeMeta(String repo, String path, String token) throws Exception {
        if (path == null) path = "";
        path = path.trim();
        if (path.length() == 0) return null;      // 没有文件名就别去要元信息（会返回目录列表）
        final String key = repo + "/" + path;
        synchronized (metaCache) {
            Long at = metaCacheAt.get(key);
            if (at != null && System.currentTimeMillis() - at < 8000 && metaCache.containsKey(key)) {
                return new JSONObject(metaCache.get(key));
            }
        }
        String url = "https://gitee.com/api/v5/repos/" + repo + "/contents/" + enc(path)
                + "?access_token=" + enc(token) + "&ref=main";
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(8000);
        c.setRequestProperty("Accept", "application/json");
        int code = c.getResponseCode();
        if (code == 404 || code == 400) return null;   // 文件还不存在，当成新建
        if (code != 200) {
            throw new Exception("HTTP " + code);
        }
        StringBuilder sb = new StringBuilder();
        BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
        String l;
        while ((l = br.readLine()) != null) sb.append(l);
        br.close();
        String body = sb.toString().trim();
        if (body.length() == 0 || body.startsWith("[")) return null;   // 拿到的是目录列表，不是文件
        JSONObject o = new JSONObject(body);
        rememberMeta(key, body, o.optString("sha", ""));
        return o;
    }

    /** 列出仓库根目录下的文件（返回 JSONArray，失败抛异常） */
    private JSONArray giteeList(String repo, String token) throws Exception {
        String url = "https://gitee.com/api/v5/repos/" + repo + "/contents/"
                + "?access_token=" + enc(token) + "&ref=main";
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(8000);
        c.setRequestProperty("Accept", "application/json");
        int code = c.getResponseCode();
        if (code == 404) return new JSONArray();       // 空仓库
        if (code != 200) throw new Exception("HTTP " + code);
        StringBuilder sb = new StringBuilder();
        BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
        String l;
        while ((l = br.readLine()) != null) sb.append(l);
        br.close();
        String body = sb.toString().trim();
        if (body.startsWith("[")) return new JSONArray(body);
        return new JSONArray();
    }

    /** 从 Gitee 拉文件正文（解 base64） */
    private String giteeGet(String repo, String path, String token) throws Exception {
        JSONObject o = giteeMeta(repo, path, token);
        if (o == null) return null;
        String b64 = o.optString("content", "").replaceAll("\\s", "");
        if (b64.length() == 0) return null;
        return new String(Base64.decode(b64, Base64.DEFAULT), "UTF-8");
    }

    /** 写入 Gitee（有 sha 就直接更新，sha 过期再查一次重试） */
    private void giteePut(String repo, String path, String token, String text) throws Exception {
        final String key = repo + "/" + path;
        int code = 0;
        for (int round = 0; round < 3; round++) {
            String sha = shaOf(key);
            code = putOnce(repo, path, token, text, sha);
            if (code == 200 || code == 201) {
                forgetMeta(key);                              // 内容变了，缓存的旧正文作废
                return;
            }
            if (code != 400 && code != 409 && code != 422) break;
            forgetMeta(key);                                  // sha 过期：重新问一次真实 sha 再写
            if (round < 2) {
                try {
                    Thread.sleep(700);
                } catch (InterruptedException ignored) {
                }
            }
        }
        throw new Exception("HTTP " + code);
    }

    private int putOnce(String repo, String path, String token, String text, String sha) throws Exception {
        StringBuilder body = new StringBuilder();
        body.append("access_token=").append(enc(token));
        body.append("&content=").append(enc(Base64.encodeToString(text.getBytes("UTF-8"), Base64.NO_WRAP)));
        body.append("&message=").append(enc("维护记录自动同步 " + fmt(System.currentTimeMillis())));
        body.append("&branch=").append(enc("main"));
        String method = "POST";
        if (sha != null && sha.length() > 0) {
            body.append("&sha=").append(enc(sha));
            method = "PUT";
        }
        String url = "https://gitee.com/api/v5/repos/" + repo + "/contents/" + enc(path);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setDoOutput(true);
        c.setConnectTimeout(8000);
        c.setReadTimeout(20000);      // 写大文件慢，给够时间，别刚发出去就判超时
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        OutputStream os = c.getOutputStream();
        os.write(body.toString().getBytes("UTF-8"));
        os.flush();
        os.close();
        int code = c.getResponseCode();
        if (code == 200 || code == 201) {
            // 响应里带着新的 sha，记下来下次直接用
            try {
                StringBuilder sb = new StringBuilder();
                BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                String l;
                while ((l = br.readLine()) != null) sb.append(l);
                br.close();
                JSONObject o = new JSONObject(sb.toString());
                String ns = o.optString("sha", "");
                JSONObject content = o.optJSONObject("content");
                if (content != null) ns = content.optString("sha", ns);
                if (ns.length() > 0) {
                    synchronized (metaCache) {
                        shaCache.put(repo + "/" + path, ns);
                    }
                }
            } catch (Exception ignored) {
            }
        } else {
            try {
                c.getErrorStream().close();
            } catch (Exception ignored) {
            }
        }
        return code;
    }

    /** 第一次打开时，先给自己起个拼音名字，起完才会同步 */
    private void ensureName() {
        if (myName().length() > 0) return;
        showNameDialog();
    }

    /** 起名字：拼音名字 + 至少 6 位口令（防止别人用同一个名字顶掉你的文件） */
    private void showNameDialog() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 14));
        box.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView title = new TextView(this);
        title.setText("给自己起个名字");
        title.setTextSize(17);
        title.setTextColor(TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(title);

        final EditText et = new EditText(this);
        et.setHint("名字：拼音，如 kunpeng");
        et.setTextSize(15);
        et.setSingleLine(true);
        et.setTextColor(TEXT);
        et.setHintTextColor(Color.parseColor("#8a94a6"));
        et.setBackground(border(Color.parseColor("#f9fafb"), Color.parseColor("#d0d5dd"), 8));
        et.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(12);
        box.addView(et, elp);

        final EditText etPwd = new EditText(this);
        etPwd.setHint("口令：至少 6 位");
        etPwd.setTextSize(15);
        etPwd.setSingleLine(true);
        etPwd.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etPwd.setTextColor(TEXT);
        etPwd.setHintTextColor(Color.parseColor("#8a94a6"));
        etPwd.setBackground(border(Color.parseColor("#f9fafb"), Color.parseColor("#d0d5dd"), 8));
        etPwd.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(10);
        box.addView(etPwd, plp);

        TextView pick = new TextView(this);
        pick.setText("已有账号？点这里，输账号和密码登录");
        pick.setTextSize(12);
        pick.setTextColor(BLUE);
        pick.setPadding(dp(2), dp(10), dp(2), dp(2));
        box.addView(pick);

        Button ok = flatBtn("保存并开始同步", BLUE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        blp.topMargin = dp(14);
        box.addView(ok, blp);

        pick.setOnClickListener(v -> {
            d.dismiss();
            showAddAccountDialog();
        });

        TextView netNote = new TextView(this);
        netNote.setText("断网时不能新建账号：先连上网络再点保存");
        netNote.setTextSize(11);
        netNote.setTextColor(Color.parseColor("#98a2b3"));
        netNote.setPadding(dp(2), dp(8), dp(2), 0);
        box.addView(netNote);

        ok.setOnClickListener(v -> {
            final String nm = safeName(et.getText().toString());
            final String pwd = etPwd.getText().toString().trim();
            if (nm.length() == 0) {
                toast("名字要用拼音字母，比如 kunpeng");
                return;
            }
            if (pwd.length() < 6) {
                toast("口令至少 6 位");
                return;
            }
            if (offline()) {
                toast("现在没网，连上网络才能新建账号");
                return;
            }
            ok.setEnabled(false);
            ok.setText("正在核对…");
            new Thread(() -> {
                final String taken = nameTaken(nm, pwd);
                String devNote = null;
                if (taken == null) {
                    String bound = cfg("dev_bound");
                    if (bound.length() > 0 && !bound.equals(nm)) {
                        devNote = "这台手机已经注册过「" + bound + "」，一个手机只能注册一个账号";
                    } else {
                        JSONObject map = devicesMap(syncRepo(), syncToken());
                        JSONObject me = map.optJSONObject(deviceTag());
                        String other = me == null ? "" : me.optString("name", "");
                        if (other.length() > 0 && !other.equals(nm)) {
                            devNote = "这台手机已经注册过「" + other + "」，一个手机只能注册一个账号";
                        }
                    }
                }
                final String devBlock = devNote;
                runOnUiThread(() -> {
                    ok.setEnabled(true);
                    ok.setText("保存并开始同步");
                    if ("offline".equals(taken)) {
                        toast("连不上云端，网络不好先别新建，免得建出个空账号");
                        return;
                    }
                    if ("taken".equals(taken)) {
                        toast("「" + nm + "」已经有人用了：口令对不上，换个名字");
                        return;
                    }
                    if (devBlock != null) {
                        toast(devBlock);
                        return;
                    }
                    setCfg("sync_name", nm);
                    setCfg("sync_pwd", hash(pwd));
                    setCfg("sync_pwd_text", pwd);
                    setCfg("dev_bound", nm);      // 这台手机就认这个账号了
                    deviceBind(nm);
                    updateAvatar();
                    d.dismiss();
                    toast("好，以后你上传的是 " + nm + ".json");
                    if (peerOpen) {
                        setContentView(peerListPage());
                    } else {
                        autoPullPeers();
                    }
                    schedulePush();
                });
            }).start();
        });

        d.setContentView(box);
        d.setCancelable(false);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.88f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        if (!isFinishing()) d.show();
    }

    /** 提示占位区的高度：撑开多少，下面的列表整体就往下走多少 */
    private void setSlotHeight(int h) {
        if (pullSlot == null) return;
        ViewGroup.LayoutParams lp = pullSlot.getLayoutParams();
        if (lp != null && lp.height != h) {
            lp.height = h;
            pullSlot.setLayoutParams(lp);
        }
    }

    private int slotHeight() {
        if (pullSlot == null) return 0;
        ViewGroup.LayoutParams lp = pullSlot.getLayoutParams();
        return lp == null ? 0 : lp.height;
    }

    private void animateSlotTo(int target) {
        if (pullSlot == null) return;
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(slotHeight(), target);
        va.setDuration(150);
        va.addUpdateListener(a -> setSlotHeight((int) a.getAnimatedValue()));
        va.start();
    }

    /** 列表已经在最顶上时，往下拖一把就同步一次：先把云端自己那份拉回来对齐 */
    private void attachPullToSync(final ScrollView sv) {
        pullSv = sv;
        pullDot = tvPull;
        final int maxPull = dp(76);      // 最多拉这么高
        final int armedAt = dp(58);      // 超过就松手同步
        final int holdAt = dp(50);       // 松手后停留的高度
        sv.setOnTouchListener(new View.OnTouchListener() {
            float startY = -1;
            boolean armed = false;
            float lastPull = 0;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (pulling) return false;          // 正在同步就别再拉
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = e.getY();
                        armed = false;
                        lastPull = 0;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (startY < 0) break;
                        float dy = e.getY() - startY;
                        if (sv.getScrollY() <= 0 && dy > 0) {
                            lastPull = Math.min(dy * 0.55f, maxPull);
                            setSlotHeight((int) lastPull);
                            tvPull.setAlpha(Math.min(1f, lastPull / (armedAt * 0.8f)));
                            armed = lastPull >= armedAt;
                            tvPull.setText(armed ? "松手同步" : "下拉同步");
                        } else if (lastPull > 0) {
                            lastPull = 0;
                            animateSlotTo(0);
                            tvPull.setAlpha(0f);
                            armed = false;
                        }
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        armed = false;
                    case MotionEvent.ACTION_UP:
                        if (armed) {
                            armed = false;
                            pulling = true;
                            setSlotHeight(holdAt);
                            tvPull.setAlpha(1f);
                            startPullTicker();
                            syncNow();
                        } else {
                            animateSlotTo(0);
                            tvPull.animate().alpha(0f).setDuration(150).start();
                        }
                        startY = -1;
                        lastPull = 0;
                        break;
                    default:
                        break;
                }
                return false;          // 不拦触摸，滚动手感不变
            }
        });
    }

    private final Handler pullTicker = new Handler(Looper.getMainLooper());
    private final Runnable pullTick = new Runnable() {
        private int n = 0;
        public void run() {
            if (!pulling || pullDot == null) return;
            n = (n + 1) % 3;
            pullDot.setText(n == 0 ? "接收中" : (n == 1 ? "接收中 ·" : "接收中 · ·"));
            pullTicker.postDelayed(this, 320);
        }
    };

    /** 「接收中」后面点点一直动，看起来在干活 */
    private void startPullTicker() {
        if (pullDot != null) pullDot.setText("接收中 ·");
        pullTicker.removeCallbacks(pullTick);
        pullTicker.postDelayed(pullTick, 320);
    }

    /** 同步完把下拉的指示收回去 */
    private void finishPull() {
        pulling = false;
        pullTicker.removeCallbacks(pullTick);
        animateSlotTo(0);
        if (pullDot != null) {
            pullDot.animate().alpha(0f).setDuration(150).start();
            pullDot.setText("下拉同步");
        }
    }

    /** 下拉同步：先把云端自己那份拉回来对齐（一次请求就收工），上传和同事名单放后面慢慢做 */
    private void syncNow() {
        if (!hasSyncCfg() || myFile().length() == 0) {
            finishPull();
            if (myName().length() == 0) showNameDialog();
            return;
        }
        if (syncing) {
            finishPull();
            return;
        }
        syncing = true;
        final String repo = syncRepo(), token = syncToken(), file = myFile();
        new Thread(() -> {
            boolean ok;
            try {
                mergeSelf(repo, token, file);          // 一次 GET：另一台的新增/删除都在这里对齐
                ok = lastMergeOk;
            } catch (Exception e) {
                ok = false;
            }
            final boolean good = ok;
            // 关键路径到此结束，下拉马上收回去，手感就是「一松手就完」
            runOnUiThread(() -> {
                render();
                if (peerOpen && peerRefresh != null) peerRefresh.run();
                finishPull();
                toast(good ? "已同步" : "同步没成功，检查下网络再拉一次");
            });
            // 上传自己的改动 + 刷同事名单，都不占着下拉
            new Thread(() -> {
                try {
                    if (good) {
                        boolean empty;
                        synchronized (MainActivity.this) {
                            empty = records.isEmpty() && trash.isEmpty();
                        }
                        if (!empty) {
                            final String text = myBackup();
                            String remote = null;
                            try {
                                remote = giteeGet(repo, file, token);
                            } catch (Exception ignored) {
                            }
                            if (!sameBackup(remote, text)) giteePut(repo, file, token, text);
                            synchronized (MainActivity.this) {
                                saveSnap(file, false, records);
                                saveSnap(file, true, trash);
                            }
                        }
                    }
                    pullEveryone(repo, token, file);
                    runOnUiThread(() -> {
                        if (peerOpen && peerRefresh != null) peerRefresh.run();
                    });
                } catch (Exception ignored) {
                } finally {
                    syncing = false;
                }
            }).start();
        }).start();
    }

    /** 云端那份的 records 和本地一模一样就不用再写一次 */
    /** 云端那份和本地这份内容是不是一样（records / 回收站 / 彻底删除名单都要比） */
    private boolean sameBackup(String remote, String text) {
        if (remote == null || remote.trim().length() == 0) return false;
        try {
            Object rj = new JSONTokener(remote).nextValue();
            if (!(rj instanceof JSONObject)) return false;
            JSONObject a = (JSONObject) rj;
            JSONObject b = new JSONObject(text);
            return String.valueOf(a.opt("records")).equals(String.valueOf(b.opt("records")))
                    && String.valueOf(a.opt("trash")).equals(String.valueOf(b.opt("trash")))
                    && String.valueOf(a.opt("deleted")).equals(String.valueOf(b.opt("deleted")))
                    && String.valueOf(a.opt("checked")).equals(String.valueOf(b.opt("checked")))
                    && String.valueOf(a.opt("unlocked")).equals(String.valueOf(b.opt("unlocked")));
        } catch (Exception e) {
            return false;
        }
    }

    /** 存完记录后延迟 1.5 秒推一次，避免连续操作时推好几遍 */
    private void schedulePush() {
        if (!hasSyncCfg()) return;
        handler.removeCallbacks(pushTask);
        handler.postDelayed(pushTask, 1500);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable pushTask = new Runnable() {
        public void run() {
            // 下拉同步正在跑时先让一让，免得同一个文件两次写入打架
            if (syncing) {
                handler.postDelayed(this, 1200);
                return;
            }
            new Thread(() -> {
                try {
                    final String repo = syncRepo(), file = myFile(), token = syncToken();
                    // 没起名字 / 没配仓库时直接不推，免得拿空路径去请求变成奇怪报错
                    if (file.length() == 0 || repo.length() == 0 || token.length() == 0) return;
                    // 每次上传前都先拉一次：把另一台的删除（回收站墓碑）先吸收进来，别把删掉的又写回去
                    boolean merged;
                    try {
                        merged = mergeSelf(repo, token, file);
                        if (merged) runOnUiThread(MainActivity.this::render);
                    } catch (Exception ignored) {
                        merged = false;
                    }
                    selfLoaded = true;
                    // 拉不到云端就别覆盖它：多半是网络问题，写上去可能把别人的数据盖掉
                    if (!lastMergeOk) return;
                    final String text = myBackup();
                    String remote = null;
                    try {
                        remote = giteeGet(repo, file, token);
                    } catch (Exception ignored) {
                    }
                    // 云端回收站有内容、本地却是空的，又没有彻底删除的证据：这次不传，免得把云端回收站清空
                    if (remote != null && trashWouldWipe(remote)) {
                        runOnUiThread(() -> toast("☁ 云端回收站有内容、本地是空的，这次没上传；下拉同步一次再说"));
                        return;
                    }
                    // 底线：本地一条记录都没有时，绝不用空文件盖掉云端（以前就是这么把大家记录清掉的）
                    boolean localEmpty;
                    synchronized (MainActivity.this) {
                        localEmpty = records.isEmpty() && trash.isEmpty();
                    }
                    if (localEmpty) {
                        if (remote == null || remoteHasData(remote)) {
                            if (mergeSelf(repo, token, file)) runOnUiThread(MainActivity.this::render);
                            return;
                        }
                    }
                    if (sameBackup(remote, text)) return;    // 完全一样就不用再写一次
                    giteePut(repo, file, token, text);
                    synchronized (MainActivity.this) {
                        saveSnap(file, false, records);
                        saveSnap(file, true, trash);
                    }
                } catch (Exception e) {
                    runOnUiThread(() -> toast("☁ 同步没成功，检查下网络；改一次记录会再自动上传"));
                }
            }).start();
        }
    };

    /** 两边同一条记录，谁的改动更新（老数据没有 updTime 时用上门时间兜底） */
    private static boolean newerSide(Record cloud, Record local) {
        return Math.max(cloud.time, cloud.updTime) > Math.max(local.time, local.updTime);
    }

    /** 云端那份里到底有没有记录（用来判断能不能用空文件覆盖它） */
    /** 从自己那份云端文件里恢复「勾了谁 / 解锁过谁」：切回账号、换手机都自动勾上 */
    private void applyPeerPrefs(String remote) {
        try {
            JSONObject o = new JSONObject(remote);
            boolean ch = false;
            JSONArray c = o.optJSONArray("checked");
            if (c != null) {
                for (int i = 0; i < c.length(); i++) {
                    String w = safeName(c.optString(i, ""));
                    if (w.length() > 0 && peerChecked.add(w)) ch = true;
                }
            }
            if (ch) saveChecked();
        } catch (Exception ignored) {
        }
    }

    /** 上传前自查：本地回收站空、云端回收站有货，又没有彻底删除记录 —— 这种情况绝对不能覆盖云端 */
    private boolean trashWouldWipe(String remote) {
        int cloudTrash;
        try {
            Object j = new JSONTokener(remote).nextValue();
            if (!(j instanceof JSONObject)) return false;
            JSONArray a = ((JSONObject) j).optJSONArray("trash");
            cloudTrash = a == null ? 0 : a.length();
        } catch (Exception e) {
            return false;
        }
        int localTrash;
        synchronized (this) {
            localTrash = trash.size();
        }
        if (cloudTrash <= 0 || localTrash > 0) return false;
        synchronized (permDeleted) {
            return permDeleted.isEmpty() && permNums.isEmpty();
        }
    }

    private boolean remoteHasData(String remote) {
        try {
            Object j = new JSONTokener(remote).nextValue();
            JSONObject o = j instanceof JSONObject ? (JSONObject) j : new JSONObject();
            JSONArray a = o.optJSONArray("records");
            JSONArray b = o.optJSONArray("trash");
            return (a != null && a.length() > 0) || (b != null && b.length() > 0);
        } catch (Exception e) {
            return true;   // 看不懂就当有内容，宁可不传
        }
    }

    /** 上传/首次登录前，先把自己云端那份拉回来并进本地，防止空记录覆盖云端 */
    private volatile boolean selfLoaded = false;

    /** 上次成功拉到的云端记录 ID，用来判断“这条是被另一台删掉的” */
    private boolean hasCfg(String k) {
        return getSharedPreferences("weixiu_store", MODE_PRIVATE).contains(k);
    }

    private java.util.Set<Long> loadSnap(String file, boolean inTrash) {
        String k = "snap_" + (inTrash ? "t_" : "r_") + file;
        if (!hasCfg(k)) return null;
        java.util.HashSet<Long> out = new java.util.HashSet<>();
        String v = cfg(k);
        if (v.length() > 0) {
            for (String s : v.split(",")) {
                try {
                    out.add(Long.parseLong(s.trim()));
                } catch (Exception ignored) {
                }
            }
        }
        return out;
    }

    private void saveSnap(String file, boolean inTrash, List<Record> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(list.get(i).id);
        }
        setCfg("snap_" + (inTrash ? "t_" : "r_") + file, sb.toString());
    }

    private int indexById(List<Record> list, long id) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == id) return i;
        }
        return -1;
    }

    private String numKey(Record r) {
        List<String> nums = new ArrayList<>(r.allNumbers());
        Collections.sort(nums);
        return join(nums);
    }

    private volatile boolean lastMergeOk = false;

    private boolean mergeSelf(String repo, String token, String file) {
        try {
            String remote = giteeGet(repo, file, token);
            if (remote == null || remote.trim().length() == 0) {
                lastMergeOk = true;      // 云端还没有这个文件，不算失败
                return false;
            }
            return absorb(file, remote);
        } catch (Exception e) {
            lastMergeOk = false;
            return false;
        }
    }

    /** 手上已经有一份云端正文时，直接对账，省掉再一次 GET */
    private boolean absorb(String file, String remote) {
        try {
            boolean changed = applyRemote(file, remote);
            applyPeerPrefs(remote);
            // 本次看到的云端状态作为下一次判断的基准
            saveSnap(file, false, parsePeer(remote));
            saveSnap(file, true, parsePeerTrash(remote));
            lastMergeOk = true;
            return changed;
        } catch (Exception e) {
            lastMergeOk = false;
            return false;
        }
    }

    /** 把云端那份（records + trash）对账进本地：同一账号两台手机靠这个对齐增删 */
    private boolean applyRemote(String file, String remote) {
        List<Record> rc;
        List<Record> rt;
        try {
            rc = parsePeer(remote);
            rt = parsePeerTrash(remote);
        } catch (Exception e) {
            return false;
        }
        boolean changed = false;
        // 云端那份里带上来的「彻底删除」名单：并进本机，谁也别再送回来
        boolean gotPerm = false;
        try {
            JSONObject root = new JSONObject(remote);
            JSONArray arr = root.optJSONArray("deleted");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    long id = arr.optLong(i, 0);
                    if (id == 0) continue;
                    synchronized (permDeleted) {
                        if (permDeleted.add(id)) gotPerm = true;
                    }
                }
            }
            JSONArray arrNum = root.optJSONArray("deletedNum");
            if (arrNum != null) {
                for (int i = 0; i < arrNum.length(); i++) {
                    String k = arrNum.optString(i, "").trim();
                    if (k.length() == 0) continue;
                    synchronized (permNums) {
                        if (permNums.add(k)) gotPerm = true;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (gotPerm) savePermDeleted();
        boolean permChanged = false;
        synchronized (permDeleted) {
            if (!permDeleted.isEmpty() || !permNums.isEmpty()) {
                for (int i = records.size() - 1; i >= 0; i--) {
                    if (isPermDeleted(records.get(i))) {
                        records.remove(i);
                        permChanged = true;
                    }
                }
                for (int i = trash.size() - 1; i >= 0; i--) {
                    if (isPermDeleted(trash.get(i))) {
                        trash.remove(i);
                        permChanged = true;
                    }
                }
            }
        }
        changed = permChanged;
        synchronized (this) {
                Map<Long, Record> remoteRec = new HashMap<>();
                for (Record r : rc) remoteRec.put(r.id, r);
                Map<Long, Record> remoteTrash = new HashMap<>();
                for (Record r : rt) remoteTrash.put(r.id, r);
                Map<String, Record> trashByNum = new HashMap<>();
                for (Record r : rt) trashByNum.put(numKey(r), r);
                // 本机自己删掉的（还在本机回收站里），不能又被云端那份加回来
                Map<Long, Record> localTrash = new HashMap<>();
                for (Record r : trash) localTrash.put(r.id, r);
                Map<String, Record> localTrashByNum = new HashMap<>();
                for (Record r : trash) localTrashByNum.put(numKey(r), r);

                // 1) 云端回收站里有这条：另一台手机删了，本机列表里跟着去掉
                for (int i = records.size() - 1; i >= 0; i--) {
                    Record r = records.get(i);
                    if (isPermDeleted(r)) {              // 已经彻底删过，别再进回收站
                        records.remove(i);
                        changed = true;
                        continue;
                    }
                    Record gone = remoteTrash.get(r.id);
                    if (gone == null) gone = trashByNum.get(numKey(r));          // id 对不上时按号码认人
                    if (gone == null) continue;
                    if (gone.delTime <= 0 || gone.delTime < Math.max(r.time, r.updTime)) continue;    // 删除比这条还旧，说明后来又编辑过
                    records.remove(i);
                    if (indexById(trash, gone.id) < 0 && indexById(trash, r.id) < 0) {
                        r.delTime = gone.delTime;
                        trash.add(0, r);
                    }
                    changed = true;
                }

                // 2) 云端正常列表里有、本机还在回收站：另一台恢复过，本机也放回去
                for (int i = trash.size() - 1; i >= 0; i--) {
                    Record r = trash.get(i);
                    Record back = remoteRec.get(r.id);
                    if (back == null || remoteTrash.containsKey(r.id)) continue;
                    if (back.time <= r.delTime) continue;                        // 云端那份比删除还旧，保持删除
                    trash.remove(i);
                    r.delTime = 0;
                    if (indexById(records, r.id) < 0) records.add(r);
                    changed = true;
                }

                // 3) 云端新增 / 另一台改过的记录（本机删掉、彻底删掉的都不要）
                Map<String, Boolean> haveNum = new HashMap<>();
                for (Record r : records) haveNum.put(numKey(r), true);
                for (Record r : rc) {
                    if (isPermDeleted(r)) continue;
                    Record mine = localTrash.get(r.id);
                    if (mine == null) mine = localTrashByNum.get(numKey(r));
                    if (mine != null && mine.delTime >= r.time) continue;
                    int idx = indexById(records, r.id);
                    if (idx >= 0) {
                        Record cur = records.get(idx);
                        if (newerSide(r, cur)) {
                            r.owner = cur.owner;
                            records.set(idx, r);
                            changed = true;
                        }
                    } else if (!haveNum.containsKey(numKey(r))) {
                        r.owner = "";
                        records.add(r);
                        haveNum.put(numKey(r), true);
                        changed = true;
                    }
                }

                // 4) 云端回收站新增 / 更新（同一个客户只留一条，彻底删死的不要）
                for (Record r : rt) {
                    if (isPermDeleted(r)) continue;
                    int idx = indexById(trash, r.id);
                    if (idx >= 0) {
                        if (r.delTime > trash.get(idx).delTime) {
                            trash.set(idx, r);
                            changed = true;
                        }
                    } else if (!localTrashByNum.containsKey(numKey(r))) {
                        boolean revived = false;      // 本机已经把它恢复回来了，就别又塞进回收站
                        for (Record x : records) {
                            if (numKey(x).equals(numKey(r)) && x.time >= r.delTime) {
                                revived = true;
                                break;
                            }
                        }
                        if (revived) continue;
                        trash.add(0, r);
                        localTrashByNum.put(numKey(r), r);
                        changed = true;
                    }
                }

                // 5) 回收站里的记录：云端彻底删掉了，本机也清掉
                java.util.Set<Long> snapT = loadSnap(file, true);
                if (snapT != null) {
                    Iterator<Record> it = trash.iterator();
                    while (it.hasNext()) {
                        Record r = it.next();
                        if (!snapT.contains(r.id) || remoteTrash.containsKey(r.id)) continue;
                        it.remove();
                        changed = true;
                    }
                }

                if (changed) {
                    Store.save(MainActivity.this, false, records);
                    Store.save(MainActivity.this, true, trash);
                }
            }
        return changed;
    }

    /** 启动时先拉一次：自己的记录补回本地 + 同事名单出来 */
    private void pullOnStart() {
        if (!hasSyncCfg() || myFile().length() == 0) return;
        new Thread(() -> {
            final String repo = syncRepo(), token = syncToken(), file = myFile();
            if (mergeSelf(repo, token, file)) runOnUiThread(MainActivity.this::render);
            selfLoaded = true;
            try {
                pullEveryone(repo, token, file);
                runOnUiThread(() -> {
                    if (peerOpen && peerRefresh != null) peerRefresh.run();
                });
            } catch (Exception ignored) {
            }
        }).start();
    }

    /** 把仓库里所有人的 json 合起来（跳过我自己那份），每条标上是谁的 */
    private List<Record> pullEveryone(String repo, String token, String selfFile) throws Exception {
        JSONArray arr = giteeList(repo, token);
        List<Record> all = new ArrayList<>();
        List<String> loaded = new ArrayList<>();
        peerRecs.clear();
        peerTrashes.clear();
        peerShare.clear();
        peerShareKey.clear();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject f = arr.optJSONObject(i);
            if (f == null) continue;
            if (!"file".equals(f.optString("type", ""))) continue;
            String name = f.optString("name", "");
            if (!name.endsWith(".json")) continue;
            if (name.equals(selfFile)) continue;
            if (name.equals("weixiu.json")) continue;   // 旧版大家共用的那个文件，不再当一个人
            try {
                String text = giteeGet(repo, name, token);
                if (text == null || text.length() == 0) continue;
                List<Record> part = parsePeer(text);
                String owner = name.substring(0, name.length() - 5);
                try {
                    JSONObject root = new JSONObject(text);
                    String o = safeName(root.optString("owner", ""));
                    if (o.length() > 0) owner = o;
                } catch (Exception ignored) {
                }
                final String who = owner;
                // 名字空的才跳过；数字名（1.json / 2.json）也是正经账号
                if (who.length() == 0) continue;
                List<Record> mine = new ArrayList<>();
                for (Record r : part) {
                    r.owner = who;
                    mine.add(r);
                    all.add(r);
                }
                peerRecs.put(who, dedupe(mine));
                peerTrashes.put(who, parsePeerTrash(text));
                try {
                    JSONObject rt = new JSONObject(text);
                    peerShare.put(who, rt.optString("share", ""));
                    String rk = rt.optString("share_key", "");
                    peerShareKey.put(who, rk);
                    // 同事换了密钥：老的权限作废，勾选一起撤掉，重新勾要输新的 6 位数字
                    String old = cfg("peer_key_" + who);
                    if (rk.length() > 0 && old.length() > 0 && !old.equals(rk)) {
                        boolean cut = peerUnlocked.remove(who);
                        if (peerChecked.remove(who)) {
                            saveChecked();              // 勾选名单也同步到自己那份文件，切回账号不会又自动√
                            cut = true;
                        }
                        if (cut) {
                            StringBuilder ub = new StringBuilder();
                            for (String x : peerUnlocked) {
                                if (ub.length() > 0) ub.append(",");
                                ub.append(x);
                            }
                            setCfg("peer_unlocked", ub.toString());
                            schedulePush();
                        }
                    }
                    if (rk.length() > 0) setCfg("peer_key_" + who, rk);
                } catch (Exception ignored) {
                    peerShare.put(who, "");
                    peerShareKey.put(who, "");
                }
                loaded.add(who);
            } catch (Exception ignored) {
                // 某个人的文件坏了不影响其他人
            }
        }
        peerOwners = loaded;
        return dedupe(all);
    }

    /** 去掉重复（同号码同时间），并按时间倒序 */
    private List<Record> dedupe(List<Record> list) {
        List<Record> out = new ArrayList<>();
        Map<String, Boolean> seen = new HashMap<>();
        for (Record r : list) {
            String key = join(r.allNumbers()) + "|" + r.time;
            if (seen.containsKey(key)) continue;
            seen.put(key, true);
            out.add(r);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    /** 上次拉到的人名，用来生成筛选标签 */
    private List<String> peerOwners = new ArrayList<>();
    /** 云端真实存在的账号名（新装也能拉，用于账号列表） */
    private final List<String> accountNames = new ArrayList<>();
    /** 同事面板当前筛选的人（空=全部） */
    private String peerFilter = "";

    /** 点头像弹出「我的」：改名字、检查更新都放这里 */
    /** 左上角头像打开侧边栏：勾选同事 + 分享口令 + 检查更新 */
    private void openSide() {
        setContentView(sidePage());
        // 进侧栏顺手拉一次最新的同事名单，免得「全部」还是旧的
        if (hasSyncCfg()) {
            pullAllAsync(() -> {
                if (!peerOpen) setContentView(sidePage());
            });
        }
    }

    private View sidePage() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#66000000"));
        root.setOnClickListener(v -> closeSide());

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.WHITE);
        panel.setPadding(dp(14), dp(14), dp(10), dp(12));
        panel.setClickable(true);   // 点面板本身不关
        int pw = (int) (getResources().getDisplayMetrics().widthPixels * 0.84f);
        root.addView(panel, new FrameLayout.LayoutParams(pw,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- 顶部：小头像 + 小名字（点名字改名字） ----
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView avatar = new TextView(this);
        String n = myName();
        avatar.setText(n.length() > 0 ? n.substring(0, 1).toUpperCase() : "?");
        avatar.setTextSize(15);
        avatar.setGravity(Gravity.CENTER);
        avatar.setTextColor(Color.WHITE);
        avatar.setBackground(round(n.length() > 0 ? BLUE : Color.parseColor("#c0c7d2"), 100));
        top.addView(avatar, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout nameCol = new LinearLayout(this);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        TextView nm = new TextView(this);
        nm.setText(n.length() > 0 ? n : "还没起名字");
        nm.setTextSize(14);
        nm.setTypeface(null, android.graphics.Typeface.BOLD);
        nm.setTextColor(TEXT);
        nameCol.addView(nm);
        TextView f = new TextView(this);
        f.setText(n.length() > 0 ? "点名字可改" : "点这里起名字");
        f.setTextSize(10);
        f.setTextColor(LIGHT);
        nameCol.addView(f);
        LinearLayout.LayoutParams nclp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nclp.leftMargin = dp(10);
        top.addView(nameCol, nclp);

        TextView closeX = miniBtn("✕");
        closeX.setOnClickListener(v -> closeSide());
        top.addView(closeX, new LinearLayout.LayoutParams(dp(28), dp(28)));
        panel.addView(top);
        // 点名字/头像：改名字
        View.OnClickListener editName = v -> showSyncConfig();
        nm.setOnClickListener(editName);
        avatar.setOnClickListener(editName);

        // ---- 全部：勾选谁，同事列表里就只显示谁 ----
        TextView sec = new TextView(this);
        sec.setText("全部");
        sec.setTextSize(12);
        sec.setTextColor(LIGHT);
        sec.setPadding(dp(4), dp(14), dp(4), dp(4));
        panel.addView(sec);

        ScrollView sv = new ScrollView(this);
        LinearLayout nameList = new LinearLayout(this);
        nameList.setOrientation(LinearLayout.VERTICAL);
        sv.addView(nameList);
        panel.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        fillSideList(nameList);

        // ---- 最底：检查新版本 ----
        TextView upd = sideRow("🔄 检查新版本（v" + BuildConfig.VERSION_NAME + "）");
        upd.setOnClickListener(v -> checkUpdate(true));
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = dp(10);
        panel.addView(upd, ulp);

        // ---- 分享密钥 + 刷新（刷新要验当前密码） ----
        LinearLayout shareRow = new LinearLayout(this);
        shareRow.setOrientation(LinearLayout.HORIZONTAL);
        shareRow.setGravity(Gravity.CENTER_VERTICAL);
        shareRow.setBackground(round(Color.parseColor("#f6f8fb"), 10));
        shareRow.setPadding(dp(8), dp(10), dp(8), dp(10));
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shLp.topMargin = dp(8);
        shareRow.setLayoutParams(shLp);

        TextView share = new TextView(this);
        share.setText(shareKeyLine());
        share.setTextSize(13);
        share.setTextColor(TEXT);
        shareRow.addView(share, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView refresh = new TextView(this);
        refresh.setText("刷新");
        refresh.setTextSize(12);
        refresh.setTextColor(BLUE);
        refresh.setPadding(dp(8), dp(2), dp(4), dp(2));
        shareRow.addView(refresh);
        panel.addView(shareRow);

        share.setOnClickListener(v -> copyShareKey());
        refresh.setOnClickListener(v -> refreshShareKey());


        // ---- 最底：账号那一行（像豆包那样：头像 + 名字 › + 🔒 + ⚙）----
        View line = new View(this);
        line.setBackgroundColor(Color.parseColor("#e4e7ec"));
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lineLp.topMargin = dp(10);
        panel.addView(line, lineLp);

        LinearLayout acctBar = new LinearLayout(this);
        acctBar.setOrientation(LinearLayout.HORIZONTAL);
        acctBar.setGravity(Gravity.CENTER_VERTICAL);
        acctBar.setPadding(dp(2), dp(10), dp(2), dp(2));

        LinearLayout who = new LinearLayout(this);
        who.setOrientation(LinearLayout.HORIZONTAL);
        who.setGravity(Gravity.CENTER_VERTICAL);
        TextView av = new TextView(this);
        String cur = myName();
        av.setText(cur.length() > 0 ? cur.substring(0, 1).toUpperCase() : "?");
        av.setTextSize(14);
        av.setGravity(Gravity.CENTER);
        av.setTextColor(Color.WHITE);
        av.setBackground(round(cur.length() > 0 ? BLUE : Color.parseColor("#c0c7d2"), 100));
        who.addView(av, new LinearLayout.LayoutParams(dp(34), dp(34)));

        TextView whoName = new TextView(this);
        whoName.setText(cur.length() > 0 ? cur : "点这里登录");
        whoName.setTextSize(14);
        whoName.setTextColor(TEXT);
        LinearLayout.LayoutParams wnp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wnp.leftMargin = dp(10);
        who.addView(whoName, wnp);

        TextView chev = new TextView(this);
        chev.setText("›");
        chev.setTextSize(18);
        chev.setTextColor(Color.parseColor("#c0c7d2"));
        chev.setPadding(dp(2), 0, dp(8), 0);
        who.addView(chev);

        who.setOnClickListener(v -> showAccountSwitcher());
        acctBar.addView(who, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button lock = miniBtn("🔒");
        lock.setOnClickListener(v -> showChangePwdDialog());
        acctBar.addView(lock, new LinearLayout.LayoutParams(dp(34), dp(34)));

        Button gear = miniBtn("⚙");
        gear.setOnClickListener(v -> showSettingsSheet());
        LinearLayout.LayoutParams gearLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        gearLp.leftMargin = dp(2);
        acctBar.addView(gear, gearLp);
        panel.addView(acctBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    /** 侧边栏里的同事勾选列表：点一下勾上（设了口令要先输），再点取消 */
    private void fillSideList(LinearLayout list) {
        list.removeAllViews();
        List<String> people = new ArrayList<>(peerOwners);
        if (people.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("还没拉到同事\n点主界面「👥同事」里的拉取");
            e.setTextSize(12);
            e.setTextColor(LIGHT);
            e.setPadding(dp(4), dp(10), dp(4), dp(10));
            list.addView(e);
            return;
        }
        for (final String who : people) {
            if (who.equals(myName())) continue;
            final boolean checked = peerChecked.contains(who);
            boolean locked = hasShare(who) && !peerUnlocked.contains(who);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(12), dp(4), dp(12));
            row.setBackground(round(Color.parseColor("#f6f8fb"), 10));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(6);
            row.setLayoutParams(rlp);

            TextView t = new TextView(this);
            t.setText((locked ? "🔒 " : "") + who);
            t.setTextSize(14);
            t.setTextColor(TEXT);
            row.addView(t, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final TextView mark = new TextView(this);
            mark.setText(checked ? "✓" : "○");
            mark.setTextSize(15);
            mark.setTextColor(checked ? BLUE : Color.parseColor("#c0c7d2"));
            mark.setGravity(Gravity.CENTER);
            row.addView(mark, new LinearLayout.LayoutParams(dp(28), dp(28)));

            row.setOnClickListener(v -> {
                if (peerChecked.contains(who)) {
                    peerChecked.remove(who);
                    mark.setText("○");
                    mark.setTextColor(Color.parseColor("#c0c7d2"));
                    saveChecked();
                    return;
                }
                if (hasShare(who) && !peerUnlocked.contains(who)) {
                    askShare(who, () -> {
                        peerChecked.add(who);
                        saveChecked();
                        mark.setText("✓");
                        mark.setTextColor(BLUE);
                        toast("已添加 " + who);
                    });
                } else {
                    peerChecked.add(who);
                    saveChecked();
                    mark.setText("✓");
                    mark.setTextColor(BLUE);
                    toast("已添加 " + who);
                }
            });
            list.addView(row);
        }
    }

    private void saveChecked() {
        StringBuilder sb = new StringBuilder();
        for (String x : peerChecked) {
            if (sb.length() > 0) sb.append(",");
            sb.append(x);
        }
        setCfg("peer_checked", sb.toString());
        schedulePush();
    }

    /** 关侧边栏回主界面 */
    private void closeSide() {
        setContentView(buildUi());
        render();
    }

    /** 侧栏小框里的输入框：一整行 */
    private EditText sideInput(String hint, String text, boolean pwd) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(text);
        e.setTextSize(14);
        e.setSingleLine(true);
        e.setTextColor(TEXT);
        e.setHintTextColor(Color.parseColor("#8a94a6"));
        e.setBackground(border(Color.WHITE, Color.parseColor("#d0d5dd"), 8));
        e.setPadding(dp(10), dp(6), dp(10), dp(6));
        e.setInputType(pwd
                ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                : InputType.TYPE_CLASS_TEXT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        lp.topMargin = dp(6);
        e.setLayoutParams(lp);
        return e;
    }

    /** 侧栏小蓝按钮（切换 / 保存） */
    private TextView sideTextBtn(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(round(BLUE, 8));
        return tv;
    }

    /** 刷新分享密钥：先验当前密码，对了才换新的 6 位数字 */
    private void refreshShareKey() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 14));
        box.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView t = new TextView(this);
        t.setText("刷新分享密钥");
        t.setTextSize(16);
        t.setTextColor(TEXT);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(t);

        TextView tip = new TextView(this);
        tip.setText("换一串新的 6 位数字，旧的马上作废。先输当前密码。");
        tip.setTextSize(11);
        tip.setTextColor(LIGHT);
        tip.setPadding(0, dp(4), 0, dp(2));
        box.addView(tip);

        final EditText et = cfgLine(box, "当前密码", "", "就是登录口令");
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        Button ok = flatBtn("刷新", BLUE);
        Button no = flatBtn("取消", Color.parseColor("#8892a0"));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(44), 1);
        l1.rightMargin = dp(8);
        btns.addView(ok, l1);
        btns.addView(no, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        box.addView(btns, blp);

        ok.setOnClickListener(v -> {
            String pwd = et.getText().toString().trim();
            if (!isMyPwd(pwd)) {
                toast("当前密码不对");
                return;
            }
            String k = genKey();
            setCfg("share_key", k);
            setCfg("share_pwd", "");
            schedulePush();
            d.dismiss();
            setContentView(sidePage());
        });
        no.setOnClickListener(v -> d.dismiss());

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    /** 侧栏那个框里的两个小按钮：换账号 / 密码 */
    private TextView acctBtn(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(TEXT);
        tv.setGravity(Gravity.CENTER);
        tv.setLineSpacing(dp(2), 1f);
        tv.setBackground(round(Color.WHITE, 10));
        return tv;
    }

    /** 侧边栏里的一行 */
    private TextView sideRow(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(TEXT);
        tv.setPadding(dp(8), dp(12), dp(8), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        tv.setLayoutParams(lp);
        tv.setBackground(round(Color.parseColor("#f6f8fb"), 10));
        return tv;
    }

    /** 分享密钥：6 位随机数字，明文显示给伙计 */
    private void showShareKeyDialog() {
        String cur = cfg("share_key");
        if (cur.length() == 0 && cfg("share_pwd").length() == 0) cur = genKey();  // 没有就先给一个
        final String startKey = cur;
        setCfg("share_key", startKey);
        setCfg("share_pwd", "");

        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 14));
        box.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView t = new TextView(this);
        t.setText("分享密钥");
        t.setTextSize(16);
        t.setTextColor(TEXT);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(t);

        final TextView num = new TextView(this);
        num.setText(startKey.length() > 0 ? startKey : "未设");
        num.setTextSize(34);
        num.setGravity(Gravity.CENTER);
        num.setTextColor(BLUE);
        num.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        num.setPadding(0, dp(14), 0, dp(6));
        box.addView(num, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView tip = new TextView(this);
        tip.setText("伙计在「全部」里勾你的时候，要输这 6 位数字才能看你的记录。\n把这串数字发到群里就行。");
        tip.setTextSize(12);
        tip.setTextColor(LIGHT);
        tip.setGravity(Gravity.CENTER);
        tip.setLineSpacing(dp(3), 1f);
        box.addView(tip);

        LinearLayout b1 = new LinearLayout(this);
        b1.setOrientation(LinearLayout.HORIZONTAL);
        Button again = flatBtn("换一个新的", BLUE);
        Button copy = flatBtn("复制", Color.parseColor("#475467"));
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, dp(44), 1);
        c1.rightMargin = dp(8);
        b1.addView(again, c1);
        b1.addView(copy, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(14);
        box.addView(b1, blp);

        TextView cancelKey = new TextView(this);
        cancelKey.setText("不要密钥了（谁都能看我的记录）");
        cancelKey.setTextSize(12);
        cancelKey.setTextColor(Color.parseColor("#8892a0"));
        cancelKey.setGravity(Gravity.CENTER);
        cancelKey.setPadding(0, dp(12), 0, dp(4));
        box.addView(cancelKey);

        Button close = flatBtn("关闭", Color.parseColor("#8892a0"));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        clp.topMargin = dp(6);
        box.addView(close, clp);

        again.setOnClickListener(v -> {
            String k = genKey();
            setCfg("share_key", k);
            setCfg("share_pwd", "");
            num.setText(k);
            tip.setText("已经换成新的了，旧的作废。\n把这 6 位数字发给伙计（他们再勾你要重新输）。");
            schedulePush();
        });
        copy.setOnClickListener(v -> {
            String k = cfg("share_key");
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && k.length() > 0) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("分享密钥", k));
                toast("已复制：" + k);
            }
        });
        cancelKey.setOnClickListener(v -> {
            setCfg("share_key", "");
            setCfg("share_pwd", "");
            num.setText("未设");
            tip.setText("已经取消，现在谁都能看你的记录。想再加点上面「换一个新的」。");
            schedulePush();
        });
        close.setOnClickListener(v -> d.dismiss());

        d.setOnDismissListener(x -> setContentView(sidePage()));
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.88f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    /** 随机 6 位数字（100000~999999，不会出现开头是 0 的看错问题） */
    private String genKey() {
        return String.valueOf(100000 + new java.util.Random().nextInt(900000));
    }

    /** 改密码（3图那种）：🔑 改密码 / 老密码一行 / 新密码+保存一行 */
    private void showChangePwdDialog() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 14));
        box.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView t = new TextView(this);
        t.setText("🔑 改密码");
        t.setTextSize(14);
        t.setTextColor(Color.parseColor("#475467"));
        box.addView(t);

        final EditText oldEt = sideInput("老密码", "", true);
        box.addView(oldEt);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final EditText newEt = sideInput("新密码（至少 6 位）", "", true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        nlp.topMargin = dp(6);
        row.addView(newEt, nlp);

        Button ok = new Button(this);
        ok.setText("保存");
        ok.setTextSize(14);
        ok.setTextColor(Color.WHITE);
        ok.setAllCaps(false);
        ok.setBackground(round(BLUE, 8));
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(dp(82), dp(40));
        olp.leftMargin = dp(8);
        olp.topMargin = dp(6);
        row.addView(ok, olp);
        box.addView(row);

        ok.setOnClickListener(v -> {
            String o1 = oldEt.getText().toString().trim();
            String n1 = newEt.getText().toString().trim();
            if (myPwdHash().length() == 0) {
                toast("还没设过密码，先用头像里的「添加账号」重新登");
                return;
            }
            if (!isMyPwd(o1)) {
                toast("老密码不对");
                return;
            }
            if (n1.length() < 6) {
                toast("新密码至少 6 位");
                return;
            }
            setMyPwd(n1);
            setCfg("acct_pwd_" + myName(), hash(n1));
            schedulePush();
            d.dismiss();
        });

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        d.show();
    }

    // ==================== 账号切换 / 设置 ====================

    /** 点头像：底下弹出账号列表（和豆包那个一样），点谁切谁，底下能添加账号 */
    private void showAccountSwitcher() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(round(Color.WHITE, 16));
        sheet.setPadding(dp(16), dp(8), dp(16), dp(16));

        LinearLayout handle = new LinearLayout(this);
        handle.setGravity(Gravity.CENTER);
        View bar = new View(this);
        bar.setBackground(round(Color.parseColor("#e4e7ec"), 3));
        handle.addView(bar, new LinearLayout.LayoutParams(dp(40), dp(5)));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(14));
        hlp.bottomMargin = dp(6);
        sheet.addView(handle, hlp);

        TextView title = new TextView(this);
        title.setText("切换账号");
        title.setTextSize(16);
        title.setTextColor(TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(dp(4), dp(6), dp(4), dp(8));
        sheet.addView(title);

        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        sheet.addView(body);
        fillAccountRows(body, d);

        d.setContentView(sheet);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.96f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    /** 账号列表内容：家里的账号 + 云端所有账号 + 最底「添加账号」 */
    private void fillAccountRows(LinearLayout body, final Dialog d) {
        java.util.LinkedHashSet<String> people = new java.util.LinkedHashSet<>();
        if (myName().length() > 0) people.add(myName());
        for (String x : addedAccounts()) if (x.length() > 0) people.add(x);
        body.removeAllViews();
        if (people.size() <= 1) {
            TextView e = new TextView(this);
            e.setText("还没有加过账号，点下面「添加账号」输一次账号密码就能登");
            e.setTextSize(12);
            e.setTextColor(LIGHT);
            e.setPadding(dp(4), dp(8), dp(4), dp(8));
            body.addView(e);
        }
        for (final String who : people) {
            body.addView(accountRow(who, who.equals(myName()), v -> {
                if (who.equals(myName())) {
                    d.dismiss();
                    return;
                }
                d.dismiss();
                switchToAccount(who);
            }));
        }
        body.addView(accountRow("＋ 添加账号", false, v -> {
            d.dismiss();
            showAddAccountDialog();
        }, true));
    }

    /** 这台手机上加过的账号（记住过密码的才算） */
    private List<String> addedAccounts() {
        List<String> out = new ArrayList<>();
        java.util.Map<String, ?> all = getSharedPreferences("weixiu_store", MODE_PRIVATE).getAll();
        for (String k : all.keySet()) {
            if (!k.startsWith("acct_pwd_")) continue;
            Object v = all.get(k);
            String who = k.substring("acct_pwd_".length());
            if (who.length() > 0 && v instanceof String && ((String) v).length() > 0) out.add(who);
        }
        java.util.Collections.sort(out);
        return out;
    }

    /** 云端仓库里所有 xxx.json 的账号名（不需要先起名字） */
    private List<String> remoteAccountNames() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray arr = giteeList(syncRepo(), syncToken());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject f = arr.optJSONObject(i);
                if (f == null) continue;
                String n = f.optString("name", "");
                if (!n.endsWith(".json")) continue;
                String who = safeName(n.substring(0, n.length() - 5));
                if (who.length() > 0) out.add(who);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** 账号列表里的一行：圆圈头像 + 名字 + ✓ */
    private View accountRow(String who, boolean checked, View.OnClickListener click) {
        return accountRow(who, checked, click, false);
    }

    private View accountRow(final String who, boolean checked,
                            View.OnClickListener click, boolean isAdd) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(10), dp(4), dp(10));

        TextView av = new TextView(this);
        if (isAdd) {
            av.setText("＋");
            av.setTextColor(Color.parseColor("#475467"));
            av.setBackground(round(Color.parseColor("#eef2f7"), 100));
        } else {
            String n = who == null ? "" : who;
            av.setText(n.length() > 0 ? n.substring(0, 1).toUpperCase() : "?");
            av.setTextColor(Color.WHITE);
            av.setBackground(round(Color.parseColor("#8fb4ea"), 100));
        }
        av.setTextSize(14);
        av.setGravity(Gravity.CENTER);
        row.addView(av, new LinearLayout.LayoutParams(dp(40), dp(40)));

        TextView nm = new TextView(this);
        nm.setText(who);
        nm.setTextSize(15);
        nm.setTextColor(TEXT);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nlp.leftMargin = dp(12);
        row.addView(nm, nlp);

        if (!isAdd) {
            TextView mark = new TextView(this);
            mark.setText(checked ? "✓" : "○");
            mark.setTextSize(16);
            mark.setTextColor(checked ? Color.parseColor("#101828") : Color.parseColor("#d0d5dd"));
            mark.setGravity(Gravity.CENTER);
            row.addView(mark, new LinearLayout.LayoutParams(dp(28), dp(28)));
        }
        row.setOnClickListener(click);
        return row;
    }

    /** 切到某个账号前先要他的密码 */
    private void askPwdThenSwitch(final String who) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 14));
        box.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView t = new TextView(this);
        t.setText("切到 " + who + "：输一下他的密码");
        t.setTextSize(15);
        t.setTextColor(TEXT);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(t);

        final EditText et = sideInput("密码（至少 6 位）", "", true);
        box.addView(et);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button ok = flatBtn("切换", BLUE);
        Button no = flatBtn("取消", Color.parseColor("#8892a0"));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(42), 1);
        l1.rightMargin = dp(8);
        row.addView(ok, l1);
        row.addView(no, new LinearLayout.LayoutParams(0, dp(42), 1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(10);
        box.addView(row, blp);

        ok.setOnClickListener(v -> {
            String pwd = et.getText().toString().trim();
            if (pwd.length() < 6) {
                toast("密码至少 6 位");
                return;
            }
            d.dismiss();
            doSwitchAccount(who, pwd);
        });
        no.setOnClickListener(v -> d.dismiss());

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    /** 添加账号：填个名字和密码，就是登到那个账号（没有这个文件就用这名字新建） */
    private void showAddAccountDialog() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 14));
        box.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView t = new TextView(this);
        t.setText("添加账号");
        t.setTextSize(16);
        t.setTextColor(TEXT);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(t);

        final EditText nm = sideInput("账号（拼音，如 kunpeng）", "", false);
        box.addView(nm);
        final EditText pw = sideInput("密码（至少 6 位）", "", true);
        box.addView(pw);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button ok = flatBtn("登录", BLUE);
        Button no = flatBtn("取消", Color.parseColor("#8892a0"));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(42), 1);
        l1.rightMargin = dp(8);
        row.addView(ok, l1);
        row.addView(no, new LinearLayout.LayoutParams(0, dp(42), 1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(10);
        box.addView(row, blp);

        ok.setOnClickListener(v -> {
            String n = safeName(nm.getText().toString());
            String p = pw.getText().toString().trim();
            if (n.length() == 0) {
                toast("账号要填拼音");
                return;
            }
            if (p.length() < 6) {
                toast("密码至少 6 位");
                return;
            }
            if (offline()) {
                toast("现在没网，连上网络再登录");
                return;
            }
            d.dismiss();
            doSwitchAccount(n, p);
        });
        no.setOnClickListener(v -> d.dismiss());

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    /** ⚙ 设置：现在只放「注销」 */
    private void showSettingsSheet() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(round(Color.WHITE, 16));
        sheet.setPadding(dp(16), dp(8), dp(16), dp(16));

        LinearLayout handle = new LinearLayout(this);
        handle.setGravity(Gravity.CENTER);
        View bar = new View(this);
        bar.setBackground(round(Color.parseColor("#e4e7ec"), 3));
        handle.addView(bar, new LinearLayout.LayoutParams(dp(40), dp(5)));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(14));
        hlp.bottomMargin = dp(6);
        sheet.addView(handle, hlp);

        TextView title = new TextView(this);
        title.setText("设置");
        title.setTextSize(16);
        title.setTextColor(TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(dp(4), dp(6), dp(4), dp(8));
        sheet.addView(title);

        TextView quit = new TextView(this);
        quit.setText("🚪 退出当前账号（本机清空，云端还在）");
        quit.setTextSize(15);
        quit.setTextColor(Color.parseColor("#475467"));
        quit.setPadding(dp(10), dp(14), dp(10), dp(14));
        quit.setBackground(round(Color.parseColor("#f8fafc"), 10));
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.bottomMargin = dp(8);
        sheet.addView(quit, qlp);
        quit.setOnClickListener(v -> {
            d.dismiss();
            confirmQuit();
        });

        TextView out = new TextView(this);
        out.setText("🚪 注销账号（直接删掉这个账号）");
        out.setTextSize(15);
        out.setTextColor(Color.parseColor("#d92d20"));
        out.setPadding(dp(10), dp(14), dp(10), dp(14));
        out.setBackground(round(Color.parseColor("#fef3f2"), 10));
        sheet.addView(out);
        out.setOnClickListener(v -> {
            d.dismiss();
            confirmLogout();
        });

        TextView ver = new TextView(this);
        ver.setText("维护记录 v" + BuildConfig.VERSION_NAME);
        ver.setTextSize(11);
        ver.setTextColor(LIGHT);
        ver.setGravity(Gravity.CENTER);
        ver.setPadding(0, dp(12), 0, dp(2));
        sheet.addView(ver);

        d.setContentView(sheet);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.96f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    /** 退出当前账号：本机清空、云端保留，回到登录界面 */
    private void confirmQuit() {
        final String nm = myName();
        new AlertDialog.Builder(this)
                .setTitle("退出当前账号")
                .setMessage("退出「" + (nm.length() > 0 ? nm : "当前账号")
                        + "」？本机记录会清空，云端有备份，下次输账号密码登录会重新拉回来。")
                .setPositiveButton("退出", (d, w) -> doQuit())
                .setNegativeButton("取消", null).show();
    }

    private void doQuit() {
        final Dialog busy = showBusy("正在退出…");
        new Thread(() -> {
            try {
                if (myName().length() > 0) giteePut(syncRepo(), myFile(), syncToken(), myBackup());
            } catch (Exception ignored) {
            }
            runOnUiThread(() -> {
                if (busy != null) busy.dismiss();
                clearLocalAccount();
                setContentView(buildUi());
                render();
                showNameDialog();
                toast("已退出，云端有备份，下次登录会拉回来");
            });
        }).start();
    }

    /** 注销：直接把这个账号连云端文件一起删掉，回到起名界面 */
    private void confirmLogout() {
        final String nm = myName();
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 14));
        box.setPadding(dp(16), dp(16), dp(16), dp(16));

        TextView t = new TextView(this);
        t.setText("注销 " + (nm.length() > 0 ? nm : "当前账号"));
        t.setTextSize(16);
        t.setTextColor(TEXT);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(t);

        TextView msg = new TextView(this);
        msg.setText("会把你这个账号和云端的记录一起删掉，别人也看不到你的记录了。\n删了就回不来了，确定要删？");
        msg.setTextSize(12);
        msg.setTextColor(Color.parseColor("#475467"));
        msg.setLineSpacing(dp(4), 1f);
        msg.setPadding(0, dp(8), 0, dp(2));
        box.addView(msg);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button ok = flatBtn("删除账号", Color.parseColor("#d92d20"));
        Button no = flatBtn("再想想", Color.parseColor("#8892a0"));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(44), 1);
        l1.rightMargin = dp(8);
        row.addView(ok, l1);
        row.addView(no, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        box.addView(row, blp);

        ok.setOnClickListener(v -> {
            ok.setEnabled(false);
            ok.setText("正在删除…");
            new Thread(() -> {
                try {
                    final String file = myFile();
                    if (file.length() > 0) giteeDel(syncRepo(), file, syncToken());
                    runOnUiThread(() -> {
                        d.dismiss();
                        setCfg("acct_pwd_" + nm, "");     // 注销就把这个账号从列表里去掉
                        setCfg("dev_bound", "");          // 这台手机腾出来了，可以重新注册
                        deviceUnbind(nm);
                        clearLocalAccount();
                        setContentView(buildUi());
                        render();
                        showNameDialog();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        ok.setEnabled(true);
                        ok.setText("删除");
                        toast("没删成功，检查下网络再试");
                    });
                }
            }).start();
        });
        no.setOnClickListener(v -> d.dismiss());

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    /** 切换账号：把现在这份先传上去，再按填的账号+密码登过去（记录自动拉回来） */
    /** 点账号列表里的一行：同事之间直接切，不用输密码；只有密码被改过才让你输一次 */
    private void switchToAccount(final String who) {
        if (who == null || who.length() == 0) return;
        if (who.equals(myName())) return;
        // 只切「本机加过」的账号；没加过的（列表里也不显示）必须输一次密码
        String saved = cfg("acct_pwd_" + who);
        if (saved.length() == 0) {
            askPwdThenSwitch(who);
            return;
        }
        doSwitchHashed(who, saved);
    }

    /** 输入密码切换（第一次） */
    private void doSwitchAccount(final String nmRaw, final String pwd) {
        final String nm = safeName(nmRaw);
        if (pwd.length() < 6) {
            toast("密码至少 6 位");
            return;
        }
        doSwitchHashed(nm, hash(pwd), true, pwd);
    }

    /** 真切换：账号必须云端存在，密码哈希对得上 */
    private void doSwitchHashed(final String nmRaw, final String pwdHash) {
        doSwitchHashed(nmRaw, pwdHash, false);
    }

    /** typed=true 表示密码是刚手输的：不对就直接说不对，别再绕圈让你输 */
    private void doSwitchHashed(final String nmRaw, final String pwdHash, final boolean typed) {
        doSwitchHashed(nmRaw, pwdHash, typed, "");
    }

    /** plain：手输的明文密码（没手输就传空） */
    private void doSwitchHashed(final String nmRaw, final String pwdHash, final boolean typed,
                                final String plain) {
        final String nm = safeName(nmRaw);
        if (nm.length() == 0) {
            toast("账号要填名字");
            return;
        }
        if (nm.equals(myName())) {
            toast("这就是现在的账号");
            return;
        }
        final String repo = syncRepo(), token = syncToken();
        toast("正在切换…");
        new Thread(() -> {
            try {
                // 旧账号那份在本机先拼好，扔到后台去传，不挡切换
                final String oldName = myName(), oldFile = myFile();
                if (oldName.length() > 0 && !oldName.equals(nm)) {
                    String bak = null;
                    try {
                        bak = myBackup();
                    } catch (Exception ignored) {
                    }
                    if (bak != null) {
                        final String keep = bak;
                        new Thread(() -> {
                            try {
                                giteePut(repo, oldFile, token, keep);
                            } catch (Exception ignored) {
                            }
                        }).start();
                    }
                }
                // 关键路径只剩这一下：把目标账号拉下来
                String target = null;
                try {
                    target = giteeGet(repo, nm + ".json", token);
                } catch (Exception ignored) {
                }
                if (target == null || target.trim().length() == 0) {
                    runOnUiThread(() -> toast("没有「" + nm + "」这个账号，名字打错了？"));
                    return;
                }
                JSONObject o = new JSONObject(target);
                String p = o.optString("pwd", "");
                boolean pwdOk = cloudPwdOk(o, typed ? plain : "", pwdHash);
                if (!pwdOk) {
                    runOnUiThread(() -> {
                        if (typed) {
                            toast("「" + nm + "」的密码不对，再输一次");   // 手输的错就是错，不动已记的
                            return;
                        }
                        setCfg("acct_pwd_" + nm, "");   // 记住的密码变了：忘掉，让他重输一次
                        toast("「" + nm + "」的密码改过了，输一次新的");
                        askPwdThenSwitch(nm);
                    });
                    return;
                }
                final String remember = pwdHash.length() > 0 ? pwdHash : p;
                String pv = o.optString("pwd", "");
                String ptInCloud = pv.length() > 0 && !pv.matches("[0-9a-f]{64}") ? pv : "";
                final String plainOut = plain.length() > 0 ? plain : ptInCloud;
                final String shareKey = o.optString("share_key", "");
                clearLocalAccount();
                setCfg("sync_name", nm);
                setCfg("sync_pwd", remember);
                setCfg("sync_pwd_text", plainOut);
                if (remember.length() > 0) setCfg("acct_pwd_" + nm, remember);
                if (shareKey.length() > 0) setCfg("share_key", shareKey);
                absorb(nm + ".json", target);   // 刚拿到手，不再多发一次请求
                runOnUiThread(() -> {
                    setContentView(buildUi());
                    render();
                    toast("已切到 " + nm);
                    schedulePush();     // 顺手把明文密码一起写进云端，别人照着就能输
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("云端暂时连不上，稍后再试一次（不是你的网络问题）"));
            }
        }).start();
    }

    /** 清空这台手机上的账号和记录（云端已经保存好了），回到「起名字」 */
    private void clearLocalAccount() {
        synchronized (this) {
            records.clear();
            trash.clear();
            Store.save(this, false, records);
            Store.save(this, true, trash);
        }
        getSharedPreferences("weixiu_store", MODE_PRIVATE).edit()
                .remove("sync_name").remove("sync_pwd").remove("sync_pwd_text")
                .remove("share_key").remove("share_pwd")
                .remove("peer_checked").remove("peer_unlocked").remove("peer_filter")
                .remove("perm_deleted").remove("perm_nums")
                .apply();
        synchronized (permDeleted) {
            permDeleted.clear();
        }
        synchronized (permNums) {
            permNums.clear();
        }
        peerChecked.clear();
        peerUnlocked.clear();
        peerRecs.clear();
        peerTrashes.clear();
        peerShare.clear();
        peerShareKey.clear();
        peerCache.clear();
        peerOwners = new ArrayList<>();
        peerFilter = "";
        peerOpen = false;
        selfLoaded = false;
        peerAutoPulled = false;
    }

    /** 「我的」面板里的一行按钮 */
    private TextView meRow(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(14);
        tv.setTextColor(TEXT);
        tv.setPadding(dp(6), dp(14), dp(6), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        tv.setLayoutParams(lp);
        tv.setBackground(round(Color.parseColor("#f6f8fb"), 10));
        return tv;
    }

    /** 改名字 / 改口令：云端重名且口令对不上就不让改 */
    private void showSyncConfig() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 14));
        box.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView title = new TextView(this);
        title.setText("改名字");
        title.setTextSize(16);
        title.setTextColor(TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(title);

        final EditText etName = cfgLine(box, "新名字（拼音，只能用字母）",
                myName(), "如 kunpeng / yupeng / laowang");
        final EditText etPwd = cfgLine(box, "老密码", "", "现在这个账号的密码，改完名字还是它");
        etPwd.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etName.setSelectAllOnFocus(true);
        etName.requestFocus();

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
        blp.topMargin = dp(12);
        box.addView(btns, blp);

        ok.setOnClickListener(v -> {
            final String nm = safeName(etName.getText().toString());
            final String pwd = etPwd.getText().toString().trim();
            final String oldNm = myName();
            if (nm.length() == 0) {
                toast("名字要填拼音，比如 kunpeng");
                return;
            }
            if (pwd.length() < 6) {
                toast("密码至少 6 位");
                return;
            }
            if (offline()) {
                toast("现在没网，连上网络才能改名字");
                return;
            }
            ok.setEnabled(false);
            ok.setText("核对中…");
            final Handler ui = new Handler(Looper.getMainLooper());
            final Runnable guard = () -> {
                ok.setEnabled(true);
                ok.setText("保存");
                toast("核对超时了（网络太慢），再点一次就行");
            };
            ui.postDelayed(guard, 12000);
            new Thread(() -> {
                try {
                    String myPlain = cfg("sync_pwd_text");
                    boolean samePwd = myPlain.length() > 0 ? myPlain.equals(pwd) : hash(pwd).equals(myPwdHash());
                    String taken = (nm.equals(oldNm) && samePwd) ? null : nameTaken(nm, pwd);
                    if ("offline".equals(taken)) {
                        ui.removeCallbacks(guard);
                        ui.post(() -> {
                            ok.setEnabled(true);
                            ok.setText("保存");
                            toast("连不上云端，网络不好先别改名");
                        });
                        return;
                    }
                    if ("taken".equals(taken)) {
                        ui.removeCallbacks(guard);
                        ui.post(() -> {
                            ok.setEnabled(true);
                            ok.setText("保存");
                            toast("「" + nm + "」已经有人用了：口令对不上，换个名字");
                        });
                        return;
                    }
                    ui.post(() -> ok.setText("正在改…"));
                    final String repo = syncRepo(), token = syncToken();
                    if (oldNm.length() == 0 || oldNm.equals(nm)) {
                        ui.removeCallbacks(guard);
                        ui.post(() -> {
                            setCfg("sync_name", nm);
                            setCfg("sync_pwd", hash(pwd));
                            setCfg("sync_pwd_text", pwd);
                            setCfg("dev_bound", nm);
                            deviceBind(nm);
                            setCfg("acct_pwd_" + nm, hash(pwd));
                            updateAvatar();
                            d.dismiss();
                            toast("已保存：我的文件是 " + myFile());
                            autoPullPeers();
                        });
                        return;
                    }
                    // 改名：云端有同名的（本来就是自己的）就直接认，没有才建一份，最后删掉旧名字
                    final String oldFile = oldNm + ".json", newFile = nm + ".json";
                    String oldText;
                    try {
                        oldText = giteeGet(repo, oldFile, token);
                    } catch (Exception e1) {
                        ui.removeCallbacks(guard);
                        ui.post(() -> {
                            ok.setEnabled(true);
                            ok.setText("保存");
                            toast("读不到云端的旧文件，这次没改（" + msgOf(e1) + "），过一会儿再试");
                        });
                        return;
                    }
                    if (oldText == null || !oldText.trim().startsWith("{")) {
                        ui.removeCallbacks(guard);
                        ui.post(() -> {
                            ok.setEnabled(true);
                            ok.setText("保存");
                            toast("云端还没有你的文件，先在主界面记一条让它传上去，再改名");
                        });
                        return;
                    }
                    String target = null;
                    try {
                        target = giteeGet(repo, newFile, token);
                    } catch (Exception e2) {
                        ui.removeCallbacks(guard);
                        ui.post(() -> {
                            ok.setEnabled(true);
                            ok.setText("保存");
                            toast("核对不到云端的新名字，这次没改（" + msgOf(e2) + "），过一会儿再试");
                        });
                        return;
                    }
                    boolean myOldFile = false;
                    if (target != null && target.trim().startsWith("{")) {
                        try {
                            myOldFile = cloudPwdOk(new JSONObject(target), pwd, "");
                        } catch (Exception ignored) {
                        }
                        boolean hasData = target.length() > 220;
                        if (hasData && !myOldFile) {
                            ui.removeCallbacks(guard);
                            ui.post(() -> {
                                ok.setEnabled(true);
                                ok.setText("保存");
                                toast("「" + nm + "」云端已经有一份别人的记录，换个名字");
                            });
                            return;
                        }
                    }
                    // 改名就一件事：把旧文件内容原样抄到新名字下（记录、回收站一条不落），再删旧文件
                    try {
                        JSONObject cp = new JSONObject(oldText);
                        cp.put("owner", nm);
                        giteePut(repo, newFile, token, cp.toString());
                    } catch (Exception e3) {
                        ui.removeCallbacks(guard);
                        ui.post(() -> {
                            ok.setEnabled(true);
                            ok.setText("保存");
                            toast("搬文件没成功（" + msgOf(e3) + "），名字没改，数据都还在 " + oldFile);
                        });
                        return;
                    }
                    try {
                        giteeDel(repo, oldFile, token);
                    } catch (Exception ignored) {
                    }
                    ui.removeCallbacks(guard);
                    ui.post(() -> {
                        d.dismiss();
                        setCfg("sync_name", nm);
                        setCfg("sync_pwd", hash(pwd));
                        setCfg("sync_pwd_text", pwd);
                        setCfg("dev_bound", nm);
                        deviceBind(nm);
                        setCfg("acct_pwd_" + nm, hash(pwd));
                        setCfg("acct_pwd_" + oldNm, "");
                        updateAvatar();
                        if (peerOpen && peerRefresh != null) peerRefresh.run();
                        toast("改好了：" + nm + ".json");
                    });
                } catch (Throwable t) {
                    ui.removeCallbacks(guard);
                    ui.post(() -> {
                        ok.setEnabled(true);
                        ok.setText("保存");
                        toast("没改成：" + msgOf(t) + "；名字还是 " + oldNm);
                    });
                }
            }).start();
        });
        no.setOnClickListener(v -> d.dismiss());

        ScrollView sc = new ScrollView(this);
        sc.addView(box);
        d.setContentView(sc);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.94f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        d.show();
    }

    /** 弹窗里的一行：小标题 + 输入框 */
    private EditText cfgLine(LinearLayout parent, String label, String value, String hint) {
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(11);
        l.setTextColor(Color.parseColor("#475467"));
        l.setPadding(0, dp(8), 0, 0);
        parent.addView(l);
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setTextSize(13);
        e.setSingleLine(true);
        e.setTextColor(TEXT);
        e.setHintTextColor(Color.parseColor("#8a94a6"));
        e.setBackground(border(Color.parseColor("#f9fafb"), Color.parseColor("#d0d5dd"), 8));
        e.setPadding(dp(10), dp(7), dp(10), dp(7));
        parent.addView(e, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    /** 改名搬数据时合并两个数组：同一个客户的同一条只留一份，owner 清掉（谁的文件就是谁的） */
    private JSONArray mergeJsonArray(JSONArray base, JSONArray extra, boolean byId) {
        JSONArray out = new JSONArray();
        Map<String, Boolean> seen = new HashMap<>();
        for (int pass = 0; pass < 2; pass++) {
            JSONArray src = pass == 0 ? base : extra;
            if (src == null) continue;
            for (int i = 0; i < src.length(); i++) {
                JSONObject o = src.optJSONObject(i);
                if (o == null) continue;
                try {
                    Record r = Record.fromJson(o);
                    String key = byId ? String.valueOf(r.id)
                            : (join(r.allNumbers()) + "|" + r.time);
                    if (seen.containsKey(key)) continue;
                    seen.put(key, true);
                    JSONObject c = new JSONObject(o.toString());
                    c.put("owner", "");
                    out.put(c);
                } catch (Exception ignored) {
                }
            }
        }
        return out;
    }

    /** 合并「彻底删除」名单这类纯值数组 */
    private JSONArray mergePlain(JSONArray base, JSONArray extra) {
        JSONArray out = new JSONArray();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int pass = 0; pass < 2; pass++) {
            JSONArray src = pass == 0 ? base : extra;
            if (src == null) continue;
            for (int i = 0; i < src.length(); i++) {
                Object v = src.opt(i);
                if (v == null) continue;
                String k = String.valueOf(v);
                if (k.length() == 0 || seen.contains(k)) continue;
                seen.add(k);
                out.put(v);
            }
        }
        return out;
    }

    /** 打开同事页：直接把整窗换成同事页，和主界面用同一套渲染方式，最稳 */
    /** 同事列表页：每个同事一行，点开要先输入他的分享口令 */
    private void showPeerSheet() {
        peerOpen = true;
        peerViewTrash = false;      // 每次进来都先看记录，不记住上次停在回收站
        setContentView(peerListPage());
    }

    /** 同事页：上面是「全部 + 每个人」的标签，下面是记录（2图那种一行） */
    /** 同事页：只显示侧边栏里打了√的人，右下角一个回收站图标（和主页一样） */
    private View peerListPage() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);       // 和主页同底色，白卡片才看得出来
        final ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        final LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), dp(12), dp(12), dp(126));
        sv.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText(peerViewTrash ? "🗑 同事回收站" : "👥 同事");
        t.setTextSize(16);
        t.setTextColor(TEXT);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        head.addView(t);

        // 搜索（和主页回收站那个一样）
        final EditText pSearch = new EditText(this);
        pSearch.setHint("搜索号码/村庄/账号...");
        pSearch.setTextSize(12);
        pSearch.setSingleLine(true);
        pSearch.setBackground(round(Color.parseColor("#f9fafb"), 8));
        pSearch.setPadding(dp(8), dp(6), dp(8), dp(6));
        LinearLayout.LayoutParams pslp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        pslp.leftMargin = dp(8);
        head.addView(pSearch, pslp);

        final boolean[] pSortByVillage = {false};
        final Button pSort = miniBtnText("按时间↓");
        LinearLayout.LayoutParams psmp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        psmp.leftMargin = dp(6);
        head.addView(pSort, psmp);

        Button close = miniBtn("✕");
        close.setOnClickListener(v -> closePeer());
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(dp(32), dp(32));
        cbp.leftMargin = dp(6);
        head.addView(close, cbp);
        col.addView(head);

        final LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setPadding(0, dp(10), 0, 0);
        col.addView(holder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 底部一条：共N条 · 第x/y页 + 上/下一页（只在回收站模式出现）
        final LinearLayout pBar = new LinearLayout(this);
        pBar.setGravity(Gravity.CENTER_VERTICAL);
        pBar.setBackgroundColor(Color.WHITE);
        pBar.setPadding(dp(12), dp(8), dp(72), dp(8));
        final TextView pInfo = new TextView(this);
        pInfo.setTextSize(12);
        pInfo.setTextColor(SUB);
        pBar.addView(pInfo, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final Button pPrev = miniBtnText("上一页");
        final Button pNext = miniBtnText("下一页");
        pBar.addView(pPrev, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));
        LinearLayout.LayoutParams pnlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        pnlp.leftMargin = dp(6);
        pBar.addView(pNext, pnlp);
        pBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams pflp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pflp.gravity = Gravity.BOTTOM;
        root.addView(pBar, pflp);

        // 每页 10 条，翻页重铺
        final int[] pPage = {1};
        final java.util.List<Record> pool = new java.util.ArrayList<>();
        final int[] shown = {0};
        final int[] lastY = {0};
        final Runnable[] more = new Runnable[1];
        final Runnable[] load = new Runnable[1];

        more[0] = () -> {
            int n = Math.min(pool.size(), shown[0] + 30);
            for (int i = shown[0]; i < n; i++) {
                holder.addView(buildRow(pool.get(i), false, true, peerViewTrash));
            }
            shown[0] = n;
        };

        load[0] = () -> {
            holder.removeAllViews();
            pool.clear();
            shown[0] = 0;
            lastY[0] = 0;
            List<String> people = new ArrayList<>(peerChecked);
            String kw = pSearch.getText().toString().trim();
            if (peerViewTrash) {
                List<Record> trs = new ArrayList<>();
                for (String who : people) {
                    if (peerTrashes.get(who) != null) trs.addAll(peerTrashes.get(who));
                }
                if (kw.length() > 0) {
                    List<Record> keep = new ArrayList<>();
                    for (Record r : trs)
                        if ((r.village + r.account + join(r.phones) + r.owner).contains(kw)) keep.add(r);
                    trs = keep;
                }
                if (pSortByVillage[0]) {
                    Collections.sort(trs, (a, b) -> {
                        int c = a.village.compareTo(b.village);
                        return c != 0 ? c : Long.compare(b.delTime, a.delTime);
                    });
                } else {
                    Collections.sort(trs, (a, b) -> Long.compare(b.delTime, a.delTime));
                }
                int total = trs.size();
                int totalPage = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
                if (pPage[0] > totalPage) pPage[0] = totalPage;
                if (pPage[0] < 1) pPage[0] = 1;
                int from = (pPage[0] - 1) * PAGE_SIZE;
                int to = Math.min(from + PAGE_SIZE, total);
                pool.addAll(trs.subList(from, to));
                pInfo.setText("共" + total + "条 · 第" + pPage[0] + "/" + totalPage + "页");
                pPrev.setEnabled(pPage[0] > 1);
                pNext.setEnabled(pPage[0] < totalPage);
                pBar.setVisibility(View.VISIBLE);
                if (pool.isEmpty()) emptyHint(holder, "他的回收站是空的");
            } else {
                pBar.setVisibility(View.GONE);
                List<Record> recs = new ArrayList<>();
                for (String who : people) {
                    if (peerRecs.get(who) != null) recs.addAll(peerRecs.get(who));
                }
                if (people.isEmpty()) {
                    emptyHint(holder, "还没勾同事\n点头像，在「全部」里给名字打√，他们才显示在这里");
                    return;
                }
                List<Record> kept = new ArrayList<>();
                for (Record r : dedupe(recs))
                    if (kw.length() == 0
                            || (r.village + r.account + join(r.phones) + r.owner).contains(kw)) kept.add(r);
                if (pSortByVillage[0]) {
                    Collections.sort(kept, (a, b) -> {
                        int c = a.village.compareTo(b.village);
                        return c != 0 ? c : Long.compare(b.time, a.time);
                    });
                } else {
                    Collections.sort(kept, (a, b) -> Long.compare(b.time, a.time));
                }
                pool.addAll(kept);
                if (pool.isEmpty()) {
                    emptyHint(holder, "勾的这几位还没有记录");
                    return;
                }
            }
            more[0].run();
        };

        sv.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (!v.canScrollVertically(1) && shown[0] < pool.size()) more[0].run();
        });

        pSearch.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s2, int a2, int b2, int c2) {}
            public void onTextChanged(CharSequence s2, int a2, int b2, int c2) {}
            public void afterTextChanged(android.text.Editable e2) {
                pPage[0] = 1;
                load[0].run();
            }
        });
        pSort.setOnClickListener(v -> {
            pSortByVillage[0] = !pSortByVillage[0];
            pSort.setText(pSortByVillage[0] ? "按地址" : "按时间↓");
            pPage[0] = 1;
            load[0].run();
        });

        pPrev.setOnClickListener(v -> {
            if (pPage[0] > 1) { pPage[0]--; load[0].run(); sv.scrollTo(0, 0); }
        });
        pNext.setOnClickListener(v -> {
            if (pNext.isEnabled()) { pPage[0]++; load[0].run(); sv.scrollTo(0, 0); }
        });

        peerRefresh = () -> load[0].run();
        load[0].run();

        // 右下角回收站：和主页那个一样，切换只重铺列表，不重建整页
        Button fabTrash = floatBtn("🗑");
        if (peerViewTrash) fabTrash.setBackground(round(BLUE, 14));
        fabTrash.setOnClickListener(v -> {
            peerViewTrash = !peerViewTrash;
            pPage[0] = 1;
            t.setText(peerViewTrash ? "🗑 同事回收站" : "👥 同事");
            fabTrash.setBackground(round(peerViewTrash ? BLUE : FLOAT_BG, 14));
            load[0].run();
            sv.scrollTo(0, 0);
        });
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(50), dp(50));
        flp.gravity = Gravity.BOTTOM | Gravity.END;
        flp.rightMargin = dp(14);
        flp.bottomMargin = dp(16);
        root.addView(fabTrash, flp);

        sv.postDelayed(() -> {
            if (myName().length() == 0) {
                showNameDialog();
            } else if (!peerAutoPulled) {
                peerAutoPulled = true;
                pullAllAsync(() -> {
                    if (peerOpen && load[0] != null) load[0].run();
                });
            }
        }, 300);
        return root;
    }

    /** 问分享口令，输对了就解锁 + 持久记住，然后回调 */
    private void askShare(final String who, final Runnable ok) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(Color.WHITE, 14));
        box.setPadding(dp(16), dp(16), dp(16), dp(16));

        final String key = peerKey(who);
        TextView t = new TextView(this);
        t.setText("看 " + who + " 的记录要先输入他的分享密钥" + (key.length() > 0 ? "（6 位数字）" : ""));
        t.setTextSize(15);
        t.setTextColor(TEXT);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(t);

        final EditText et = cfgLine(box, "分享密钥", "", "问一下 " + who + " 是多少");
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (key.length() > 0) et.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(key.length())});

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        Button okBtn = flatBtn("查看", BLUE);
        Button no = flatBtn("取消", Color.parseColor("#8892a0"));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(44), 1);
        l1.rightMargin = dp(8);
        btns.addView(okBtn, l1);
        btns.addView(no, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        box.addView(btns, blp);

        okBtn.setOnClickListener(v -> {
            String pwd = et.getText().toString().trim();
            if (pwd.length() == 0) {
                toast("要输口令");
                return;
            }
            boolean okKey = key.length() > 0 ? pwd.equals(key) : hash(pwd).equals(peerShare(who));
            if (okKey) {
                peerUnlocked.add(who);
                StringBuilder ub = new StringBuilder();
                for (String x : peerUnlocked) {
                    if (ub.length() > 0) ub.append(",");
                    ub.append(x);
                }
                unlockedRaw = ub.toString();
                setCfg("peer_unlocked", unlockedRaw);
                if (key.length() > 0) setCfg("peer_key_" + who, key);
                schedulePush();
                d.dismiss();
                if (ok != null) ok.run();
            } else {
                toast("密钥不对，再问问 " + who);
            }
        });
        no.setOnClickListener(v -> d.dismiss());

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.9f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    /** 在「我的」面板里点同事：解锁就直接进，有口令先输 */
    private void openPeer(final String who) {
        if (peerUnlocked.contains(who) || !hasShare(who)) {
            peerFilter = who;
            peerViewTrash = false;
            peerOpen = true;
            setContentView(peerListPage());
            return;
        }
        peerOpen = true;
        setContentView(peerListPage());
        askShare(who, () -> {
            peerFilter = who;
            peerViewTrash = false;
            setContentView(peerListPage());
        });
    }

    private String peerShare(String who) {
        String h = peerShare.get(who);
        return h == null ? "" : h;
    }

    private String peerKey(String who) {
        String h = peerShareKey.get(who);
        return h == null ? "" : h;
    }

    /** 这个人有没有设分享密钥（新的是 6 位数字，老的是哈希） */
    private boolean hasShare(String who) {
        return peerKey(who).length() > 0 || peerShare(who).length() > 0;
    }

    /** 侧栏上那句「分享密钥：123456（点一下复制）」 */
    private String shareKeyLine() {
        String k = cfg("share_key");
        if (k.length() > 0) return "🔒 分享密钥：" + k + "（点一下复制）";
        if (cfg("share_pwd").length() > 0) return "🔒 分享密钥：已设（点「刷新」换成 6 位数字）";
        return "🔒 分享密钥：未设（点「刷新」生成 6 位数字）";
    }

    /** 点分享密钥：直接复制这 6 位数字 */
    private void copyShareKey() {
        String k = cfg("share_key");
        if (k.length() == 0) {
            toast("还没设密钥，点右边「刷新」生成一个");
            return;
        }
        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(android.content.ClipData.newPlainText("分享密钥", k));
            toast("已复制：" + k);
        }
    }

    /** 侧栏上那句「分享密钥：123456 / 未设」 */
    private String shareKeyText() {
        String k = cfg("share_key");
        if (k.length() > 0) return k + "（点一下换新的）";
        if (cfg("share_pwd").length() > 0) return "已设（旧口令，点一下换成 6 位数字）";
        return "未设（点一下生成 6 位数字）";
    }

    /** 把打了√的同事的记录铺出来；回收站模式铺他们删掉的 */
    private void fillPeerBody(LinearLayout holder) {
        holder.removeAllViews();
        List<String> people = new ArrayList<>(peerChecked);
        List<Record> recs = new ArrayList<>();
        List<Record> trs = new ArrayList<>();
        for (String who : people) {
            if (peerRecs.get(who) != null) recs.addAll(peerRecs.get(who));
            if (peerTrashes.get(who) != null) trs.addAll(peerTrashes.get(who));
        }
        if (people.isEmpty()) {
            emptyHint(holder, "还没勾同事\n点头像，在「全部」里给名字打√，他们才显示在这里");
            return;
        }
        if (peerViewTrash) {
            if (trs.isEmpty()) {
                emptyHint(holder, "回收站是空的");
            } else {
                fillPeerTrash(holder, trs);
            }
            return;
        }
        if (recs.isEmpty()) {
            emptyHint(holder, "勾的这几位还没有记录");
            return;
        }
        fillPeer(holder, dedupe(recs));
    }

    private void emptyHint(LinearLayout holder, String text) {
        TextView e = new TextView(this);
        e.setText(text);
        e.setTextSize(13);
        e.setTextColor(LIGHT);
        e.setGravity(Gravity.CENTER);
        e.setPadding(0, dp(50), 0, dp(50));
        holder.addView(e);
    }

    /** 同事的回收站（被删掉的历史记录） */
    private void fillPeerTrash(LinearLayout holder, List<Record> list) {
        holder.removeAllViews();
        if (list == null || list.isEmpty()) {
            emptyHint(holder, "他的回收站是空的");
            return;
        }
        for (Record r : list) holder.addView(buildRow(r, false, true, true));
    }

    private boolean peerOpen = false;
    private Runnable peerRefresh;

    /** 关闭同事页，回到主界面（主界面重新按当前数据渲染一次） */
    private void closePeer() {
        if (!peerOpen) return;
        peerOpen = false;
        peerViewTrash = false;      // 关掉就复位，下次打开是记录列表
        peerHolder = null;
        setContentView(buildUi());
        render();
    }

    @Override
    public void onBackPressed() {
        if (peerOpen) {
            closePeer();
            return;
        }
        super.onBackPressed();
    }

    /** 拉全部同事（后台线程），干完在主线程回调 */
    private void pullAllAsync(final Runnable after) {
        if (!hasSyncCfg()) {
            if (myName().length() == 0) showNameDialog();
            return;
        }
        new Thread(() -> {
            for (int attempt = 0; attempt < 2; attempt++) {
                try {
                    final List<Record> list = pullEveryone(syncRepo(), syncToken(), myFile());
                    peerCache = list;
                    runOnUiThread(() -> {
                        if (after != null) after.run();
                    });
                    return;
                } catch (Exception e) {
                    if (attempt == 0) {
                        try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
                    }
                    // 两次都没拉到就不吭声：手上还有上次的名单，先照常用
                }
            }
            runOnUiThread(() -> {
                if (after != null) after.run();
            });
        }).start();
    }

    /** 按当前筛选的人过滤 */
    private List<Record> filtered(List<Record> list) {
        if (peerFilter == null || peerFilter.length() == 0) return list;
        List<Record> out = new ArrayList<>();
        for (Record r : list) {
            if (peerFilter.equals(r.owner)) out.add(r);
        }
        return out;
    }

    private LinearLayout peerFilterBar;

    /** 同事面板顶部那排人名标签：全部 / kunpeng 12 / yupeng 5 … */
    private void buildFilterBar(LinearLayout bar) {
        bar.removeAllViews();
        if (peerOwners == null || peerOwners.isEmpty()) return;
        // 上次看的那个人如果不在了，就退回「全部」
        if (peerFilter.length() > 0 && !peerOwners.contains(peerFilter)) {
            peerFilter = "";
            setCfg("peer_filter", "");
        }
        Map<String, Integer> counts = new HashMap<>();
        for (Record r : peerCache) {
            Integer c = counts.get(r.owner);
            counts.put(r.owner, c == null ? 1 : c + 1);
        }
        bar.addView(pill("全部 " + peerCache.size(), peerFilter.length() == 0, v -> {
            peerFilter = "";
            setCfg("peer_filter", "");
            refreshPeerList();
        }));
        for (final String who : peerOwners) {
            Integer c = counts.get(who);
            bar.addView(pill(who + " " + (c == null ? 0 : c), peerFilter.equals(who), v -> {
                peerFilter = who;
                setCfg("peer_filter", who);       // 记住，下次打开还是这个人的
                refreshPeerList();
            }));
        }
    }

    private void refreshPeerList() {
        if (peerHolder == null) return;
        buildFilterBar(peerFilterBar == null ? new LinearLayout(this) : peerFilterBar);
        fillPeer(peerHolder, filtered(peerCache));
    }

    /** 一个小圆角标签 */
    private TextView pill(String text, boolean active, View.OnClickListener onClick) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(11);
        tv.setTextColor(active ? Color.WHITE : Color.parseColor("#475467"));
        tv.setBackground(round(active ? BLUE : Color.parseColor("#eef2f7"), 12));
        tv.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(6);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(onClick);
        return tv;
    }

    private static final int REQ_PEER_FILE = 202;
    private LinearLayout peerHolder;
    /** 打开同事页时自动拉一次，只拉一次免得来回刷 */
    private boolean peerAutoPulled = false;

    private void showPeerEmpty(LinearLayout holder) {
        TextView e = new TextView(this);
        String msg = myName().length() == 0
                ? "还没起名字\n回到主界面点左上角头像 →「改名字」，填个拼音名就行。"
                : "还没有别人的记录\n伙计们填好自己的名字、录过一条并联网保存后，这里就会出现他。\n点「🔄拉取」可以再拉一次。";
        e.setText(msg);
        e.setTextSize(13);
        e.setTextColor(LIGHT);
        e.setGravity(Gravity.CENTER);
        e.setLineSpacing(dp(4), 1f);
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

    /** 解析备份里的回收站（同事被删掉的历史记录） */
    private List<Record> parsePeerTrash(String text) {
        List<Record> out = new ArrayList<>();
        try {
            Object root = new JSONTokener(text).nextValue();
            JSONArray tr = null;
            if (root instanceof JSONObject) tr = ((JSONObject) root).optJSONArray("trash");
            if (tr == null) return out;
            for (int i = 0; i < tr.length(); i++) {
                JSONObject o = tr.optJSONObject(i);
                if (o != null) out.add(Record.fromJson(o));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void fillPeer(LinearLayout holder, List<Record> list) {
        holder.removeAllViews();
        if (list == null || list.isEmpty()) {
            showPeerEmpty(holder);
            return;
        }
        for (Record r : list) holder.addView(buildRow(r, false, true, false));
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
        if (req == REQ_PHOTO) {
            if (res != RESULT_OK || data == null) return;
            List<Uri> got = new ArrayList<>();
            ClipData cd = data.getClipData();
            if (cd != null) {
                for (int i = 0; i < cd.getItemCount(); i++) got.add(cd.getItemAt(i).getUri());
            } else if (data.getData() != null) {
                got.add(data.getData());
            }
            for (Uri u : got) {
                if (fbPhotos.size() >= 3) break;
                fbPhotos.add(u);
            }
            renderFbPhotos();
            return;
        }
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
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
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

    /** 状态栏高度：全屏弹窗时给它留出位置，别把标题顶到刘海下面 */
    private int statusBarH() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (id > 0) return getResources().getDimensionPixelSize(id);
        return dp(24);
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

    /**
     * 极简文件共享 Provider：把下载好的 APK 以 content:// 形式交给系统安装器。
     * 不用 androidx 的 FileProvider，免得再去改 gradle 依赖。
     */
    public static class ApkProvider extends ContentProvider {

        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public ParcelFileDescriptor openFile(Uri uri, String mode)
                throws FileNotFoundException {
            File f = new File(uri.getPath());
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        }

        @Override
        public Cursor query(Uri uri, String[] projection, String selection,
                            String[] selectionArgs, String sortOrder) {
            File f = new File(uri.getPath());
            String[] cols = {"_display_name", "_size"};
            MatrixCursor c = new MatrixCursor(cols, 1);
            c.addRow(new Object[]{f.getName(), f.length()});
            return c;
        }

        @Override
        public String getType(Uri uri) {
            return "application/vnd.android.package-archive";
        }

        @Override
        public Uri insert(Uri uri, ContentValues values) {
            return null;
        }

        @Override
        public int delete(Uri uri, String selection, String[] selectionArgs) {
            return 0;
        }

        @Override
        public int update(Uri uri, ContentValues values, String selection,
                          String[] selectionArgs) {
            return 0;
        }
    }
}
