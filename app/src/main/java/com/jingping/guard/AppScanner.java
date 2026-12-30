package com.jingping.guard;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * On-device heuristics for finding apps that behave like the junk/adware apps
 * elderly users often end up with. It makes conservative guesses and never
 * deletes anything by itself: suspicious apps are shown to the user first.
 */
public final class AppScanner {
    private static final long RECENT_INSTALL_MS = 60L * 24L * 60L * 60L * 1000L;

    private static final Set<String> TRUSTED = new HashSet<>(Arrays.asList(
            // WeChat / QQ / Alipay
            "com.tencent.mm", "com.tencent.mobileqq", "com.tencent.qqlite",
            "com.eg.android.AlipayGphone", "com.tenpay.android", "com.unionpay",
            // Shopping / local life
            "com.taobao.taobao", "com.tmall.wireless", "com.taobao.idlefish",
            "com.jingdong.app.mall", "com.jd.jrapp", "com.xunmeng.pinduoduo",
            "com.sankuai.meituan", "com.sankuai.meituan.takeoutnew", "com.dianping.v1",
            "me.ele", "com.ele.me", "com.sdu.didi.psnger", "com.taobao.litetao",
            // Video / reading
            "com.ss.android.ugc.aweme", "com.ss.android.ugc.aweme.lite",
            "com.smile.gifmaker", "com.kuaishou.nebula", "com.qiyi.video",
            "com.tencent.qqlive", "com.youku.phone", "tv.danmaku.bili",
            "com.ss.android.article.news", "com.ss.android.article.lite",
            "com.netease.newsreader.activity", "com.qidian.QDReader",
            "com.tencent.weread", "com.netease.cloudmusic", "com.tencent.qqmusic",
            "com.kugou.android", "com.ximalaya.ting.android",
            // Social / work
            "com.sina.weibo", "com.xingin.xhs", "com.zhihu.android",
            "com.tencent.androidqqmail", "com.netease.mail",
            "com.tencent.wework", "com.alibaba.android.rimet", "com.ss.android.lark",
            // Maps / browsers
            "com.autonavi.minimap", "com.baidu.BaiduMap",
            "com.tencent.mtt", "com.UCMobile", "com.quark.browser", "com.baidu.searchbox",
            "com.android.chrome", "org.mozilla.firefox", "com.microsoft.emmx",
            "com.sec.android.app.sbrowser", "com.heytap.browser",
            // App stores
            "com.xiaomi.market", "com.huawei.appmarket", "com.oppo.market",
            "com.heytap.market", "com.vivo.appstore", "com.tencent.android.qqdownloader",
            "com.qihoo.appstore", "com.baidu.appsearch", "com.android.vending",
            "com.samsung.android.galaxyapps", "com.sec.android.app.samsungapps",
            "com.lenovo.leos.appstore", "com.zui.appstore",
            // File managers / backup tools
            "com.estrongs.android.pop", "com.ghisler.android.TotalCommander"
    ));

    private static final Set<String> STORES = new HashSet<>(Arrays.asList(
            "com.xiaomi.market", "com.huawei.appmarket", "com.oppo.market",
            "com.heytap.market", "com.vivo.appstore", "com.tencent.android.qqdownloader",
            "com.qihoo.appstore", "com.baidu.appsearch", "com.android.vending",
            "com.samsung.android.galaxyapps", "com.sec.android.app.samsungapps",
            "com.lenovo.leos.appstore", "com.zui.appstore"
    ));

    private static final Set<String> BROWSER_OR_FILE_INSTALLERS = new HashSet<>(Arrays.asList(
            "com.android.chrome", "com.android.browser", "com.tencent.mtt", "com.UCMobile",
            "com.quark.browser", "com.baidu.searchbox", "org.mozilla.firefox",
            "com.microsoft.emmx", "com.sec.android.app.sbrowser", "com.heytap.browser",
            "com.android.documentsui", "com.google.android.documentsui",
            "com.android.fileexplorer", "com.mi.android.globalFileexplorer",
            "com.huawei.filemanager", "com.coloros.filemanager", "com.vivo.filemanager",
            "com.sec.android.app.myfiles", "com.estrongs.android.pop",
            "com.ghisler.android.TotalCommander"
    ));

    private static final ConcurrentHashMap<String, JunkApp> CACHE = new ConcurrentHashMap<>();

    private AppScanner() {
    }

    public static final class ScanResult {
        public final List<JunkApp> junk;
        public final int checked;

        ScanResult(List<JunkApp> junk, int checked) {
            this.junk = junk;
            this.checked = checked;
        }
    }

