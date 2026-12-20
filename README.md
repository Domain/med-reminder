# 记得吃药 · med-reminder

[![Android](https://github.com/Domain/med-reminder/actions/workflows/android.yml/badge.svg)](https://github.com/Domain/med-reminder/actions/workflows/android.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-3DDC97.svg)](LICENSE)

一个解决「**我到底吃没吃药**」的原生 Android 用药提醒 App。

大多数闹钟式提醒的问题不是忘了吃，而是**提醒响过就结束了**：响的时候药不在身边，等回到家提醒已经消失，于是要么漏服，要么吃完又吃一次。这个 App 的核心是**未确认就持续打扰**——只有你点了「已吃了 / 推迟 / 跳过」它才停。

同时包含完整的药品管理、服药记录、库存与购药提醒。

**下载安装**：[Releases · 最新版本](https://github.com/Domain/med-reminder/releases/latest) — 手机浏览器打开，下载最新的 `med-reminder-v*.apk` 直接安装即可。CI 每次构建的包与 Release 附件同一签名，可以互相覆盖升级。

> 自建 Gitea 上游：`http://192.168.31.77:3333/Domain/med-reminder`。App 的自动更新优先从这里的 Release 取包，连不上（不在局域网）时回退 GitHub Releases；推送时两个远程都推即可。

> 仓库里还有一份纯前端的网页原型（根目录 `index.html`），用来在电脑上快速确认交互与视觉，不需要装 APK。

---

## 提醒机制（核心设计）

| 环节 | 实现 |
| --- | --- |
| 到点唤醒 | `AlarmManager.setAlarmClock()`，Doze / 省电模式下也能准时，通知栏显示闹钟图标 |
| 未确认反复提醒 | 未确认的剂次**自我续期**：默认 3 / 5 / 10 / 15 分钟（可调）循环提醒；超时 15 分钟加密到 3 分钟，超 1 小时加密到 2 分钟 |
| 锁屏也要看见 | 全屏 Intent 拉起 `NagActivity`：大字号药名 + 「已吃了」，无关闭按钮、点击外部无效 |
| 隐私模式 | 提醒只显示「该吃药了」：通知栏、锁屏全屏页、手环镜像里的药名、剂量、用法、备注全部隐藏，App 内照常显示 |
| 通知栏快捷操作 | 三个动作：已吃了 / 推迟 10 分钟 / 跳过，直接画进通知自定义布局，下拉栏里就能点（MIUI / HyperOS 会隐藏标准 addAction）。点通知正文还有快捷面板兜底 |
| 通知渠道 | 四个渠道均为「高」重要程度（静音只是不响铃不震动），避免被系统折进静默通知区而藏掉按钮；渠道 ID 带 v4，升级后会重建 |
| 划掉通知也没用 | 通知被滑掉、界面被杀掉，都只会在下个周期再响 |
| 补服窗口 | 默认 12 小时，超过转为「漏服」进入记录，仍可补记，不会无限骚扰到第二天 |
| 已吃药落库 | 立刻写入记录并扣减库存，随时可查、可撤销 |

## 功能

- **双主题界面**：星夜（深色）/ 晨光（浅色）/ 跟随系统，在「我的 → 外观主题」切换，设置随备份迁移；通知与锁屏提醒始终保持高对比深色，不受主题影响
- **今天**：完成度圆环与进度条、**上次服药时间**（直接回答「我吃没吃」）、待确认高亮卡、今日时间轴、按需用药一键记账
- **药品**：增删改；每天 / 每周指定星期 / 隔天 / 每 N 小时 / 按需 五种排程；疗程起止日期；库存与低库存阈值；效期；颜色标记；停用
- **记录**：月历 / 周历可切换（绿=全完成 / 黄=部分 / 红=有漏服）、近 7 天依从率大卡、连续达标天数、单条撤销与补记
- **购药**：按真实消耗速度计算「还能吃几天」，剩余 ≤5 天或效期 ≤30 天自动进清单，一键补货入库、复制购物清单；**开药记录**（见下）
- **开药周期**：记录每次去医院开药的时间（日期 / 医院 / 备注），首页显示「距上次开药 X 天」；可设最短间隔（默认 28 天），未到期显示「还需 N 天」，到期高亮提示并可选发一次通知。历史可回看、编辑、删除
- **我的**：外观主题、提醒强度、夜间免打扰、隐私模式（隐藏药名）、开药周期设置、权限自检（通知 / 精确闹钟 / 全屏 Intent / 后台保活）、检查更新与自动检查开关、小米手环设置指引、关于（作者 / 版本 / 源码 / 许可证）
- **数据备份**：一键导出备份文件（含药品、记录、开药记录、设置、主题），换机或重置后可完整恢复；旧数据解析失败时保留原始副本可导出

## 技术栈

- Kotlin，**不依赖 AndroidX 与 Compose**，纯 framework `View` 编程式构建界面（包体积小、启动快）
- 数据层：`SharedPreferences` + `org.json`，所有排程在本地计算
- 最低支持 Android 8.0（API 26），targetSdk 34

```
android/app/src/main/java/com/medreminder/app/
├── Store.kt            数据模型、排程展开、库存与统计
├── Alarms.kt           通知渠道、AlarmManager 精确闹钟、重复提醒链、广播接收器
├── MainActivity.kt     五个页签（今天 / 药品 / 记录 / 购药 / 我的）
├── MedEditActivity.kt  药品增改表单（排程、库存、效期）
├── NagActivity.kt      锁屏全屏提醒
└── Ui.kt               颜色、绘图辅助、圆环进度视图
```

## 设计规范

完整的视觉语言与组件规范见 [`design-system/`](design-system/)：

- [`DESIGN-SYSTEM.md`](design-system/DESIGN-SYSTEM.md) — 设计原则、色彩/字体/间距/圆角 token、组件库、状态语义、无障碍审计、代码映射
- [`index.html`](design-system/index.html) — 可视化风格指南（浏览器打开，含色板、字阶、组件预览）
- [`contrast.py`](design-system/contrast.py) — WCAG 2.1 对比度审计脚本，`python3 contrast.py` 运行

规范中的 token 全部从生产代码提取，`Ui.kt` 的 `C` object 是色彩的单一事实来源。新增界面请先读规范，再落代码。

## 自动更新

不接应用商店，App 自己盯 Release（**优先局域网 Gitea，不可达时回退 GitHub**）：

1. 启动 2.5 秒后静默查询更新，6 小时内只查一次（可在「我的 → 关于」关掉）。先请求 `http://192.168.31.77:3333/api/v1/repos/Domain/med-reminder/releases/latest`（4 秒超时），失败再请求 `https://api.github.com/repos/Domain/med-reminder/releases/latest`
2. 按版本号逐段比较（`1.10 > 1.9`，不是字典序），只有更新才弹窗，附 Release 说明与安装包大小
3. 点「立即更新」从 Release 附件下载，进度条实时显示百分比，下载到应用私有缓存
4. 下载完成后校验包名与版本号，再交给系统安装器覆盖安装

几个实现上的取舍：

- **网络只用 framework 的 `HttpURLConnection`**，不引 OkHttp/Retrofit，包体积不变
- **没引 AndroidX 的 FileProvider**，改用自实现的 `UpdateFileProvider`（只暴露缓存目录里的 `.apk`）把文件交给安装器
- **不做静默安装**，那需要 root 或系统签名；这里走标准 `ACTION_VIEW` + 系统安装器，用户点一下确认
- 首次安装更新会跳「安装未知应用」授权页，允许后返回再点一次即可
- Gitea 走局域网 HTTP，`AndroidManifest.xml` 已开启 `usesCleartextTraffic`；Gitea 返回的附件地址若指向别的 IP，会统一改写到配置的 Gitea 地址
- 未认证的 GitHub API 每小时限 60 次，超了会提示「访问太频繁」，不影响提醒功能

> 覆盖安装要求签名一致。本项目 Release 里的包统一用仓库内 `keystore/debug.jks` 签名，所以能一路覆盖升级、数据不丢。

## 数据与备份

数据存在应用私有目录（`SharedPreferences` 里一段 JSON），**卸载或清除数据会一并删除**，任何本地存储方案都一样。

- 备份：`我的 → 数据备份 → 导出到文件`，走系统文件选择器，可以存进下载目录或网盘
- 恢复：`我的 → 数据备份 → 从文件恢复`，会校验格式后整体覆盖，失败不会破坏现有数据
- 体积参考：单条记录约 172 B，每天 4 次的话一年约 245 KB，三年不到 1 MB
- 解析兜底：启动时若 JSON 异常，原始内容会被留存在 `data_broken` 里并可导出，**不会**像早期版本那样静默用演示数据覆盖

## 构建

需要 JDK 17 与 Android SDK（platform 34 + build-tools 34.0.0）。Gradle Wrapper 已随仓库提交，无需预装 Gradle。

```bash
git clone https://github.com/Domain/med-reminder.git
cd med-reminder/android
echo "sdk.dir=/path/to/Android/sdk" > local.properties
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

用 Android Studio 打开 `android/` 目录也可以直接构建。

## 用 CI 打包（推荐，不需要本地 Android 环境）

仓库带 Actions 工作流（`.github/workflows/android.yml`，GitHub 与 Gitea Actions 通用），push 到 `main`、提 PR 或手动触发都会自动编译：

1. 打开 Actions 页面（GitHub：`/actions`，Gitea：`/Domain/med-reminder/actions`）
2. 点进最新一次成功的 run
3. 页面底部 **Artifacts** → 下载 `med-reminder-debug-apk`（内含 `.apk`，安装前需解压）

打 tag 会自动发 Release 并附上 APK（tag 名建议与 `versionName` 一致）。GitHub 上用 `softprops/action-gh-release`，Gitea 上则直接调 Gitea API 创建 Release 并上传附件：

```bash
git tag -a v2.6 -m "记得吃药 v2.6" && git push origin v2.6 && git push gitea v2.6
```

> Gitea Actions 需要该实例已注册并在线一个标签为 `ubuntu-latest` 的 `act_runner`（默认标签即可）。
>
> Gitea CI 针对国内网络做了适配：JDK 17 优先用预装，否则从清华 TUNA 镜像下载（不再依赖 `actions/setup-java`）；Gradle 发行包改走腾讯镜像。若整体访问仍慢，可在仓库 `设置 → Actions → Secrets` 添加 `CI_PROXY`（如 `http://192.168.31.77:7890`，runner 在容器里时不能写 `127.0.0.1`），工作流会让 curl、Gradle、sdkmanager 都走代理。

> 产物是 debug 签名，证书固定为仓库内的 `android/keystore/debug.jks`（口令 `android`，**仅供调试**）。本地构建和 CI 共用这一份 key，所以任意两轮构建出来的包都能互相覆盖升级。该 key 与 1.0 / 1.1 版本同源（证书 SHA-256 `912f7cc6…a9945`），因此新包可直接覆盖安装旧版本、保留本地记录。上架应用商店请另外配置 release keystore 与 secrets。
>
> 历史包袱：1.2 / 1.3 两版用的是另一份 key（`da6baffc…`），与当前版本不兼容；装过这两版的话需要卸载一次。**签名身份一旦发布就不要再改**，否则每次都要用户卸载。

## 装上之后（小米 / MIUI 必做）

1. 允许通知，并授予「闹钟和提醒」权限（App 内「我的 → 权限自检」有一键跳转）
2. 应用详情 → 省电策略设为**无限制**，并打开**自启动**，否则 MIUI 会杀掉闹钟
3. 「我的 → 测试」里点「试一下」，确认锁屏能亮屏弹出提醒

### 关于小米手环

手环是 RTOS，装不了第三方 App。可行且稳的方式是**通知镜像**：小米运动健康 → 设备 → 通知与来电 → 应用通知 → 打开「记得吃药」。App 使用闹钟类高优先级通知，手环会震动并显示药名，看一眼后回手机点「已吃了」。

## 许可证

[MIT](LICENSE) © 2026 Domain

可以自由使用、修改、再发布（含商用），只需保留版权与许可声明，作者不承担任何责任。App 内「我的 → 关于」也能看到作者、许可证全文与仓库地址。

> 免责声明：本项目只做**服药提醒与记录**，不提供任何医疗建议，也不替代医嘱。剂量、频次与停药时机请以医生或药师的意见为准。

## 状态

- 功能完整、可编译出可安装的 debug APK
- 尚未在真机上做完整回归（开发环境没有连接设备与模拟器镜像），遇到闪退欢迎提 issue 并附日志
- 网页原型仅用于交互确认，数据存 `localStorage`，与 App 不互通
