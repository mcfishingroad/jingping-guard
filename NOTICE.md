# 第三方规则与许可说明

净屏守护自身代码以 MIT 许可发布，详见 [LICENSE](LICENSE)。

应用运行时不包含第三方 Java/Kotlin 库、广告 SDK、统计 SDK 或崩溃上报 SDK。启动图标为本项目 `tools/make-icons.ps1` 生成，自适应图标前景和界面矢量图为本项目绘制。

内置广告规则 `app/src/main/assets/blocklist.txt` 是以下来源的**合并、去重、规范化结果**（域名逐行去注释；剔除 localhost、裸 IP、无点域名及一批风险过高的宽泛根域名；加入人工整理域名）。合并脚本为 `tools/build-blocklist.js`。生成日期与数量见 `blocklist-summary.json`。

---

## 1. AdAway default blocklist

- 项目：AdAway
- 来源：<https://github.com/AdAway/adaway.github.io/>
- 原始地址：<https://raw.githubusercontent.com/AdAway/adaway.github.io/master/hosts.txt>
- 文件头声明的许可：**Creative Commons Attribution 3.0（CC BY 3.0）**
- 许可链接：<https://creativecommons.org/licenses/by/3.0/>
- 获取日期：2026-12-29
- 修改：提取 hosts 文件中的域名字段，合并、去重、排序；在最终 APK 资产中去掉注释行；再经过根域名过滤。

署名与版权归 AdAway 项目及其贡献者所有。

---

## 2. neoHosts basic

- 项目：neoHosts（Neko Dev Team & neoHosts Team）
- 来源：<https://github.com/neoFelhz/neohosts>
- 原始地址：<https://raw.githubusercontent.com/neoFelhz/neohosts/gh-pages/basic/hosts>
- 许可：**MIT License**
- 版权声明：Copyright (c), Neko Dev Team & neoHosts Team.
- 原始列表版本：`20200312022058`
- 获取日期：2026-12-29
- 修改：与上方列表相同的 host→域名、合并、去重与过滤流程。

MIT License（适用于 neoHosts 原始列表）：

```text
Copyright (c) Neko Dev Team & neoHosts Team

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

---

## 3. Peter Lowe's Ad Servers List

- 作者：Peter Lowe（pgl@yoyo.org）
- 页面：<https://pgl.yoyo.org/adservers/>
- 原始地址：<https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext>
- 获取日期：2026-12-29
- 使用说明：作者在列表页面明确写明 “Feel free to combine this list with yours and put it up on the web”，并提供了 hosts、BIND、RPZ 等多种再分发格式；本项目按其要求保留署名，并注明来源。
- 修改：与上方列表相同的 host→域名、合并、去重与过滤流程。
- 注意：作者页面未声明一个标准的 SPDX 许可证；本项目按非商业开源方式分发，并保留署名。若要进行商业再分发，请先向作者确认许可条款。

---

## 4. 人工整理的域名

`tools/build-blocklist.js` 中的 `curated` 列表由本项目编写，包含常见移动广告交易平台、广告 SDK 与广告网络域名（例如腾讯广点通、字节穿山甲、百度联盟、阿里妈妈、小米/华为/OPPO/vivo 广告接口、AppLovin、Unity Ads 等）以及少量常见追踪/归因服务。该部分以 MIT 许可发布，可按需审阅、删除或替换。

手动加入这些域名不代表对任何厂商的指控；它们可能同时承载非广告功能，故整份规则不能保证零误伤。遇到正常应用被拦截时，可关闭“广告过滤”或修改 `tools/build-blocklist.js` 后重新构建。

---

## 5. 设计参考

- 本地 DNS VPN 的“DNS 别名地址 + /32 路由”思路参考了开源项目 **DNS66** 的公开实现与说明：<https://github.com/julian-klode/dns66>（GPLv3）。本项目**没有复制其源代码**，仅独立实现了域名匹配、UDP/IP/DNS 报文构造与转发。
- Android `VpnService`、`AccessibilityService`、`JobScheduler` 等接口的用法参考 Android 官方文档和 AOSP 公开接口说明。

---

## 6. 名称与图标

- 应用名称“净屏守护”、盾牌图标、界面配色与文案为本项目原创/生成。
- 本应用与 AdAway、neoHosts、DNS66、Peter Lowe 或其他被拦截域名的所有者没有隶属或背书关系。