    public static ScanResult scanAll(Context context) {
        PackageManager pm = context.getPackageManager();
        List<ApplicationInfo> installed;
        try {
            installed = pm.getInstalledApplications(0);
        } catch (Exception e) {
            installed = Collections.emptyList();
        }
        List<JunkApp> found = new ArrayList<>();
        Set<String> whitelist = Prefs.getWhitelist(context);
        int checked = 0;
        for (ApplicationInfo ai : installed) {
            if (ai == null || ai.packageName == null) continue;
            if (isProtectedApp(ai)) continue;
            if (context.getPackageName().equals(ai.packageName)) continue;
            checked++;
            if (TRUSTED.contains(ai.packageName) || whitelist.contains(ai.packageName)) {
                continue;
            }
            JunkApp junk = evaluate(context, ai.packageName);
            if (junk != null && junk.level >= JunkApp.LEVEL_MEDIUM) {
                found.add(junk);
            }
        }
        Collections.sort(found, new Comparator<JunkApp>() {
            @Override
            public int compare(JunkApp a, JunkApp b) {
                if (a.level != b.level) return b.level - a.level;
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return new ScanResult(found, checked);
    }

    /** Returns null for our own app, system apps and explicitly trusted apps. */
    public static JunkApp riskForPackage(Context context, String packageName) {
        if (packageName == null) return null;
        if (context.getPackageName().equals(packageName)) return null;
        if (isSystemOrPreinstalled(context, packageName)) return null;
        if (TRUSTED.contains(packageName)) return null;
        if (Prefs.getWhitelist(context).contains(packageName)) return null;
        JunkApp cached = CACHE.get(packageName);
        if (cached != null) return cached;
        return evaluate(context, packageName);
    }

    public static boolean isTrusted(Context context, String packageName) {
        if (packageName == null) return true;
        if (context.getPackageName().equals(packageName)) return true;
        if (isSystemOrPreinstalled(context, packageName)) return true;
        if (TRUSTED.contains(packageName)) return true;
        return Prefs.getWhitelist(context).contains(packageName);
    }

    public static void invalidate(String packageName) {
        if (packageName == null) {
            CACHE.clear();
        } else {
            CACHE.remove(packageName);
        }
    }

    public static void invalidateAll() {
        CACHE.clear();
    }

    /**
     * System apps and OEM-preinstalled apps must never be listed, notified or
     * auto-exited. Besides the framework flags, vendor ROMs can leave a
     * preinstalled app without FLAG_SYSTEM, so also check system partitions,
     * system UIDs and the package namespace used by device vendors.
     */
    static boolean isProtectedApp(ApplicationInfo ai) {
        if (ai == null) return true;
        if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                || (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) {
            return true;
        }
        if (ai.uid < 10000) return true;
        if (SystemAppPolicy.isSystemPartitionPath(ai.sourceDir)) return true;
        return SystemAppPolicy.isSystemPackageName(ai.packageName, Build.MANUFACTURER, Build.BRAND);
    }

    static boolean isSystemOrPreinstalled(Context context, String packageName) {
        if (packageName == null) return true;
        try {
            ApplicationInfo ai = context.getPackageManager().getApplicationInfo(packageName, 0);
            return isProtectedApp(ai);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Warms the cache off the UI/accessibility main thread so the first window
     * event for each app does not have to pay PackageManager IPC latency.
     */
    public static void prewarm(final Context context) {
        final Context app = context.getApplicationContext();
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    scanAll(app);
                } catch (Exception ignored) {
                }
            }
        }, "jp-risk-prewarm");
        thread.setDaemon(true);
        thread.start();
    }

    private static JunkApp evaluate(Context context, String packageName) {
        PackageManager pm = context.getPackageManager();
        JunkApp cached = CACHE.get(packageName);
        if (cached != null) return cached;

        try {
            ApplicationInfo ai = pm.getApplicationInfo(packageName, 0);
            CharSequence rawLabel = ai.loadLabel(pm);
            String label = rawLabel == null ? packageName : rawLabel.toString().trim();
            if (label.isEmpty()) label = packageName;
            if (isProtectedApp(ai)) {
                JunkApp system = new JunkApp(packageName, label, "系统/预装应用", 0, JunkApp.LEVEL_LOW);
                CACHE.put(packageName, system);
                return system;
            }
            String text = (label + " " + packageName).toLowerCase(Locale.ROOT);
            List<String> reasons = new ArrayList<>();
            int nameScore = 0;

            nameScore += scoreKeywordGroup(text, reasons, 3, "名称像清理/加速类工具",
                    "垃圾清理", "清理大师", "一键清理", "深度清理", "内存清理", "手机清理",
                    "清理加速", "内存加速", "手机加速", "一键加速", "网络加速", "游戏加速",
                    "省电大师", "电池医生", "降温大师", "手机卫士", "安全卫士", "病毒查杀",
                    "杀毒软件", "优化大师", "清理专家", "清理助手", "极速清理", "清理", "clean",
                    "cleaner", "cleanmaster", "junkclean", "phoneclean", "ramclean",
                    "speedbooster", "batterysaver", "memorybooster", "systemcleaner");
            nameScore += scoreKeywordGroup(text, reasons, 4, "含红包、赚钱或提现诱导词",
                    "红包", "赚钱", "领现金", "提现", "金币", "看广告", "开宝箱", "走路赚钱",
                    "签到赚钱", "看视频赚", "刷视频赚", "试玩", "返利", "0元购", "免费领",
                    "摇一摇", "抽奖", "福利版", "红包版", "领红包", "赚金币", "现金提现",
                    "天天领", "看小说赚", "读小说赚", "听书赚", "砍价", "助力", "redpacket",
                    "redpack", "cashreward", "coinreward", "luckybag", "earnmoney",
                    "freemoney", "rewardvideo");
            nameScore += scoreKeywordGroup(text, reasons, 2, "含免费内容/极速版等诱导词",
                    "免费小说", "免费阅读", "免费听书", "免费影视", "免费视频", "免费追剧",
                    "极速版", "福利版", "红包版", "免费看", "freevideo", "freenovel",
                    "freeread", "freemovie");
            nameScore += scoreKeywordGroup(text, reasons, 4, "名称像免费 WiFi 工具",
                    "万能钥匙", "wifi钥匙", "wifi万能", "免费wifi", "wifi密码", "wifi共享",
                    "网络钥匙", "wifi助手", "wifimaster", "wifikey", "freewifi",
                    "wifipassword");
            nameScore += scoreKeywordGroup(text, reasons, 3, "名称像清理/加速类管家",
                    "内存管家", "电池管家", "加速大师", "降温大师",
                    "fakesystem", "sysclean", "batteryguard", "memoryguard");
            nameScore += scoreKeywordGroup(text, reasons, 3, "名称像万能播放器/视频工具",
                    "万能播放", "万能视频", "万能影视");
            nameScore += scoreKeywordGroup(text, reasons, 3, "名称像第三方游戏盒子/安装器",
                    "游戏盒子", "盒子助手");
            nameScore += scoreKeywordGroup(text, reasons, 3, "名称或包名像积分/刷头条类应用",
                    "趣头条", "qutoutiao");
            nameScore += scoreKeywordGroup(text, reasons, 4, "含彩票/赌博等高风险词",
                    "彩票", "博彩", "赌博", "秒下款", "高炮", "套路贷", "贷款超市",
                    "lottery", "gambling", "casino", "betting");

            int permissionScore = 0;
            PackageInfo pi = pm.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS);
            if (pi.requestedPermissions != null) {
                Set<String> perms = new HashSet<>(Arrays.asList(pi.requestedPermissions));
                permissionScore += addPermission(perms, reasons, 3, "android.permission.REQUEST_INSTALL_PACKAGES", "可安装其他应用");
                permissionScore += addPermission(perms, reasons, 2, "android.permission.SYSTEM_ALERT_WINDOW", "可显示悬浮窗");
                permissionScore += addPermission(perms, reasons, 3, "android.permission.READ_SMS", "可读取短信");
                permissionScore += addPermission(perms, reasons, 3, "android.permission.RECEIVE_SMS", "可接收短信");
                permissionScore += addPermission(perms, reasons, 2, "android.permission.READ_CALL_LOG", "可读取通话记录");
                permissionScore += addPermission(perms, reasons, 1, "android.permission.READ_CONTACTS", "可读取通讯录");
                permissionScore += addPermission(perms, reasons, 1, "android.permission.QUERY_ALL_PACKAGES", "可查询已安装应用");
                permissionScore += addPermission(perms, reasons, 1, "android.permission.PACKAGE_USAGE_STATS", "可查看使用情况");
                permissionScore += addPermission(perms, reasons, 2, "android.permission.WRITE_SETTINGS", "可修改系统设置");
                // The two permissions together describe a common downloader/junk
                // distribution pattern: install APKs and enumerate installed apps.
                // Give that combination one extra point so even a generically named
                // app reaches the "需留意" list instead of disappearing silently.
                if (perms.contains("android.permission.REQUEST_INSTALL_PACKAGES")
                        && perms.contains("android.permission.QUERY_ALL_PACKAGES")) {
                    permissionScore += 1;
                    reasons.add("同时可安装应用并读取应用列表");
                }
            }

            int total = nameScore + permissionScore;
            boolean suspiciousSource = false;
            if (nameScore > 0) {
                String installer = installerOf(pm, packageName);
                if (installer == null || installer.isEmpty()) {
                    total += 1;
                    suspiciousSource = true;
                    reasons.add("来源不明（非应用商店）");
                } else if (BROWSER_OR_FILE_INSTALLERS.contains(installer)) {
                    total += 1;
                    suspiciousSource = true;
                    reasons.add("由浏览器或文件管理器安装");
                } else if (isGenericInstaller(installer)) {
                    total += 1;
                    suspiciousSource = true;
                    reasons.add("来源信息未记录（系统安装器）");
                } else if (!STORES.contains(installer)) {
                    total += 1;
                    suspiciousSource = true;
                    reasons.add("来源不是常见应用商店");
                }

                if (pm.getLaunchIntentForPackage(packageName) == null) {
                    total += 1;
                    reasons.add("没有桌面图标，可能在后台运行");
                }

                long now = System.currentTimeMillis();
                long firstInstall = pi.firstInstallTime;
                if (firstInstall > 0 && now > firstInstall && now - firstInstall < RECENT_INSTALL_MS) {
                    total += 1;
                    reasons.add("最近 60 天内安装");
                }
            }

            int level;
            // "High" auto-exits an app and pre-selects it for cleanup. Require a
            // junk-like name PLUS evidence: a strong keyword group, a dangerous
            // permission, or a browser/unknown install source. "Recently installed"
            // and "no launcher" alone only raise the app to "需留意".
            boolean strongEvidence = nameScore >= 4 || permissionScore >= 3 || suspiciousSource;
            if (nameScore >= 3 && total >= 4 && strongEvidence) {
                level = JunkApp.LEVEL_HIGH;
            } else if (nameScore >= 3
                    || (nameScore > 0 && total >= 3)) {
                // Permissions are only supporting evidence for a junk-like name.
                // A normal tool with many permissions must not become a candidate
                // just because it is permission-heavy.
                level = JunkApp.LEVEL_MEDIUM;
            } else {
                level = JunkApp.LEVEL_LOW;
            }

            JunkApp result = new JunkApp(packageName, label, joinReasons(reasons), total, level);
            CACHE.put(packageName, result);
            return result;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private static int addPermission(Set<String> perms, List<String> reasons, int score,
                                     String permission, String reason) {
        if (perms.contains(permission)) {
            reasons.add(reason);
            return score;
        }
        return 0;
    }

    private static int scoreKeywordGroup(String text, List<String> reasons, int score,
                                         String reason, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                reasons.add(reason);
                return score;
            }
        }
        return 0;
    }

