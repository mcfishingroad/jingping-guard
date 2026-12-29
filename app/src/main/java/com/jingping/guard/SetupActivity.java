package com.jingping.guard;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

/** Guided setup. The system does not let apps enable accessibility or VPN by themselves. */
public class SetupActivity extends Activity {
    public static final String EXTRA_OPEN_ACCESSIBILITY = "open_accessibility";

    private static final int REQ_VPN = 3101;
    private static final int REQ_NOTIFICATION = 3102;
    private static final int REQ_BATTERY = 3103;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private TextView tvSetupProgress;
    private TextView tvNotifStatus;
    private Button btnNotif;
    private TextView tvVpnStatus;
    private Button btnVpn;
    private TextView tvAccStatus;
    private Button btnAcc;
    private TextView tvBgStatus;
    private Button btnBattery;
    private boolean waitingForAccessibility;
    private boolean openAccessibilityFromIntent;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.applySystemBars(this);
        setContentView(R.layout.activity_setup);
        openAccessibilityFromIntent = getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_OPEN_ACCESSIBILITY, false);

        tvSetupProgress = (TextView) findViewById(R.id.tvSetupProgress);
        tvNotifStatus = (TextView) findViewById(R.id.tvNotifStatus);
        btnNotif = (Button) findViewById(R.id.btnNotif);
        tvVpnStatus = (TextView) findViewById(R.id.tvVpnStatus);
        btnVpn = (Button) findViewById(R.id.btnVpn);
        tvAccStatus = (TextView) findViewById(R.id.tvAccStatus);
        btnAcc = (Button) findViewById(R.id.btnAcc);
        tvBgStatus = (TextView) findViewById(R.id.tvBgStatus);
        btnBattery = (Button) findViewById(R.id.btnBattery);

        findViewById(R.id.btnSetupBack).setOnClickListener(finishListener());
        findViewById(R.id.btnSetupDone).setOnClickListener(finishListener());

        btnNotif.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askForNotifications();
            }
        });

        btnVpn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askForVpn();
            }
        });

        btnAcc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAccessibilityInstructions();
            }
        });

        btnBattery.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OemHelper.requestIgnoreBattery(SetupActivity.this, REQ_BATTERY);
            }
        });

        findViewById(R.id.btnAutostart).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OemHelper.showAutostartHelp(SetupActivity.this);
            }
        });
    }

    private View.OnClickListener finishListener() {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        };
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        if (openAccessibilityFromIntent) {
            openAccessibilityFromIntent = false;
            if (getIntent() != null) {
                getIntent().removeExtra(EXTRA_OPEN_ACCESSIBILITY);
            }
            waitingForAccessibility = true;
            openAccessibilitySettings();
        } else if (waitingForAccessibility) {
            waitingForAccessibility = false;
            if (!GuardAccessibilityService.isEnabled(this)) {
                showAccessibilityFollowUp();
            }
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                refresh();
                return;
            }
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATION);
        } else {
            openNotificationSettings();
        }
    }

    private void openNotificationSettings() {
        try {
            Intent intent;
            if (Build.VERSION.SDK_INT >= 26) {
                intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            } else {
                intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                intent.setData(android.net.Uri.parse("package:" + getPackageName()));
            }
            startActivity(intent);
        } catch (Exception e) {
            Ui.toast(this, "无法打开通知设置，请手动在系统设置中允许通知");
        }
    }

    private void askForVpn() {
        if (AdBlockVpnService.isRunning()) return;
        try {
            Intent prepare = VpnService.prepare(this);
            if (prepare != null) {
                startActivityForResult(prepare, REQ_VPN);
            } else {
                startVpnNow();
            }
        } catch (Exception e) {
            Ui.toast(this, "无法打开 VPN 授权，请稍后重试");
        }
    }

    private void startVpnNow() {
        try {
            AdBlockVpnService.startVpn(this);
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    refresh();
                }
            }, 500L);
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    refresh();
                }
            }, 1500L);
        } catch (Exception e) {
            Ui.toast(this, "广告过滤启动失败，请稍后重试");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VPN) {
            if (resultCode == RESULT_OK) {
                startVpnNow();
            } else {
                Ui.toast(this, "没有授权广告过滤，可以稍后再试");
                refresh();
            }
        } else if (requestCode == REQ_BATTERY) {
            refresh();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_NOTIFICATION) return;
        refresh();
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (!granted) {
            new AlertDialog.Builder(this)
                    .setTitle("通知没有开启")
                    .setMessage("守护仍然可以运行，但你看不到常驻提醒，也难以发现可疑软件提醒。要现在去系统设置里打开吗？")
                    .setPositiveButton("去设置", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            openNotificationSettings();
                        }
                    })
                    .setNegativeButton("暂不", null)
                    .show();
        }
    }

    private void showAccessibilityInstructions() {
        if (GuardAccessibilityService.isEnabled(this)) {
            Ui.toast(this, "无障碍保护已经开启");
            refresh();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("开启垃圾拦截")
                .setMessage("接下来请在系统页面找到「净屏守护 · 垃圾拦截」，打开开关，并在系统弹窗里选择「允许」。\n\n不同手机的菜单名称可能略有不同，也可以在「已下载的应用」「已安装的服务」里找。\n\n如果开关是灰色的，或提示「受限设置」，请按下一步提示放行。")
                .setPositiveButton("去开启", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        waitingForAccessibility = true;
                        openAccessibilitySettings();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showAccessibilityFollowUp() {
        new AlertDialog.Builder(this)
                .setTitle("开关是灰色的，或提示受限设置？")
                .setMessage("Android 13 及以上会限制侧载应用的无障碍权限。请打开应用详情：\n\n设置 → 应用 → 净屏守护 → 右上角菜单（部分品牌是「更多」）→ 允许受限设置 / 允许受限制的设置。\n\n允许后再回到首页「开启保护」的第 3 步，就能打开无障碍开关了。")
                .setPositiveButton("打开应用详情", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        openAppDetails();
                    }
                })
                .setNegativeButton("稍后再试", null)
                .show();
    }

    private void openAppDetails() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            Ui.toast(this, "无法打开应用详情，请手动在系统设置中找到净屏守护");
        }
    }

    private void openAccessibilitySettings() {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Intent detail = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
                detail.putExtra(Intent.EXTRA_COMPONENT_NAME,
                        new ComponentName(this, GuardAccessibilityService.class).flattenToString());
                startActivity(detail);
            } else {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (Exception ignored) {
                Ui.toast(this, "无法打开无障碍设置，请手动在系统设置中开启");
            }
        }
    }

    private void refresh() {
        boolean notificationAllowed = notificationsAllowed();
        boolean vpnOn = AdBlockVpnService.isRunning() && Prefs.isVpnDesired(this);
        boolean accOn = GuardAccessibilityService.isEnabled(this);
        boolean batteryOk = OemHelper.isIgnoringBatteryOptimizations(this);

        if (notificationAllowed) {
            Ui.setBadge(tvNotifStatus, "已允许", R.drawable.bg_badge_ok, R.color.primary);
            btnNotif.setVisibility(View.GONE);
        } else {
            Ui.setBadge(tvNotifStatus, "未允许", R.drawable.bg_badge_warn, R.color.amber_dark);
            btnNotif.setVisibility(View.VISIBLE);
            btnNotif.setText("允许通知");
        }

        if (vpnOn) {
            Ui.setBadge(tvVpnStatus, "已开启", R.drawable.bg_badge_ok, R.color.primary);
            btnVpn.setVisibility(View.GONE);
        } else {
            Ui.setBadge(tvVpnStatus, "未开启", R.drawable.bg_badge_muted, R.color.text_secondary);
            btnVpn.setVisibility(View.VISIBLE);
            btnVpn.setText("开启广告过滤");
        }

        if (accOn) {
            Ui.setBadge(tvAccStatus, "已开启", R.drawable.bg_badge_ok, R.color.primary);
            btnAcc.setVisibility(View.GONE);
        } else {
            Ui.setBadge(tvAccStatus, "未开启", R.drawable.bg_badge_muted, R.color.text_secondary);
            btnAcc.setVisibility(View.VISIBLE);
            btnAcc.setText("打开无障碍设置");
        }

        if (batteryOk) {
            Ui.setBadge(tvBgStatus, "已完成", R.drawable.bg_badge_ok, R.color.primary);
            btnBattery.setVisibility(View.GONE);
        } else {
            Ui.setBadge(tvBgStatus, "建议设置", R.drawable.bg_badge_muted, R.color.text_secondary);
            btnBattery.setVisibility(View.VISIBLE);
            btnBattery.setText("允许后台运行");
        }

        int done = (vpnOn ? 1 : 0) + (accOn ? 1 : 0);
        if (done == 2) {
            Ui.setBadge(tvSetupProgress, "主要保护 2 / 2 已开启",
                    R.drawable.bg_badge_ok, R.color.primary);
        } else {
            Ui.setBadge(tvSetupProgress, "主要保护 " + done + " / 2",
                    R.drawable.bg_badge_warn, R.color.amber_dark);
        }
    }

    private boolean notificationsAllowed() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
        }
        if (Build.VERSION.SDK_INT < 24) return true;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            return nm == null || nm.areNotificationsEnabled();
        } catch (Exception e) {
            return true;
        }
    }
}
