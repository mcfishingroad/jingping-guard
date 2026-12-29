package com.jingping.guard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.VpnService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.Switch;
import android.widget.TextView;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.text.DateFormat;
import java.util.Date;
import java.util.Set;

public class SettingsActivity extends Activity {
    private static final int REQ_VPN = 3300;
    private static final int REQ_PIN_OFF = 3301;
    private static final int REQ_PIN_SET = 3302;
    private static final int REQ_PIN_CHANGE = 3303;
    private static final int REQ_BATTERY = 3304;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private Switch swAdblock;
    private Switch swGuardInstall;
    private Switch swGuardPopup;
    private Switch swPin;
    private TextView tvAccessibilityWarning;
    private TextView tvBatteryDesc;
    private TextView tvStatsDetail;
    private Button btnBattery;
    private Button btnClearWhitelist;
    private Button btnChangePin;

    private boolean binding;
    private Runnable pendingPinAction;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.applySystemBars(this);
        setContentView(R.layout.activity_settings);

        swAdblock = (Switch) findViewById(R.id.swAdblock);
        swGuardInstall = (Switch) findViewById(R.id.swGuardInstall);
        swGuardPopup = (Switch) findViewById(R.id.swGuardPopup);
        swPin = (Switch) findViewById(R.id.swPin);
        tvAccessibilityWarning = (TextView) findViewById(R.id.tvAccessibilityWarning);
        tvBatteryDesc = (TextView) findViewById(R.id.tvBatteryDesc);
        tvStatsDetail = (TextView) findViewById(R.id.tvStatsDetail);
        btnBattery = (Button) findViewById(R.id.btnBattery);
        btnClearWhitelist = (Button) findViewById(R.id.btnClearWhitelist);
        btnChangePin = (Button) findViewById(R.id.btnChangePin);