    private static String joinReasons(List<String> reasons) {
        if (reasons.isEmpty()) return "行为特征需要留意";
        StringBuilder sb = new StringBuilder();
        for (String reason : reasons) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(reason);
        }
        return sb.toString();
    }

    private static String installerOf(PackageManager pm, String packageName) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                InstallSourceInfo info = pm.getInstallSourceInfo(packageName);
                if (info != null) {
                    String installing = info.getInstallingPackageName();
                    String originating = info.getOriginatingPackageName();
                    String initiating = info.getInitiatingPackageName();
                    // getUpdateOwnerPackageName() was added in Android 14 (API 34).
                    String updateOwner = Build.VERSION.SDK_INT >= 34
                            ? info.getUpdateOwnerPackageName() : null;
                    // For an app installed from an app store, Android often reports
                    // the system package installer as the "installing" package while
                    // the store/browser is in the originating/initiating field. Check
                    // all of them, otherwise a store install is mislabeled as unknown.
                    String picked = pickInstallSource(installing, originating, initiating, updateOwner);
                    if (picked != null && !picked.isEmpty()) return picked;
                }
            } catch (Exception ignored) {
            }
        }
        try {
            return pm.getInstallerPackageName(packageName);
        } catch (Exception e) {
            return null;
        }
    }

    private static String pickInstallSource(String installing, String originating,
                                            String initiating, String updateOwner) {
        String[] candidates = { installing, originating, initiating, updateOwner };
        // A known store is the most useful provenance signal. Some stores report
        // com.android.packageinstaller as installer while the origin field still
        // names the store.
        for (String c : candidates) {
            if (c != null && STORES.contains(c)) return c;
        }
        for (String c : candidates) {
            if (c != null && BROWSER_OR_FILE_INSTALLERS.contains(c)) return c;
        }
        for (String c : candidates) {
            if (c != null && !c.isEmpty() && !isGenericInstaller(c)) return c;
        }
        for (String c : candidates) {
            if (c != null && !c.isEmpty()) return c;
        }
        return null;
    }

    private static boolean isGenericInstaller(String pkg) {
        return pkg.equals("com.android.packageinstaller")
                || pkg.equals("com.google.android.packageinstaller")
                || pkg.equals("com.miui.packageinstaller")
                || pkg.equals("com.samsung.android.packageinstaller")
                || pkg.equals("com.sec.android.app.packageinstaller")
                || pkg.equals("com.huawei.android.packageinstaller")
                || pkg.equals("com.zui.packageinstaller");
    }
}
