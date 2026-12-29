#!/usr/bin/env node
/*
 * Builds app/src/main/assets/blocklist.txt and allowlist.txt from the
 * open ad/tracker lists in lists-raw/ plus a small hand-curated set of
 * Chinese ad-network endpoints.
 *
 * Sources and licenses are documented in NOTICE.md. The generated files are
 * plain text, one domain per line, so they can be audited or replaced easily.
 */
'use strict';

const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..');
const rawDir = path.join(root, 'lists-raw');
const assetsDir = path.join(root, 'app', 'src', 'main', 'assets');

const sources = [
  ['adaway.txt', 'AdAway default blocklist', 'CC BY 3.0'],
  ['neohosts-basic.txt', 'neoHosts basic', 'MIT'],
  ['yoyo.txt', 'Peter Lowe\u2019s Ad Servers List', 'pgl.yoyo.org policy'],
];

// These must never be blackholed: login, payment, system connectivity checks.
// The runtime matcher lets an allowlist entry win over the blocklist.
const allowlist = [
  // WeChat / WeChat Pay
  'weixin.qq.com',
  'wechat.com',
  'weixin.com',
  'tenpay.com',
  // Alipay
  'alipay.com',
  'alipayobjects.com',
  // UnionPay
  'unionpay.com',
  '95516.com',
  'unionpaysecure.com',
  // Android / vendor connectivity checks
  'connectivitycheck.gstatic.com',
  'connectivitycheck.android.com',
  'captive.apple.com',
  'www.msftconnecttest.com',
  'www.msftncsi.com',
  'connectivitycheck.platform.hicloud.com',
  'connectivitycheck.platform.hihonor.com',
  'wifi.vivo.com.cn',
  'connect.rom.miui.com',
  'conn1.oppomobile.com',
  'conn2.oppomobile.com',
  'captive.cmcc',
  'www.gstatic.com',
];

// Hand-curated, well-known mobile ad exchanges/SDK endpoints, with an emphasis
// on networks common in Chinese apps. Broad CDN roots are deliberately avoided.
const curated = [
  // Alibaba / AliExpress / Tanx / Alimama
  'adservice.alibaba.com',
  'adash.m.taobao.com',
  'adashbc.ut.taobao.com',
  'adashx.ut.taobao.com',
  'adashxgc.ut.taobao.com',
  'afcv4.taobao.com',
  'atanx.alicdn.com',
  'alimama.com',
  'alimama.cn',
  'alimama.alicdn.com',
  'tanx.com',
  'mmstat.com',
  // Baidu
  'pos.baidu.com',
  'cpro.baidustatic.com',
  'eclick.baidu.com',
  'mobads.baidu.com',
  'mobads-logs.baidu.com',
  'union.baidu.com',
  'wangmeng.baidu.com',
  'ad.duapps.com',
  // Tencent GDT / Guangdiantong
  'gdt.qq.com',
  'e.qq.com',
  'ads.qq.com',
  'ad.qq.com',
  'sdk.e.qq.com',
  'v.gdt.qq.com',
  'c.gdt.qq.com',
  't.gdt.qq.com',
  'win.gdt.qq.com',
  'gdtimg.com',
  'ugdtimg.com',
  'adsmind.gdtimg.com',
  'admind.gdtimg.com',
  'pgdt.gtimg.cn',
  // ByteDance / Pangle
  'pangle.io',
  'pangle.cn',
  'pangolin-sdk-toutiao.com',
  'pangolin-sdk-toutiao-b.com',
  'ads5.byteimg.com',
  'p3-ad.byteimg.com',
  'p6-ad.byteimg.com',
  'ads.byteimg.com',
  'ad.zijieapi.com',
  'ad.toutiao.com',
  'ad.oceanengine.com',
  'ad.oceanengine.cn',
  'ad.bytedance.com',
  // Kuaishou
  'ad.kuaishou.com',
  'e.kuaishou.com',
  'ad-s.kuaishou.com',
  // Xiaomi / MIUI ads (system ads)
  'ad.xiaomi.com',
  'ad1.xiaomi.com',
  'ad2.xiaomi.com',
  'ad3.xiaomi.com',
  'ad.mi.com',
  'adv.sec.miui.com',
  'adinfo.ra1.xlmc.sec.miui.com',
  // Huawei / Honor
  'ads.huawei.com',
  'ad.huawei.com',
  'ads-dra.huawei.com',
  'ads.hihonor.com',
  // OPPO / realme / vivo
  'ads.oppomobile.com',
  'ad.oppomobile.com',
  'ads.heytapmobi.com',
  'ads.heytap.com',
  'ads.vivo.com.cn',
  'ad.vivo.com.cn',
  // Other Chinese ad networks / analytics commonly bundled into junk apps
  'adview.cn',
  'adview.com',
  'domob.com',
  'domob.cn',
  'allyes.com',
  'adchina.com',
  'ipinyou.com',
  'miaozhen.com',
  'admaster.com.cn',
  'adsame.com',
  'adwo.com',
  'adwo.cn',
  'umeng.com',
  'umengcloud.com',
  'alog.umeng.com',
  'oc.umeng.com',
  'ulogs.umeng.com',
  'talkingdata.com',
  'talkingdata.net',
  'growingio.com',
  'growingio.net',
  'sensorsdata.cn',
  'sensorsdata.com',
  'zhugeio.com',
  // Global ad exchanges and networks
  'doubleclick.net',
  'googlesyndication.com',
  'googleadservices.com',
  'googletagservices.com',
  'googletagmanager.com',
  'adservice.google.com',
  'ads.google.com',
  'admob.com',
  'applovin.com',
  'applvn.com',
  'unityads.unity3d.com',
  'adcolony.com',
  'vungle.com',
  'chartboost.com',
  'inmobi.com',
  'appnexus.com',
  'adnxs.com',
  'criteo.com',
  'taboola.com',
  'outbrain.com',
  'amazon-adsystem.com',
  'pubmatic.com',
  'rubiconproject.com',
  'openx.net',
  'adform.net',
  'smartadserver.com',
  'moatads.com',
  'adsrvr.org',
  'bidswitch.net',
  'liadm.com',
  'crwdcntrl.net',
  'exelator.com',
  'bluekai.com',
  'demdex.net',
  'everesttech.net',
  'omtrdc.net',
  '2mdn.net',
  'revcontent.com',
  'mgid.com',
  'zedo.com',
  'zqtk.net',
  'adf.ly',
  'shorte.st',
  'linkbucks.com',
  'popads.net',
  'popcash.net',
  'propellerads.com',
  'adcash.com',
  // Mobile attribution / analytics often not needed by grandparents
  'appsflyer.com',
  'adjust.com',
  'branch.io',
  'kochava.com',
  'flurry.com',
];