        findViewById(R.id.btnSettingsBack).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        swAdblock.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (binding) return;
                if (isChecked) {
                    requestVpnOn();
                } else if (Prefs.isPinEnabled(SettingsActivity.this)) {
                    setSwitchSilently(swAdblock, true);
                    promptPin("关闭广告过滤", new Runnable() {
                        @Override
                        public void run() {
                            turnOffVpn();
                        }
                    });
                } else {
                    turnOffVpn();
                }
            }
        });

        swGuardInstall.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (binding) return;
                if (isChecked) {
                    Prefs.setGuardInstalls(SettingsActivity.this, true);
                    refresh();
                } else {
                    toggleOffProtected(swGuardInstall, "关闭安装拦截", new Runnable() {
                        @Override
                        public void run() {
                            Prefs.setGuardInstalls(SettingsActivity.this, false);
                            refresh();
                        }
                    });
                }
            }
        });

        swGuardPopup.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (binding) return;
                if (isChecked) {
                    Prefs.setGuardPopups(SettingsActivity.this, true);
                    refresh();
                } else {
                    toggleOffProtected(swGuardPopup, "关闭弹窗广告拦截", new Runnable() {
                        @Override
                        public void run() {
                            Prefs.setGuardPopups(SettingsActivity.this, false);
                            refresh();
                        }
                    });
                }
            }
        });

        swPin.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (binding) return;
                if (isChecked) {
                    setSwitchSilently(swPin, false);
                    Intent intent = new Intent(SettingsActivity.this, PinActivity.class);
                    intent.putExtra(PinActivity.EXTRA_MODE, PinActivity.MODE_SET);
                    startActivityForResult(intent, REQ_PIN_SET);
                } else {
                    if (Prefs.isPinEnabled(SettingsActivity.this)) {
                        setSwitchSilently(swPin, true);
                        promptPin("关闭家长锁", new Runnable() {
                            @Override
                            public void run() {
                                Prefs.clearPin(SettingsActivity.this);
                                refresh();
                                Ui.toast(SettingsActivity.this, "家长锁已关闭");
                            }
                        });
                    } else {
                        refresh();
                    }
                }
            }
        });

        btnChangePin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Prefs.isPinEnabled(SettingsActivity.this)) {
                    promptPin("修改家长密码", new Runnable() {
                        @Override
                        public void run() {
                            launchPinSet(REQ_PIN_CHANGE);
                        }
                    });
                } else {
                    launchPinSet(REQ_PIN_CHANGE);
                }
            }
        });

        btnBattery.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OemHelper.requestIgnoreBattery(SettingsActivity.this, REQ_BATTERY);
            }
        });

        findViewById(R.id.btnAutostart).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OemHelper.showAutostartHelp(SettingsActivity.this);
            }
        });

        btnClearWhitelist.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clearWhitelist();
            }
        });

        findViewById(R.id.btnDnsCheck).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runDnsSelfCheck();
            }
        });

        findViewById(R.id.btnPrivacy).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPrivacy();
            }
        });

        findViewById(R.id.btnRules).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showRules();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void launchPinSet(int requestCode) {
        Intent intent = new Intent(this, PinActivity.class);
        intent.putExtra(PinActivity.EXTRA_MODE, PinActivity.MODE_SET);
        startActivityForResult(intent, requestCode);
    }

    private void setSwitchSilently(Switch sw, boolean checked) {
        binding = true;
        sw.setChecked(checked);
        binding = false;
    }

    private void promptPin(String actionName, Runnable action) {
        pendingPinAction = action;
        Ui.toast(this, actionName + "需要家长密码");
        Intent intent = new Intent(this, PinActivity.class);
        intent.putExtra(PinActivity.EXTRA_MODE, PinActivity.MODE_VERIFY);
        startActivityForResult(intent, REQ_PIN_OFF);
    }

    private void toggleOffProtected(final Switch sw, String actionName, final Runnable action) {
        if (Prefs.isPinEnabled(this)) {
            setSwitchSilently(sw, true);
            promptPin(actionName, action);
        } else {
            action.run();
        }
    }

    private void requestVpnOn() {
        if (AdBlockVpnService.isRunning() && Prefs.isVpnDesired(this)) {
            refresh();
            return;
        }
        try {
            Intent prepare = VpnService.prepare(this);
            if (prepare != null) {
                startActivityForResult(prepare, REQ_VPN);
            } else {
                startVpnNow();
            }
        } catch (Exception e) {
            Ui.toast(this, "无法打开 VPN 授权，请稍后重试");
            refresh();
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
            }, 600L);
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    refresh();
                }
            }, 1600L);
        } catch (Exception e) {
            Ui.toast(this, "广告过滤启动失败，请稍后重试");
            refresh();
        }
    }

    private void turnOffVpn() {
        AdBlockVpnService.stopVpn(this);
        refresh();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VPN) {
            if (resultCode == RESULT_OK) {
                startVpnNow();
            } else {
                refresh();
            }
        } else if (requestCode == REQ_PIN_OFF) {
            Runnable action = pendingPinAction;
            pendingPinAction = null;
            if (resultCode == RESULT_OK && action != null) action.run();
            refresh();
        } else if (requestCode == REQ_PIN_SET) {
            refresh();
            if (resultCode == RESULT_OK) {
                Ui.toast(this, "家长锁已开启，请记住密码");
            }
        } else if (requestCode == REQ_PIN_CHANGE) {
            refresh();
            if (resultCode == RESULT_OK) {
                Ui.toast(this, "家长密码已修改");
            }
        } else if (requestCode == REQ_BATTERY) {
            refresh();
        }
    }

    private void refresh() {
        binding = true;
        swAdblock.setChecked(AdBlockVpnService.isRunning() && Prefs.isVpnDesired(this));
        swGuardInstall.setChecked(Prefs.isGuardInstalls(this));
        swGuardPopup.setChecked(Prefs.isGuardPopups(this));
        swPin.setChecked(Prefs.isPinEnabled(this));
        binding = false;

        boolean accEnabled = GuardAccessibilityService.isEnabled(this);
        tvAccessibilityWarning.setVisibility(accEnabled ? View.GONE : View.VISIBLE);

        boolean batteryOk = OemHelper.isIgnoringBatteryOptimizations(this);
        tvBatteryDesc.setText(batteryOk ? "已允许后台运行" : "避免系统为了省电关掉守护");
        btnBattery.setVisibility(batteryOk ? View.GONE : View.VISIBLE);

        btnChangePin.setVisibility(Prefs.isPinEnabled(this) ? View.VISIBLE : View.GONE);
        int whitelistCount = Prefs.getWhitelist(this).size();
        btnClearWhitelist.setText("恢复之前放行的应用（" + whitelistCount + "）");

        AdBlockVpnService.flushPendingStats();
        long ads = Prefs.getStat(this, Prefs.STAT_AD_BLOCKED);
        long popups = Prefs.getStat(this, Prefs.STAT_POPUP_BLOCKED);
        long junk = Prefs.getStat(this, Prefs.STAT_JUNK_BLOCKED);
        long installs = Prefs.getStat(this, Prefs.STAT_INSTALL_BLOCKED);
        long removed = Prefs.getStat(this, Prefs.STAT_APPS_REMOVED);
        long lastScan = Prefs.getLastScan(this);
        String lastScanText = "暂无";
        if (lastScan > 0) {
            try {
                lastScanText = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                        .format(new Date(lastScan));
            } catch (Exception ignored) {
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("广告请求已拦截：").append(Ui.formatCount(ads)).append('\n');
        sb.append("弹窗广告已关闭：").append(Ui.formatCount(popups)).append('\n');
        sb.append("可疑应用已退出：").append(Ui.formatCount(junk)).append('\n');
        sb.append("可疑安装已取消：").append(Ui.formatCount(installs)).append('\n');
        sb.append("已为你卸载应用：").append(Ui.formatCount(removed)).append('\n');
        sb.append("上次自动检查：").append(lastScanText);
        tvStatsDetail.setText(sb.toString());
    }

    /**
     * Resolves a fresh, never-before-seen subdomain of a blocklisted ad domain
     * and a normal domain from inside this app. Both requests therefore follow
     * the same app-UID DNS path as ordinary apps.
     */
    private void runDnsSelfCheck() {
        if (!AdBlockVpnService.isRunning() || !Prefs.isVpnDesired(this)) {
            Ui.toast(this, "广告过滤未开启，请先回到首页完成「开启保护」");
            return;
        }
        Ui.toast(this, "正在检查广告过滤…");
        final String token = Long.toString(System.currentTimeMillis(), 36);
        final String adDomain = "selftest-" + token + ".doubleclick.net";
        final String safeDomain = "www.baidu.com";
        new Thread(new Runnable() {
            @Override
            public void run() {
                String adText;
                boolean adFiltered;
                try {
                    InetAddress[] addresses = InetAddress.getAllByName(adDomain);
                    adFiltered = isSinkhole(addresses);
                    adText = formatAddresses(addresses);
                } catch (UnknownHostException e) {
                    adFiltered = true;
                    adText = "无法解析（NXDOMAIN，已拦截）";
                } catch (Exception e) {
                    adFiltered = false;
                    adText = "解析出错：" + e.getMessage();
                }

                String safeText;
                boolean safeOk;
                try {
                    InetAddress[] addresses = InetAddress.getAllByName(safeDomain);
                    safeOk = hasPublicAddress(addresses);
                    safeText = formatAddresses(addresses);
                } catch (Exception e) {
                    safeOk = false;
                    safeText = "解析失败：" + e.getMessage();
                }

                final String summary;
                if (adFiltered && safeOk) {
                    summary = "广告过滤工作正常：广告测试域名被指向本地黑洞，正常域名可以解析。";
                } else if (!adFiltered && safeOk) {
                    summary = "广告域名没有被拦截。请确认没有其他 VPN 抢占，并关闭系统「私人 DNS」和浏览器「安全 DNS」后再试。";
                } else if (adFiltered && !safeOk) {
                    summary = "广告域名被拦截了，但正常域名解析失败。请检查当前网络，或稍后重新开启广告过滤再试。";
                } else {
                    summary = "广告过滤和正常域名解析都异常。请检查网络连接，并重新开启广告过滤后再试。";
                }
                final String message = summary
                        + "\n\n广告测试域名：" + adDomain + "\n解析结果：" + adText
                        + "\n\n正常域名：" + safeDomain + "\n解析结果：" + safeText
                        + (adFiltered ? "\n\n判定：广告域名已被本地过滤。" : "\n\n判定：广告域名仍能解析到公网地址。");
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        new AlertDialog.Builder(SettingsActivity.this)
                                .setTitle("广告过滤自检")
                                .setMessage(message)
                                .setPositiveButton("知道了", null)
                                .show();
                    }
                });
            }
        }, "jp-dns-selfcheck").start();
    }

    private static boolean isSinkhole(InetAddress[] addresses) {
        if (addresses == null || addresses.length == 0) return true;
        for (InetAddress address : addresses) {
            if (address != null && !address.isAnyLocalAddress() && !address.isLoopbackAddress()) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasPublicAddress(InetAddress[] addresses) {
        if (addresses == null) return false;
        for (InetAddress address : addresses) {
            if (address != null && !address.isAnyLocalAddress() && !address.isLoopbackAddress()) {
                return true;
            }
        }
        return false;
    }

    private static String formatAddresses(InetAddress[] addresses) {
        if (addresses == null || addresses.length == 0) return "（无结果）";
        StringBuilder sb = new StringBuilder();
        for (InetAddress address : addresses) {
            if (address == null) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(address.getHostAddress());
        }
        return sb.length() == 0 ? "（无结果）" : sb.toString();
    }

    private void clearWhitelist() {
        Set<String> whitelist = Prefs.getWhitelist(this);
        if (whitelist.isEmpty()) {
            Ui.toast(this, "没有放行记录");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("恢复放行的应用")
                .setMessage("之前放行的 " + whitelist.size() + " 个应用会重新出现在清理列表，并重新参与可疑检查。")
                .setPositiveButton("恢复", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Prefs.clearWhitelist(SettingsActivity.this);
                        AppScanner.invalidateAll();
                        refresh();
                        Ui.toast(SettingsActivity.this, "已恢复放行记录");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showPrivacy() {
        new AlertDialog.Builder(this)
                .setTitle("隐私说明")
                .setMessage("净屏守护不收集、不上传个人信息，也不含广告、统计或崩溃上报 SDK。\n\n"
                        + "• 广告过滤：通过系统 VPN 通道在本机判断域名，只处理 DNS；未命中的域名交给当前网络或公共 DNS 解析。\n"
                        + "• 垃圾扫描：在本机读取已安装应用的名称、包名、权限和安装来源，用于风险判断，不会上传。\n"
                        + "• 无障碍：只用于退出高风险应用、取消可疑安装、关闭广告活动页，以及在你主动清理时确认系统卸载弹窗；为读取 Android 12+ 的系统安装/卸载窗口，服务按系统要求声明为辅助工具。不会记录或上传屏幕文本、密码、聊天或输入内容。\n"
                        + "• 家长密码：仅以加盐哈希保存在本机，用于防止误操作，不是高强度安全措施。\n\n"
                        + "所有设置、扫描结果和拦截记录只保存在手机本机。卸载本应用后，这些数据会随应用数据一起删除。")
                .setPositiveButton("知道了", null)
                .show();
    }

    private void showRules() {
        new AlertDialog.Builder(this)
                .setTitle("广告过滤规则来源")
                .setMessage("内置约 1.2 万个广告与追踪域名，合并自：\n\n"
                        + "• AdAway default blocklist（CC BY 3.0）\n  https://github.com/AdAway/adaway.github.io/\n"
                        + "• neoHosts basic（MIT）\n  https://github.com/neoFelhz/neohosts\n"
                        + "• Peter Lowe's Ad Servers List\n  https://pgl.yoyo.org/adservers/\n"
                        + "• 手工整理的常见国内广告网络域名（如广点通、穿山甲、百度联盟、小米/华为/OPPO/vivo 广告接口等）\n\n"
                        + "这些规则只在本机用于过滤域名，不能保证拦截所有广告。完整来源、版权与许可见应用包内 assets/NOTICE.md，以及项目中的 NOTICE.md。")
                .setPositiveButton("知道了", null)
                .show();
    }
}
