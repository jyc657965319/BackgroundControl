package com.jyc.appcontrol;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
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

/** 后台管控主界面：应用自启动、后台限制与组件管理入口。 */
public class MainActivity extends Activity {

    static final class AppEntry {
        String label;
        String pkg;
        Drawable icon;
        boolean system;
        boolean running;
        boolean autoOn;
        boolean bgRestricted;
    }

    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<AppEntry> all = new ArrayList<>();
    private final List<AppEntry> shown = new ArrayList<>();
    private final Set<String> busyPkgs = new HashSet<>();

    private AppAdapter adapter;
    private Ui.SearchBox searchBox;
    private TextView status;
    private TextView rootBadge;
    private TextView emptyView;
    private ListView listView;
    private final List<TextView> filterViews = new ArrayList<>();
    private String filter = "all";
    private boolean loading = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG_HEADER);
        getWindow().setNavigationBarColor(Color.WHITE);
        setContentView(buildUi());
        checkRootAndLoad();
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
        header.setPadding(dp(18), dp(15), dp(18), dp(14));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("后台管控");
        title.setTextSize(24);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(Color.WHITE);
        titleRow.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        rootBadge = Ui.headerPill(this, "检查 Root");
        titleRow.addView(rootBadge);
        header.addView(titleRow);

        TextView subtitle = new TextView(this);
        subtitle.setText("应用自启 · 后台限制 · 组件管理");
        subtitle.setTextSize(12);
        subtitle.setTextColor(0xFF94A3B8);
        subtitle.setPadding(0, dp(3), 0, 0);
        header.addView(subtitle);

        status = new TextView(this);
        status.setText("正在检查 Root 权限…");
        status.setTextSize(11.5f);
        status.setTextColor(0xFFCBD5E1);
        status.setPadding(0, dp(9), 0, 0);
        status.setOnClickListener(v -> {
            if (!loading) checkRootAndLoad();
        });
        header.addView(status);

        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 搜索框（带清除按钮）
        searchBox = Ui.searchBox(this, "搜索应用名称或包名");
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.setMargins(dp(12), dp(12), dp(12), 0);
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
                "提示：普通应用可直接用下方开关控制；系统应用受 MIUI 白名单保护，开关可能不生效，建议点「组件」停用不需要的 Service / Receiver / Provider。");
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tipLp.setMargins(dp(12), dp(10), dp(12), dp(2));
        root.addView(tip, tipLp);

        // 筛选条
        LinearLayout filterBar = new LinearLayout(this);
        filterBar.setOrientation(LinearLayout.HORIZONTAL);
        filterBar.setPadding(dp(12), dp(8), dp(12), dp(4));
        addFilterChip(filterBar, "all", "全部");
        addFilterChip(filterBar, "system", "系统");
        addFilterChip(filterBar, "user", "用户");
        addFilterChip(filterBar, "running", "运行中");
        root.addView(filterBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 列表 + 空状态
        FrameLayout listWrap = new FrameLayout(this);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(listWrap, wrapLp);

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(dp(8));
        listView.setPadding(dp(10), dp(4), dp(10), dp(10));
        listView.setClipToPadding(false);
        listView.setBackgroundColor(Ui.BG_PAGE);
        listView.setVerticalScrollBarEnabled(false);
        adapter = new AppAdapter();
        listView.setAdapter(adapter);
        listWrap.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyView = new TextView(this);
        emptyView.setText("没有匹配的应用");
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
        lp.rightMargin = dp(8);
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

    private void setRootBadge(int state) {
        if (state == 1) {
            rootBadge.setText("Root 已就绪");
            rootBadge.setTextColor(0xFF86EFAC);
            rootBadge.setBackground(Ui.roundBg(0x2622C55E, 8, this));
        } else if (state == 2) {
            rootBadge.setText("未授权 Root");
            rootBadge.setTextColor(0xFFFCA5A5);
            rootBadge.setBackground(Ui.roundBg(0x26EF4444, 8, this));
        } else {
            rootBadge.setText("检查 Root");
            rootBadge.setTextColor(0xFFCBD5E1);
            rootBadge.setBackground(Ui.roundBg(0x26FFFFFF, 8, this));
        }
    }

    private void applyFilter() {
        if (adapter == null) return;
        String q = searchBox == null ? "" : searchBox.edit.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (AppEntry e : all) {
            boolean match;
            switch (filter) {
                case "system":
                    match = e.system;
                    break;
                case "user":
                    match = !e.system;
                    break;
                case "running":
                    match = e.running;
                    break;
                default:
                    match = true;
            }
            if (match && !q.isEmpty()) {
                match = e.label.toLowerCase(Locale.ROOT).contains(q)
                        || e.pkg.toLowerCase(Locale.ROOT).contains(q);
            }
            if (match) shown.add(e);
        }
        adapter.notifyDataSetChanged();
        if (emptyView != null) {
            emptyView.setText(all.isEmpty() ? "正在加载应用列表…" : "没有匹配的应用");
        }
    }

    private void checkRootAndLoad() {
        if (loading) return;
        loading = true;
        status.setClickable(false);
        setRootBadge(0);
        status.setText("正在检查 Root 权限…");
        exec.execute(() -> {
            RootShell.Result r = RootShell.run("id");
            final boolean ok = r.ok() && r.out.contains("uid=0");
            if (ok) {
                // MIUI 默认拦截第三方应用读取应用列表（MIUIOP 10022），拿到 Root 后给自己放行
                RootShell.run("cmd appops set --user 0 "
                        + RootShell.q(getPackageName()) + " 10022 allow");
            }
            main.post(() -> {
                loading = false;
                status.setClickable(true);
                if (isFinishing() || isDestroyed()) return;
                if (!ok) {
                    setRootBadge(2);
                    status.setText("未授权 Root · 点此重新检查");
                    showRootHelpDialog();
                } else {
                    setRootBadge(1);
                    loadApps();
                }
            });
        });
    }

    private void showRootHelpDialog() {
        new AlertDialog.Builder(this)
                .setTitle("需要 Root 权限")
                .setMessage("「后台管控」需要 Root 权限来读取并修改应用策略。\n\nAster 授权步骤：底部「超级用户」→ 右上角「选择应用」→ 勾选「后台管控」→ 点击「授予 Root」→ 确定。\n\n完成后回到本页，点顶部状态文字重试。")
                .setPositiveButton("打开 Aster", (d, w) -> {
                    Intent i = getPackageManager().getLaunchIntentForPackage("me.yuki.aster");
                    if (i != null) {
                        startActivity(i);
                    } else {
                        toast("未找到 Aster，请在你的 Root 管理器中授权");
                    }
                })
                .setNegativeButton("稍后", null)
                .show();
    }

    private void loadApps() {
        if (loading) return;
        loading = true;
        status.setClickable(false);
        status.setText("正在读取应用列表…");

        exec.execute(() -> {
            List<AppEntry> loaded = new ArrayList<>();
            int runningCount = 0;
            String err = null;
            try {
                PackageManager pm = getPackageManager();

                String script = "echo '#AUTO_I'; cmd appops query-op --user 0 10008 ignore; "
                        + "echo '#AUTO_A'; cmd appops query-op --user 0 10008 allow; "
                        + "echo '#BG_I'; cmd appops query-op --user 0 RUN_ANY_IN_BACKGROUND ignore; "
                        + "echo '#BG2_I'; cmd appops query-op --user 0 RUN_IN_BACKGROUND ignore; "
                        + "echo '#PS'; ps -A -o NAME 2>/dev/null";
                RootShell.Result r = RootShell.run(script);
                Set<String> autoIgnore = new HashSet<>();
                Set<String> bgIgnore = new HashSet<>();
                Set<String> running = new HashSet<>();
                String section = "";
                for (String line : r.out.split("\n")) {
                    line = line.trim();
                    if (line.startsWith("#")) {
                        section = line;
                        continue;
                    }
                    if (line.isEmpty()) continue;
                    if ("#PS".equals(section)) {
                        if ("NAME".equals(line)) continue;
                        int c = line.indexOf(':');
                        running.add(c > 0 ? line.substring(0, c) : line);
                    } else if (line.matches("[A-Za-z0-9_.]+")) {
                        if ("#AUTO_I".equals(section)) {
                            autoIgnore.add(line);
                        } else if ("#BG_I".equals(section) || "#BG2_I".equals(section)) {
                            bgIgnore.add(line);
                        }
                    }
                }

                String self = getPackageName();
                List<ApplicationInfo> apps = pm.getInstalledApplications(0);
                for (ApplicationInfo ai : apps) {
                    if (self.equals(ai.packageName)) continue;
                    AppEntry e = new AppEntry();
                    e.pkg = ai.packageName;
                    try {
                        e.label = String.valueOf(ai.loadLabel(pm));
                    } catch (Throwable t) {
                        e.label = e.pkg;
                    }
                    try {
                        e.icon = ai.loadIcon(pm);
                    } catch (Throwable t) {
                        e.icon = null;
                    }
                    e.system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                            || (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
                    e.running = running.contains(e.pkg);
                    e.autoOn = !autoIgnore.contains(e.pkg);
                    e.bgRestricted = bgIgnore.contains(e.pkg);
                    if (e.running) runningCount++;
                    loaded.add(e);
                }
                Collections.sort(loaded, (a, b) -> {
                    if (a.system != b.system) return a.system ? -1 : 1;
                    return a.label.compareToIgnoreCase(b.label);
                });
            } catch (Throwable t) {
                err = t.toString();
            }

            final List<AppEntry> result = loaded;
            final int rc = runningCount;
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
                if (all.isEmpty()) {
                    status.setText("读取到 0 个应用 · 可能被 MIUI 应用列表权限拦截 · 点此重试");
                    toast("未读取到应用列表，请检查 Root 与 MIUI 应用列表权限");
                } else {
                    status.setText(all.size() + " 个应用 · 运行中 " + rc + " · 点此刷新");
                }
                updateFilterStyles();
                applyFilter();
            });
        });
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void toggleAuto(AppEntry e, boolean allow) {
        if (busyPkgs.contains(e.pkg)) {
            adapter.notifyDataSetChanged();
            return;
        }
        busyPkgs.add(e.pkg);
        adapter.notifyDataSetChanged();
        exec.execute(() -> {
            RootShell.Result r = RootShell.run(
                    "cmd appops set --user 0 " + RootShell.q(e.pkg)
                            + " 10008 " + (allow ? "allow" : "ignore"));
            main.post(() -> {
                busyPkgs.remove(e.pkg);
                if (isFinishing() || isDestroyed()) return;
                if (r.errorish()) {
                    toast("设置失败：" + r.summary());
                } else {
                    e.autoOn = allow;
                    toast((allow ? "已允许自启动：" : "已禁止自启动：") + e.label);
                }
                adapter.notifyDataSetChanged();
            });
        });
    }

    private void toggleBg(AppEntry e, boolean restrict) {
        if (busyPkgs.contains(e.pkg)) {
            adapter.notifyDataSetChanged();
            return;
        }
        busyPkgs.add(e.pkg);
        adapter.notifyDataSetChanged();
        final String mode = restrict ? "ignore" : "allow";
        String cmd = "cmd appops set --user 0 " + RootShell.q(e.pkg)
                + " RUN_ANY_IN_BACKGROUND " + mode
                + "; cmd appops set --user 0 " + RootShell.q(e.pkg)
                + " RUN_IN_BACKGROUND " + mode;
        if (restrict) {
            cmd += "; am force-stop " + RootShell.q(e.pkg);
        }
        final String script = cmd;
        exec.execute(() -> {
            RootShell.Result r = RootShell.run(script);
            main.post(() -> {
                busyPkgs.remove(e.pkg);
                if (isFinishing() || isDestroyed()) return;
                if (r.errorish()) {
                    toast("设置失败：" + r.summary());
                } else {
                    e.bgRestricted = restrict;
                    if (restrict) e.running = false;
                    toast((restrict ? "已限制后台运行：" : "已允许后台运行：") + e.label);
                }
                adapter.notifyDataSetChanged();
            });
        });
    }

    private void forceStopApp(AppEntry e) {
        if (busyPkgs.contains(e.pkg)) return;
        busyPkgs.add(e.pkg);
        adapter.notifyDataSetChanged();
        exec.execute(() -> {
            RootShell.Result r = RootShell.run("am force-stop " + RootShell.q(e.pkg));
            main.post(() -> {
                busyPkgs.remove(e.pkg);
                if (isFinishing() || isDestroyed()) return;
                if (r.errorish()) {
                    toast("强制停止失败：" + r.summary());
                } else {
                    e.running = false;
                    toast("已强制停止：" + e.label);
                }
                adapter.notifyDataSetChanged();
            });
        });
    }

    private void bindBadges(LinearLayout container, AppEntry e) {
        container.removeAllViews();
        container.addView(Ui.badge(this, e.system ? "系统" : "用户",
                e.system ? 0xFF4338CA : 0xFF475569,
                e.system ? 0xFFEEF2FF : 0xFFF1F5F9));
        if (e.running) {
            container.addView(Ui.badge(this, "运行中", 0xFF15803D, 0xFFDCFCE7));
        }
        if (!e.autoOn) {
            container.addView(Ui.badge(this, "自启已禁", 0xFFC2410C, 0xFFFFEDD5));
        }
        if (e.bgRestricted) {
            container.addView(Ui.badge(this, "后台受限", 0xFF7E22CE, 0xFFF3E8FF));
        }
    }

    private static class Holder {
        ImageView icon;
        TextView name;
        TextView pkg;
        LinearLayout badges;
        LinearLayout autoCell;
        LinearLayout bgCell;
        TextView autoState;
        TextView bgState;
        TextView btnComp;
        TextView btnStop;
        Switch swAuto;
        Switch swBg;
    }

    private class AppAdapter extends BaseAdapter {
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
            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(10), dp(10), dp(10));
            card.setBackground(Ui.roundBg(Color.WHITE, 14, MainActivity.this));
            card.setElevation(dp(1));

            LinearLayout top = new LinearLayout(MainActivity.this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            ImageView icon = new ImageView(MainActivity.this);
            top.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));

            LinearLayout mid = new LinearLayout(MainActivity.this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(dp(12), 0, dp(6), 0);
            LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            top.addView(mid, midLp);

            TextView name = new TextView(MainActivity.this);
            name.setTextSize(15);
            name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            name.setTextColor(Ui.TEXT_PRIMARY);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);

            TextView pkg = new TextView(MainActivity.this);
            pkg.setTextSize(10.5f);
            pkg.setTextColor(Ui.TEXT_SECONDARY);
            pkg.setSingleLine(true);
            pkg.setEllipsize(TextUtils.TruncateAt.END);

            LinearLayout badges = new LinearLayout(MainActivity.this);
            badges.setOrientation(LinearLayout.HORIZONTAL);
            badges.setPadding(0, dp(4), 0, 0);

            mid.addView(name);
            mid.addView(pkg);
            mid.addView(badges);

            TextView btnComp = Ui.miniButton(MainActivity.this, "组件",
                    0xFF3730A3, 0xFFEEF2FF);
            TextView btnStop = Ui.miniButton(MainActivity.this, "强停",
                    0xFFB91C1C, 0xFFFEE2E2);
            top.addView(btnComp);
            top.addView(btnStop);
            card.addView(top);

            LinearLayout toggles = new LinearLayout(MainActivity.this);
            toggles.setOrientation(LinearLayout.HORIZONTAL);
            toggles.setGravity(Gravity.CENTER_VERTICAL);
            toggles.setPadding(dp(56), dp(9), dp(2), 0);

            Ui.ToggleCell autoCell = Ui.toggleCell(MainActivity.this, "自启动");
            Ui.ToggleCell bgCell = Ui.toggleCell(MainActivity.this, "后台运行");
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            alp.rightMargin = dp(7);
            toggles.addView(autoCell.root, alp);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            toggles.addView(bgCell.root, blp);
            card.addView(toggles);

            Holder h = new Holder();
            h.icon = icon;
            h.name = name;
            h.pkg = pkg;
            h.badges = badges;
            h.autoCell = autoCell.root;
            h.bgCell = bgCell.root;
            h.autoState = autoCell.state;
            h.bgState = bgCell.state;
            h.btnComp = btnComp;
            h.btnStop = btnStop;
            h.swAuto = autoCell.sw;
            h.swBg = bgCell.sw;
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
            final AppEntry e = shown.get(position);
            h.name.setText(e.label);
            h.pkg.setText(e.pkg);
            if (e.icon != null) {
                h.icon.setImageDrawable(e.icon);
            } else {
                h.icon.setImageResource(android.R.drawable.sym_def_app_icon);
            }
            bindBadges(h.badges, e);

            final boolean busy = busyPkgs.contains(e.pkg);
            h.swAuto.setOnCheckedChangeListener(null);
            h.swBg.setOnCheckedChangeListener(null);
            h.swAuto.setChecked(e.autoOn);
            h.swBg.setChecked(e.bgRestricted);
            h.swAuto.setEnabled(!busy);
            h.swBg.setEnabled(!busy);
            float alpha = busy ? 0.5f : 1f;
            h.autoCell.setAlpha(alpha);
            h.bgCell.setAlpha(alpha);

            h.autoState.setText(e.autoOn ? "已允许" : "已禁止");
            h.autoState.setTextColor(e.autoOn ? 0xFF15803D : 0xFFC2410C);
            h.bgState.setText(e.bgRestricted ? "已限制" : "未限制");
            h.bgState.setTextColor(e.bgRestricted ? 0xFFC2410C : 0xFF15803D);

            h.swAuto.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!busyPkgs.contains(e.pkg)) {
                    toggleAuto(e, isChecked);
                } else {
                    adapter.notifyDataSetChanged();
                }
            });
            h.swBg.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!busyPkgs.contains(e.pkg)) {
                    toggleBg(e, isChecked);
                } else {
                    adapter.notifyDataSetChanged();
                }
            });
            h.autoCell.setOnClickListener(v -> {
                if (!busyPkgs.contains(e.pkg)) {
                    h.swAuto.toggle();
                }
            });
            h.bgCell.setOnClickListener(v -> {
                if (!busyPkgs.contains(e.pkg)) {
                    h.swBg.toggle();
                }
            });

            h.btnComp.setEnabled(!busy);
            h.btnStop.setEnabled(!busy);
            h.btnComp.setAlpha(alpha);
            h.btnStop.setAlpha(alpha);
            h.btnComp.setOnClickListener(v -> {
                Intent i = new Intent(MainActivity.this, ComponentActivity.class);
                i.putExtra(ComponentActivity.EXTRA_PKG, e.pkg);
                i.putExtra(ComponentActivity.EXTRA_LABEL, e.label);
                startActivity(i);
            });
            h.btnStop.setOnClickListener(v -> forceStopApp(e));
            return convertView;
        }
    }
}