const hostLine = /^(?:0\.0\.0\.0|127\.0\.0\.1|::0?|::1)\s+([^\s#]+)/i;
const domainRe = /^(?=.{4,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9-]{2,63}$/;
const ipv4Re = /^\d{1,3}(?:\.\d{1,3}){3}$/;

function normalize(domain) {
  let d = String(domain || '').trim().toLowerCase();
  d = d.replace(/^\.+|\.+$/g, '');
  if (!d || ipv4Re.test(d)) return null;
  if (!d.includes('.')) return null;
  if (!domainRe.test(d)) return null;
  if (d === 'localhost' || d.endsWith('.local') || d.endsWith('.localdomain')) return null;
  return d;
}

const blocked = new Set();
const stats = {};

for (const [file, label] of sources) {
  const full = path.join(rawDir, file);
  if (!fs.existsSync(full)) {
    console.error(`missing source: ${full}`);
    process.exit(2);
  }
  let count = 0;
  for (const rawLine of fs.readFileSync(full, 'utf8').split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line || line.startsWith('#') || line.startsWith('!')) continue;
    const m = hostLine.exec(line);
    if (!m) continue;
    const d = normalize(m[1]);
    if (!d) continue;
    if (!blocked.has(d)) {
      blocked.add(d);
      count++;
    }
  }
  stats[file] = count;
}

for (const item of curated) {
  const d = normalize(item);
  if (d) blocked.add(d);
}

// Broader roots that a few old host lists occasionally contained. These are
// too risky to blackhole wholesale (they carry logins, pages or shared CDNs).
const neverBlockRoots = new Set([
  'qq.com', 'tencent.com', 'baidu.com', 'taobao.com', 'tmall.com', 'alipay.com',
  'alicdn.com', 'alicdn.com', 'jd.com', '360buyimg.com', 'weibo.com', 'sinaimg.cn',
  'sina.com.cn', 'mi.com', 'xiaomi.com', 'miui.com', 'huawei.com', 'hicloud.com',
  'oppo.com', 'heytap.com', 'vivo.com.cn', 'vivo.com', 'honor.com', 'chinaunicom.com',
  '10086.cn', '10010.com', '189.cn', 'meituan.com', 'dianping.com', 'ele.me',
  'pinduoduo.com', 'yangkeduo.com', 'douyin.com', 'kuaishou.com', 'wechat.com',
  'weixin.com', 'alibaba.com', 'aliyun.com', 'tencent-cloud.net', 'byteimg.com',
  'bytednsdoc.com', 'bytecdn.cn', 'snssdk.com', 'amemv.com', 'gifshow.com',
]);
for (const d of [...blocked]) {
  if (neverBlockRoots.has(d)) blocked.delete(d);
}

const allow = [...new Set(allowlist.map(normalize).filter(Boolean))].sort();

const header = [
  '# JingPing Guard blocklist',
  `# Generated: ${new Date().toISOString()}`,
  '# Sources: AdAway default blocklist (CC BY 3.0)',
  '#          neoHosts basic (MIT)',
  '#          Peter Lowe adservers list (pgl.yoyo.org)',
  '#          plus a hand-curated set of Chinese ad-network endpoints.',
  '# One domain per line; subdomains are matched against suffixes at runtime.',
  '# See NOTICE.md in the project root for attribution and licenses.',
  '',
].join('\n');

fs.mkdirSync(assetsDir, { recursive: true });
fs.writeFileSync(path.join(assetsDir, 'blocklist.txt'), header + [...blocked].sort().join('\n') + '\n');
fs.writeFileSync(
  path.join(assetsDir, 'allowlist.txt'),
  '# Essential login, payment and connectivity domains. Allowlist wins.\n' +
    allow.join('\n') + '\n'
);

const summary = {
  generatedAt: new Date().toISOString(),
  sourceCounts: stats,
  uniqueBlocked: blocked.size,
  allowlist: allow.length,
};
fs.writeFileSync(path.join(root, 'blocklist-summary.json'), JSON.stringify(summary, null, 2) + '\n');
console.log(JSON.stringify(summary, null, 2));
