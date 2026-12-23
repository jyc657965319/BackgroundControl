package com.jyc.appcontrol;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 单应用组件管理：逐项停用/启用 Service、Receiver、Provider、Activity。 */
public class ComponentActivity extends Activity {

    public static final String EXTRA_PKG = "pkg";
    public static final String EXTRA_LABEL = "label";

    static final class CompItem {
        String type;
        String cls;
        String extra;
        boolean exported;
        boolean enabled;
    }

    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<CompItem> all = new ArrayList<>();
    private final List<CompItem> shown = new ArrayList<>();
    private final Set<String> busyKeys = new HashSet<>();
    private final List<TextView> filterViews = new ArrayList<>();

    private String pkg;
    private String label;
    private PackageManager pm;
    private CompAdapter adapter;
    private Ui.SearchBox searchBox;
    private TextView status;
    private TextView emptyView;
    private String filter = "all";
    private boolean loading = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pkg = getIntent().getStringExtra(EXTRA_PKG);
        label = getIntent().getStringExtra(EXTRA_LABEL);
        if (pkg == null || pkg.trim().isEmpty()) {
            finish();
            return;
        }
        if (label == null || label.trim().isEmpty()) label = pkg;
        getWindow().setStatusBarColor(Ui.BG_HEADER);
        getWindow().setNavigationBarColor(Color.WHITE);
        pm = getPackageManager();
        setContentView(buildUi());
        loadComponents();
    }

    @Override
    protected void onDestroy() {
        exec.shutdownNow();
        super.onDestroy();
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG_PAGE);

        // 顶栏
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(Ui.BG_HEADER);
        header.setPadding(dp(14), dp(10), dp(16), dp(13));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = new TextView(this);
        back.setText("‹ 返回");
        back.setTextSize(14);
        back.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        back.setTextColor(0xFFE2E8F0);
        back.setPadding(dp(4), dp(4), dp(10), dp(4));
        back.setOnClickListener(v -> finish());
        topRow.addView(back);

        TextView title = new TextView(this);
        title.setText(label);
        title.setTextSize(18);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(Color.WHITE);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.leftMargin = dp(4);
        topRow.addView(title, titleLp);
        header.addView(topRow);

        TextView pkgView = new TextView(this);
        pkgView.setText(pkg);
        pkgView.setTextSize(10.5f);
        pkgView.setTextColor(0xFF94A3B8);
        pkgView.setPadding(dp(4), dp(3), 0, 0);
        pkgView.setSingleLine(true);
        pkgView.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(pkgView);

        status = new TextView(this);
        status.setText("正在读取组件…");
        status.setTextSize(11.5f);
        status.setTextColor(0xFFCBD5E1);
        status.setPadding(dp(4), dp(6), 0, 0);
        status.setOnClickListener(v -> {
            if (!loading) loadComponents();
        });
        header.addView(status);

        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 搜索框
        searchBox = Ui.searchBox(this, "搜索组件名或完整类名");
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.setMargins(dp(12), dp(11), dp(12), 0);
        root.addView(searchBox.root, searchLp);
        searchBox.edit.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter();
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });

        // 提示
        TextView tip = Ui.infoBanner(this,
                "提示：停用导出的 Service / Receiver / Provider 可阻断被其他应用或系统拉起；停用 Activity 可能导致界面无法打开，所有改动可在本页随时恢复。");
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tipLp.setMargins(dp(12), dp(9), dp(12), dp(2));
        root.addView(tip, tipLp);

        // 类型筛选（横向可滚动，避免小屏遮挡）
        HorizontalScrollView filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filterBar = new LinearLayout(this);
        filterBar.setOrientation(LinearLayout.HORIZONTAL);
        filterBar.setPadding(dp(12), dp(8), dp(12), dp(4));
        addFilterChip(filterBar, "all", "全部");
        addFilterChip(filterBar, "Service", "Service");
        addFilterChip(filterBar, "Receiver", "Receiver");
        addFilterChip(filterBar, "Provider", "Provider");
        addFilterChip(filterBar, "Activity", "Activity");
        filterScroll.addView(filterBar);
        root.addView(filterScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout listWrap = new FrameLayout(this);
        root.addView(listWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        ListView listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(dp(8));
        listView.setPadding(dp(10), dp(4), dp(10), dp(10));
        listView.setClipToPadding(false);
        listView.setBackgroundColor(Ui.BG_PAGE);
        listView.setVerticalScrollBarEnabled(false);
        adapter = new CompAdapter();
        listView.setAdapter(adapter);
        listWrap.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyView = new TextView(this);
        emptyView.setText("没有匹配的组件");
        emptyView.setTextSize(14);
        emptyView.setTextColor(Ui.TEXT_SECONDARY);
        emptyView.setGravity(Gravity.CENTER);
        listWrap.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        listView.setEmptyView(emptyView);

        return root;
    }

    private void addFilterChip(LinearLayout parent, String key, String text) {
        TextView chip = Ui.chip(this, text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(7);
        chip.setLayoutParams(lp);
        chip.setTag(key);
        chip.setOnClickListener(v -> {
            filter = key;
            updateFilterStyles();
            applyFilter();
        });
        filterViews.add(chip);
        parent.addView(chip);
    }

    private void updateFilterStyles() {
        for (TextView tv : filterViews) {
            Ui.styleChip(tv, filter.equals(tv.getTag()), this);
        }
    }

    private boolean isEnabledSetting(String cls, boolean manifestEnabled) {
        try {
            int st = pm.getComponentEnabledSetting(new ComponentName(pkg, cls));
            if (st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return true;
            if (st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    || st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                    || st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED) {
                return false;
            }
        } catch (Throwable ignored) {
        }
        return manifestEnabled;
    }

    private void loadComponents() {
        if (loading) return;
        loading = true;
        status.setClickable(false);
        status.setText("正在读取组件列表…");
        exec.execute(() -> {
            List<CompItem> loaded = new ArrayList<>();
            String err = null;
            try {
                PackageInfo pi = pm.getPackageInfo(pkg,
                        PackageManager.GET_ACTIVITIES
                                | PackageManager.GET_SERVICES
                                | PackageManager.GET_RECEIVERS
                                | PackageManager.GET_PROVIDERS
                                | PackageManager.MATCH_DISABLED_COMPONENTS);

                if (pi.services != null) {
                    for (ServiceInfo si : pi.services) {
                        loaded.add(make("Service", si.name, si.exported, si.enabled, null));
                    }
                }
                if (pi.receivers != null) {
                    for (ActivityInfo ri : pi.receivers) {
                        loaded.add(make("Receiver", ri.name, ri.exported, ri.enabled, null));
                    }
                }
                if (pi.providers != null) {
                    for (ProviderInfo p : pi.providers) {
                        String extra = p.authority == null ? null : ("authority: " + p.authority);
                        loaded.add(make("Provider", p.name, p.exported, p.enabled, extra));
                    }
                }
                if (pi.activities != null) {
                    for (ActivityInfo ai : pi.activities) {
                        loaded.add(make("Activity", ai.name, ai.exported, ai.enabled, null));
                    }
                }
                Collections.sort(loaded, (a, b) -> {
                    int ta = typeOrder(a.type);
                    int tb = typeOrder(b.type);
                    if (ta != tb) return Integer.compare(ta, tb);
                    return a.cls.compareToIgnoreCase(b.cls);
                });
            } catch (Throwable t) {
                err = t.toString();
            }
            final List<CompItem> result = loaded;
            final String error = err;
            main.post(() -> {
                loading = false;
                status.setClickable(true);
                if (isFinishing() || isDestroyed()) return;
                if (error != null) {
                    status.setText("读取失败 · 点此重试");
                    toast("读取失败：" + error);
                    return;
                }
                all.clear();
                all.addAll(result);
                int disabled = 0;
                for (CompItem c : all) if (!c.enabled) disabled++;
                status.setText(all.size() + " 个组件 · 已停用 " + disabled + " · 点此刷新");
                updateFilterStyles();
                applyFilter();
            });
        });
    }

    private CompItem make(String type, String cls, boolean exported, boolean manifestEnabled,
                          String extra) {
        CompItem c = new CompItem();
        c.type = type;
        c.cls = cls;
        c.exported = exported;
        c.extra = extra;
        c.enabled = isEnabledSetting(cls, manifestEnabled);
        return c;
    }

    private static int typeOrder(String type) {
        if ("Service".equals(type)) return 0;
        if ("Receiver".equals(type)) return 1;
        if ("Provider".equals(type)) return 2;
        return 3;
    }

    private void applyFilter() {
        if (adapter == null) return;
        String q = searchBox == null ? "" : searchBox.edit.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (CompItem c : all) {
            boolean match = "all".equals(filter) || filter.equalsIgnoreCase(c.type);
            if (match && !q.isEmpty()) {
                match = c.cls.toLowerCase(Locale.ROOT).contains(q)
                        || (c.extra != null && c.extra.toLowerCase(Locale.ROOT).contains(q));
            }
            if (match) shown.add(c);
        }
        adapter.notifyDataSetChanged();
        if (emptyView != null) {
            emptyView.setText(all.isEmpty() ? "正在读取组件…" : "没有匹配的组件");
        }
    }

    private String keyOf(CompItem c) {
        return c.type + "|" + c.cls;
    }

    private boolean isCriticalPackage() {
        return "com.android.systemui".equals(pkg)
                || "com.android.settings".equals(pkg)
                || "com.miui.home".equals(pkg)
                || "com.android.phone".equals(pkg)
                || "com.android.providers.settings".equals(pkg)
                || "com.android.permissioncontroller".equals(pkg)
                || "com.miui.securitycenter".equals(pkg)
                || "com.lbe.security.miui".equals(pkg);
    }

    private void requestToggle(CompItem c, boolean enable) {
        if (busyKeys.contains(keyOf(c))) {
            adapter.notifyDataSetChanged();
            return;
        }
        if ("android".equals(pkg)) {
            toast("Android 框架组件不允许在此停用");
            adapter.notifyDataSetChanged();
            return;
        }
        if (!enable && isCriticalPackage()) {
            new AlertDialog.Builder(this)
                    .setTitle("停用核心系统组件？")
                    .setMessage("当前应用属于核心系统应用，停用错误组件可能导致桌面或系统界面异常。\n\n" + c.cls)
                    .setPositiveButton("仍然停用", (d, w) -> doToggle(c, false))
                    .setNegativeButton("取消", (d, w) -> adapter.notifyDataSetChanged())
                    .setOnCancelListener(d -> adapter.notifyDataSetChanged())
                    .show();
            return;
        }
        doToggle(c, enable);
    }

    private void doToggle(CompItem c, boolean enable) {
        final String key = keyOf(c);
        if (busyKeys.contains(key)) return;
        busyKeys.add(key);
        adapter.notifyDataSetChanged();
        final String comp = pkg + "/" + c.cls;
        final String cmd = (enable ? "pm enable --user 0 " : "pm disable --user 0 ")
                + RootShell.q(comp);
        exec.execute(() -> {
            RootShell.Result r = RootShell.run(cmd);
            main.post(() -> {
                busyKeys.remove(key);
                if (isFinishing() || isDestroyed()) return;
                if (r.errorish()) {
                    toast("操作失败：" + r.summary());
                } else {
                    c.enabled = enable;
                    toast((enable ? "已启用：" : "已停用：") + shortName(c.cls));
                }
                adapter.notifyDataSetChanged();
            });
        });
    }

    private String shortName(String cls) {
        int i = cls.lastIndexOf('.');
        return i >= 0 && i + 1 < cls.length() ? cls.substring(i + 1) : cls;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void bindTypeBadge(LinearLayout container, CompItem c) {
        if ("Service".equals(c.type)) {
            container.addView(Ui.badge(this, c.type, 0xFF1D4ED8, 0xFFDBEAFE));
        } else if ("Receiver".equals(c.type)) {
            container.addView(Ui.badge(this, c.type, 0xFFC2410C, 0xFFFFEDD5));
        } else if ("Provider".equals(c.type)) {
            container.addView(Ui.badge(this, c.type, 0xFF7E22CE, 0xFFF3E8FF));
        } else {
            container.addView(Ui.badge(this, c.type, 0xFF475569, 0xFFF1F5F9));
        }
        if (c.exported) {
            container.addView(Ui.badge(this, "导出", 0xFFB45309, 0xFFFEF3C7));
        } else {
            container.addView(Ui.badge(this, "内部", 0xFF64748B, 0xFFF1F5F9));
        }
        if (!c.enabled) {
            container.addView(Ui.badge(this, "已停用", 0xFFB91C1C, 0xFFFEE2E2));
        }
    }

    private static class Holder {
        TextView name;
        TextView full;
        LinearLayout badges;
        TextView extra;
        TextView state;
        Switch sw;
    }

    private class CompAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        private View buildRow() {
            LinearLayout card = new LinearLayout(ComponentActivity.this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(12), dp(10), dp(10), dp(10));
            card.setBackground(Ui.roundBg(Color.WHITE, 14, ComponentActivity.this));
            card.setElevation(dp(1));

            LinearLayout mid = new LinearLayout(ComponentActivity.this);
            mid.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            card.addView(mid, midLp);

            TextView name = new TextView(ComponentActivity.this);
            name.setTextSize(14);
            name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            name.setTextColor(Ui.TEXT_PRIMARY);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);

            TextView full = new TextView(ComponentActivity.this);
            full.setTextSize(10.5f);
            full.setTextColor(Ui.TEXT_SECONDARY);
            full.setMaxLines(2);
            full.setEllipsize(TextUtils.TruncateAt.END);

            LinearLayout badges = new LinearLayout(ComponentActivity.this);
            badges.setOrientation(LinearLayout.HORIZONTAL);
            badges.setPadding(0, dp(5), 0, 0);

            TextView extra = new TextView(ComponentActivity.this);
            extra.setTextSize(10.5f);
            extra.setTextColor(Ui.TEXT_SECONDARY);
            extra.setPadding(0, dp(4), 0, 0);
            extra.setSingleLine(true);
            extra.setEllipsize(TextUtils.TruncateAt.END);
            extra.setVisibility(View.GONE);

            mid.addView(name);
            mid.addView(full);
            mid.addView(badges);
            mid.addView(extra);

            LinearLayout right = new LinearLayout(ComponentActivity.this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rightLp.leftMargin = dp(8);
            card.addView(right, rightLp);

            Switch sw = new Switch(ComponentActivity.this);
            sw.setText("");
            sw.setPadding(0, 0, 0, 0);
            right.addView(sw, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView state = new TextView(ComponentActivity.this);
            state.setTextSize(10.5f);
            state.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            state.setPadding(0, dp(1), 0, 0);
            right.addView(state);

            Holder h = new Holder();
            h.name = name;
            h.full = full;
            h.badges = badges;
            h.extra = extra;
            h.state = state;
            h.sw = sw;
            card.setTag(h);
            return card;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            if (convertView == null) {
                convertView = buildRow();
                h = (Holder) convertView.getTag();
            } else {
                h = (Holder) convertView.getTag();
            }
            final CompItem c = shown.get(position);
            h.name.setText(shortName(c.cls));
            h.full.setText(c.cls);
            h.badges.removeAllViews();
            bindTypeBadge(h.badges, c);
            if (c.extra != null && !c.extra.isEmpty()) {
                h.extra.setText(c.extra);
                h.extra.setVisibility(View.VISIBLE);
            } else {
                h.extra.setVisibility(View.GONE);
            }

            final boolean busy = busyKeys.contains(keyOf(c));
            final boolean framework = "android".equals(pkg);
            h.sw.setOnCheckedChangeListener(null);
            h.sw.setChecked(c.enabled);
            h.sw.setEnabled(!busy && !framework);
            h.sw.setAlpha((busy || framework) ? 0.45f : 1f);
            if (framework) {
                h.state.setText("框架保护");
                h.state.setTextColor(Ui.TEXT_SECONDARY);
            } else if (c.enabled) {
                h.state.setText("已启用");
                h.state.setTextColor(0xFF15803D);
            } else {
                h.state.setText("已停用");
                h.state.setTextColor(0xFFB91C1C);
            }
            h.state.setAlpha((busy || framework) ? 0.5f : 1f);
            h.sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!busyKeys.contains(keyOf(c))) {
                    requestToggle(c, isChecked);
                } else {
                    adapter.notifyDataSetChanged();
                }
            });
            return convertView;
        }
    }
}