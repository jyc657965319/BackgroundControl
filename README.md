# 后台管控（BackgroundControl）

一个免 Xposed 的 Root 应用管理工具，用于管理 MIUI / HyperOS 上所有应用（包括系统应用）的自启动、后台运行和组件开关。v1.1 优化了界面与文字说明。

![主界面](screenshots/main.png)

![组件管理](screenshots/components.png)

## 功能

- **应用列表**：显示全部应用（系统应用 / 用户应用），支持名称、包名搜索与一键清空搜索；「全部 / 系统 / 用户 / 运行中」筛选
- **状态卡片**：每个应用显示身份、运行状态与开关状态标签（`系统` / `用户`、`运行中`、`自启已禁`、`后台受限`）
- **自启动开关**：切换 MIUI AppOps `10008`（`allow` / `ignore`），界面显示 `已允许` / `已禁止`
- **后台运行开关**：切换 Android AppOps `RUN_ANY_IN_BACKGROUND`、`RUN_IN_BACKGROUND`（`ignore` / `allow`），界面显示 `已限制` / `未限制`，限制时同时执行 `am force-stop`
- **强停**：立即执行 `am force-stop <包名>`
- **组件管理**：列出单个应用的 Service / Receiver / Provider / Activity，支持类型筛选、搜索和逐项停用 / 启用（`pm disable --user 0` / `pm enable --user 0`）；用颜色区分组件类型、导出状态和停用状态
- **防误操作**：对 `com.android.systemui`、设置、桌面、手机管家等核心应用停用组件前会二次确认；Android 框架包 `android` 的组件禁止在此停用
- 纯 Android Framework API，无第三方依赖；不联网、不收集数据

## 权限说明

- 需要 Root（Aster / KernelSU / APatch / Magisk 均可）
- **Aster 授权步骤**：打开 Aster → 底部「超级用户」→ 右上角「选择应用」图标 → 勾选「后台管控」→ 点击「授予 Root」→ 确定
- 应用启动并拿到 Root 后，会自动把自身的 MIUI「获取应用列表」权限（MIUIOP `10022`）设为 allow，否则 MIUI 会让 `getInstalledApplications()` 返回空列表
- 声明 `QUERY_ALL_PACKAGES` 以列出全部应用

## 系统应用说明

MIUI 的 `AutoStartManagerService` / `ProcessManagerService` 对 `FLAG_SYSTEM` 应用基本豁免，所以系统应用的「自启动 / 后台运行」开关可能不生效；这时请在列表点「组件」，停用不需要的导出 Service / Receiver / Provider（例如 HTML 查看器里的云控服务、Provider、开机广播）。所有停用操作随时可在同一页面重新开启。

## 编译

```powershell
# JDK 17 + Android SDK platform 33 + build-tools android-14
.\build.ps1
```

输出：`BackgroundControl-v1.1.apk`（v2 + v3 签名，minSdk 26，targetSdk 33）

## 执行的主要命令

```sh
# 状态读取
cmd appops query-op --user 0 10008 ignore
cmd appops query-op --user 0 RUN_ANY_IN_BACKGROUND ignore
cmd appops query-op --user 0 RUN_IN_BACKGROUND ignore
ps -A -o NAME

# 自启动
cmd appops set --user 0 '<pkg>' 10008 allow|ignore

# 后台限制
cmd appops set --user 0 '<pkg>' RUN_ANY_IN_BACKGROUND allow|ignore
cmd appops set --user 0 '<pkg>' RUN_IN_BACKGROUND allow|ignore
am force-stop '<pkg>'

# 组件
pm disable --user 0 '<pkg>/<component>'
pm enable --user 0 '<pkg>/<component>'
```

## 发布文件

- 源码：`src/`、`res/`、`AndroidManifest.xml`
- 构建脚本：`build.ps1`
- 安装包：`BackgroundControl-v1.1.apk`
- 说明：`README.md`
- 截图：`screenshots/main.png`、`screenshots/components.png`