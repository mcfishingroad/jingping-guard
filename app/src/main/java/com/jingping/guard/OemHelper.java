package com.jingping.guard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

import java.util.Locale;

/** Battery-optimization and vendor autostart helpers. */
public final class OemHelper {
    private OemHelper() {
    }

    public static boolean isIgnoringBatteryOptimizations(Context context) {
        if (Build.VERSION.SDK_INT < 23) return true;
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
    }

    public static void requestIgnoreBattery(Activity activity, int requestCode) {
        if (isIgnoringBatteryOptimizations(activity)) {
            Ui.toast(activity, "已经允许后台运行");
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivityForResult(intent, requestCode);
        } catch (Exception e) {
            try {
                activity.startActivityForResult(
                        new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                        requestCode);
                Ui.toast(activity, "请找到「净屏守护」并选择「不限制」");
            } catch (Exception ignored) {
                Ui.toast(activity, "无法打开电池优化设置，请手动在系统设置中允许");
            }
        }
    }

    public static void showAutostartHelp(final Activity activity) {
        new AlertDialog.Builder(activity)
                .setTitle("允许开机自启动")
                .setMessage(autostartGuide())
                .setPositiveButton("尝试打开设置", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (!tryOpenAutostart(activity)) {
                            openAppDetails(activity);
                            Ui.toast(activity, "没有找到专用页面，已打开应用详情");
                        }
                    }
                })
                .setNegativeButton("知道了", null)
                .show();
    }

    public static boolean tryOpenAutostart(Activity activity) {
        String[][] components = autostartComponents();
        for (String[] item : components) {
            try {
                Intent intent = new Intent();
                intent.setComponent(new ComponentName(item[0], item[1]));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(intent);
                return true;
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    private static void openAppDetails(Activity activity) {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
        } catch (Exception ignored) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_APPLICATION_SETTINGS));
            } catch (Exception ignoredAgain) {
            }
        }
    }

    private static String brand() {
        String value = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.ROOT);
        return value == null ? "" : value;
    }

    private static String autostartGuide() {
        String b = brand();
        String guide;
        if (b.contains("xiaomi") || b.contains("redmi") || b.contains("hongmi")) {
            guide = "小米/红米：手机管家 → 应用管理 → 权限 → 自启动，允许「净屏守护」；也可以在 设置 → 应用设置 → 应用管理 → 净屏守护 → 自启动 中开启。";
        } else if (b.contains("huawei") || b.contains("honor")) {
            guide = "华为/荣耀：设置 → 应用 → 应用启动管理，找到「净屏守护」，关闭自动管理，并允许自启动、关联启动和后台活动。";
        } else if (b.contains("oppo") || b.contains("realme") || b.contains("oneplus")) {
            guide = "OPPO/一加/realme：设置 → 电池 → 应用耗电管理，允许「净屏守护」自启动和后台运行；也可以在手机管家 → 权限隐私 → 自启动管理中开启。";
        } else if (b.contains("vivo") || b.contains("iqoo")) {
            guide = "vivo/iQOO：设置 → 电池 → 后台耗电管理，允许「净屏守护」后台运行；并在 i管家 → 应用管理 → 权限管理 → 自启动 中开启。";
        } else if (b.contains("samsung")) {
            guide = "三星：设置 → 电池 → 后台使用限制，把「净屏守护」加入永不自动休眠的应用；设备维护 → 电池 → 应用电源管理里也请允许后台活动。";
        } else if (b.contains("meizu")) {
            guide = "魅族：手机管家 → 权限管理 → 后台管理，允许「净屏守护」后台运行；手机管家 → 自启动管理 中也要允许。";
        } else {
            guide = "如果你的手机有「手机管家」或「自启动管理」，请允许「净屏守护」自启动和后台运行。原生安卓一般不需要额外设置。";
        }
        return guide + "\n\n另外，请返回上一步允许忽略电池优化，并让屏幕锁定/最近任务不要一键清理本应用。";
    }

    private static String[][] autostartComponents() {
        String b = brand();
        if (b.contains("xiaomi") || b.contains("redmi") || b.contains("hongmi")) {
            return new String[][] {
                    {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"}
            };
        }
        if (b.contains("huawei") || b.contains("honor")) {
            return new String[][] {
                    {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                    {"com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"}
            };
        }
        if (b.contains("oppo") || b.contains("realme") || b.contains("oneplus")) {
            return new String[][] {
                    {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                    {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                    {"com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"},
                    {"com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"}
            };
        }
        if (b.contains("vivo") || b.contains("iqoo")) {
            return new String[][] {
                    {"com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"},
                    {"com.iqoo.secure", "com.iqoo.secure.safeguard.PurviewTabActivity"},
                    {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                    {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.PurviewTabActivity"}
            };
        }
        if (b.contains("samsung")) {
            return new String[][] {
                    {"com.samsung.android.lool", "com.samsung.android.lool.activity.BatteryActivity"},
                    {"com.samsung.android.sm_cn", "com.samsung.android.sm_cn.ui.ram.RamActivity"}
            };
        }
        if (b.contains("meizu")) {
            return new String[][] {
                    {"com.meizu.safe", "com.meizu.safe.securitycenter.AutoStartManageActivity"},
                    {"com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"}
            };
        }
        return new String[0][];
    }
}
