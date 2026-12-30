# 净屏守护（JingPing Guard）

给长辈手机用的开源反广告 / 防垃圾软件守护。免 root，不依赖 Google Play 服务，没有服务器，没有第三方 SDK。

JingPing Guard is an open-source, local-first Android ad and junk-app guard for elderly family phones. It uses a DNS-only VPN and an accessibility service. No root, no account, no remote server, no analytics.

- 包名：`com.jingping.guard`
- 最低 Android：6.0（API 23）
- 目标 Android：14（targetSdk 34）
- 当前版本：`1.0.1`
- 许可证：MIT（代码）；内置规则来源及许可见 [NOTICE.md](NOTICE.md)

> 这是一个家庭场景的轻量守护工具，不是杀毒软件，也不是广告拦截的万能方案。使用前请阅读文末“已知限制”。

## 介绍视频

[![B站：净屏守护｜给长辈手机做一层清爽守护](docs/screenshots/cover.png)](https://www.bilibili.com/video/BV1XR2TzrEMU)

B站介绍视频：[净屏守护：给长辈手机做一层清爽守护](https://www.bilibili.com/video/BV1XR2TzrEMU)

16:9 / 1080p / 约 71 秒，字幕内嵌。画面中的 `XXX清理 / XXX小说 / XXX视频` 是自建测试应用，自检域名已做打码；旁白由本地 GPT-SoVITS 模型合成（AI 配音）。

## 截图

以下截图来自 Android 12 模拟器，扫描列表里的 `XXX清理 / XXX小说 / XXX视频` 是自建的演示测试应用，不是真实软件；自检域名做了打码处理。

<p align="center">
  <img src="docs/screenshots/home.png" width="260" alt="首页保护中">
  <img src="docs/screenshots/scan-demo.png" width="260" alt="可疑应用扫描">
  <img src="docs/screenshots/selftest.png" width="260" alt="广告过滤自检">
</p>

## 它是怎么工作的

- **本地 DNS 广告过滤**：通过 Android `VpnService` 建立一个只接管 DNS 查询的本地 VPN。命中广告/追踪域名的查询在本机返回黑洞，未命中的域名转发给当前网络的 DNS；不经过远程服务器。
- **无障碍防护**：高风险应用进入前台时自动退回桌面；检测系统安装确认界面时可自动取消；广告页 Activity 自动返回；批量清理时自动确认系统卸载弹窗。
- **垃圾软件扫描**：只扫描非系统应用；系统标志、系统分区、系统 UID 和厂商包名前缀都会跳过，MIUI 等厂商预装管家/清理器不会被列出。名称关键词是主线索，权限、安装来源、安装时间、桌面入口只作为佐证；**不会仅凭“权限多”把正常应用列为可疑**。不会自动卸载，只生成建议列表，由家人勾选确认。
- **后台自检**：广告过滤以前台服务运行；无障碍被系统关闭时会显示高优先级提醒。普通应用不能自己重新打开无障碍，这一步仍需要用户确认。
- **家长锁**：4 位本地 PIN，防止长辈误关保护。

## 安装与首次设置

1. 从 [GitHub Releases](https://github.com/mcfishingroad/jingping-guard/releases/latest) 下载并安装 APK（或自行构建）。
2. 打开应用，按引导完成 VPN 授权、无障碍授权和电池优化。
3. Android 13 及以上如果无障碍开关是灰的，需要在“应用信息 → 右上角菜单 → 允许受限设置”里放行。
4. 回到首页，确认显示“保护中”。建议重启一次手机后再确认。

更详细的使用说明和限制见下文。

## 已知限制（请务必阅读）

- **不能拦截所有广告**：DNS 过滤只处理域名解析；视频贴片、信息流原生广告、共用内容域名的广告、应用商店内的图片推广、加密 DNS（DoH/DoT/私人 DNS）、应用硬编码 DNS 都不一定能处理。
- **安装拦截依赖系统界面**：不同品牌可能使用不同的安装器界面，系统升级也可能改变界面文本。为了降低无障碍事件丢失的风险，安装确认有轮询兜底，但仍建议在自己手机品牌上验证。
- **开启安装拦截时，所有第三方 APK 安装确认都会取消**（本应用自身更新除外），这是有意的保护策略；需要安装正常应用时，暂时在设置里关闭“拦截可疑应用安装”，或用“放行”处理被误判的应用。
- **不会静默卸载**：普通应用不能绕过系统卸载确认。本应用可以自动点“确定”，但卸载仍由系统执行。
- **无障碍失效不能全自动恢复**：Android 会在“强行停止”应用后关闭无障碍，普通应用无法自己重新打开。需要家人手动开启；应用会提示并给出一键跳转。
- **扫描是保守的本地启发式**：不是病毒查杀，不读取 APK 代码做特征码扫描，也不连接云端。它会跳过系统/厂商预装应用，权限本身也不会直接成为可疑理由；但名称、权限、来源等信号仍可能误报/漏报，请用“不是垃圾，放行”纠正。
- **不同系统/品牌需要复测**：主要开发与测试环境是 MuMu 模拟器 Android 12；Android 13/14 的受限设置、各品牌自启动与安装器界面尚未在真机上完整验证。
- **没有 Device Owner / root 模式**：不会进行静默安装、静默卸载或系统级拦截。

## 隐私

本应用不设账号、不设服务器，不收集或上传个人信息，不接入广告、统计或崩溃上报 SDK。

- 广告过滤只处理 DNS 包，不保存查询历史；
- 垃圾扫描读取应用名称、包名、权限、安装来源等本机信息，不读取短信、通讯录、通话记录内容；
- 无障碍只读取有限的窗口按钮文本，不记录输入内容或屏幕文本；
- 家长锁只保存加盐哈希。

完整说明见 [docs/PRIVACY.md](docs/PRIVACY.md)。

## 构建

环境要求：

- JDK 17 或更新版本
- Android SDK Platform `android-34`
- Android SDK Build-Tools `34.0.0`（`aapt2`、`d8`、`zipalign`、`apksigner`）
- Windows PowerShell 5.1 或 PowerShell 7

仓库**不包含签名密钥**。设置自己的 keystore 环境变量后构建：

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-17'
$env:ANDROID_HOME = 'C:\path\to\android-sdk'
$env:JP_KEYSTORE = 'C:\secure\my-release.jks'
$env:JP_KEY_ALIAS = 'my-alias'
$env:JP_STORE_PASS = 'your-keystore-password'
$env:JP_KEY_PASS = 'your-key-password'
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

输出：

- `dist/JingPingGuard-v1.0.1.apk`
- `dist/JingPingGuard-latest.apk`

请妥善保管签名密钥：丢失后不能覆盖升级，也不要把 `keystore/`、`*.jks` 或密码提交到仓库。

本仓库中的 Release APK 由维护者自己的签名密钥签名；仓库不包含任何签名密钥。当前 v1.0.1 的签名证书 SHA-256 为 `5a3edbd64471f18e92f6f2871d0938c24a4fe871274b7255c9fbdf7c0787854b`。

## 测试

单元测试覆盖 DNS 报文解析、拦截规则匹配、广告 Activity 类名判断，以及系统/厂商预装应用保护规则，共 97 项断言（`DnsPacketTest` 77 项 + `SystemAppPolicyTest` 20 项）：

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-17'
$env:ANDROID_HOME = 'C:\path\to\android-sdk'
$cp = "build\classes;$env:ANDROID_HOME\platforms\android-34\android.jar"
& "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -cp $cp -d test\classes test\DnsPacketTest.java test\SystemAppPolicyTest.java
& "$env:JAVA_HOME\bin\java.exe" -cp "test\classes;$cp" com.jingping.guard.DnsPacketTest
& "$env:JAVA_HOME\bin\java.exe" -cp "test\classes;$cp" com.jingping.guard.SystemAppPolicyTest
```

设备测试使用过自建的可疑应用夹具（未随公开仓库发布），覆盖 DNS 自检、安装确认取消、自动退出、广告页关闭、批量清理自动确认、家长锁、开机自启和无障碍失效提醒。测试范围和未覆盖项见 [docs/TESTING.md](docs/TESTING.md)。

## 项目结构

```text
app/src/main/
  AndroidManifest.xml
  java/com/jingping/guard/
    AdBlockVpnService.java      本地 DNS VPN 服务
    BlockList.java              规则加载与后缀匹配
    DnsPacket.java              IPv4/UDP/DNS 解析与构造
    GuardAccessibilityService.java  前台退出、安装取消、弹窗关闭、自动确认、悬浮提示
    AppScanner.java             启发式垃圾应用扫描
    SystemAppPolicy.java        系统/厂商预装应用保护规则
    JunkAdapter.java           清理列表适配器
    BootReceiver / PackageEventReceiver / GuardJobService
    Notifier / GuardApp / OemHelper / Ui
    Prefs / PinUtils / MainActivity / SetupActivity / CleanActivity / SettingsActivity
  res/layout, res/drawable, res/values, res/xml...
  assets/blocklist.txt, assets/allowlist.txt
tools/
  build-blocklist.js
  make-icons.ps1
test/
  DnsPacketTest.java
  SystemAppPolicyTest.java
docs/
  PRIVACY.md
  TESTING.md
build.ps1
```

## 许可证

- 本项目代码以 [MIT License](LICENSE) 发布。
- 广告规则来自 AdAway、neoHosts、Peter Lowe's List 以及本项目人工整理；来源、修改说明和各自许可见 [NOTICE.md](NOTICE.md)。

## 免责声明

本项目是按家庭使用场景开发的开源工具，不提供安全审计、合规或企业级保障。请只在你有权管理的设备上使用；不要用它做违反当地法律或平台规则的事情。应用商店或第三方应用界面存在品牌和平台差异，任何自动操作都应在目标设备上自行验证。
