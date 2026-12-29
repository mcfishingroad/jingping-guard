package com.jingping.guard;

import android.app.Activity;
import android.content.Intent;
import android.net.VpnService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

public class MainActivity extends Activity {
    private static final int REQ_PIN_SETTINGS = 3001;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private View heroCard;
    private TextView tvHeroBadge;
    private TextView tvHeroTitle;
    private TextView tvHeroSubtitle;
    private TextView tvHeroNote;
    private Button btnSetup;
    private TextView tvAdStatus;
    private Button btnAdAction;
    private TextView tvJunkStatus;
    private Button btnJunkAction;
    private TextView tvBootStatus;
    private Button btnBootAction;
    private TextView tvBlockedCount;
    private TextView tvJunkCount;
    private TextView tvInstallCount;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.applySystemBars(this);
        setContentView(R.layout.activity_main);

        heroCard = findViewById(R.id.heroCard);
        tvHeroBadge = (TextView) findViewById(R.id.tvHeroBadge);
        tvHeroTitle = (TextView) findViewById(R.id.tvHeroTitle);
        tvHeroSubtitle = (TextView) findViewById(R.id.tvHeroSubtitle);
        tvHeroNote = (TextView) findViewById(R.id.tvHeroNote);
        btnSetup = (Button) findViewById(R.id.btnSetup);
        tvAdStatus = (TextView) findViewById(R.id.tvAdStatus);
        btnAdAction = (Button) findViewById(R.id.btnAdAction);
        tvJunkStatus = (TextView) findViewById(R.id.tvJunkStatus);
        btnJunkAction = (Button) findViewById(R.id.btnJunkAction);
        tvBootStatus = (TextView) findViewById(R.id.tvBootStatus);
        btnBootAction = (Button) findViewById(R.id.btnBootAction);
        tvBlockedCount = (TextView) findViewById(R.id.tvBlockedCount);
        tvJunkCount = (TextView) findViewById(R.id.tvJunkCount);
        tvInstallCount = (TextView) findViewById(R.id.tvInstallCount);

        findViewById(R.id.btnSettings).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettingsProtected();
            }
        });

        View.OnClickListener openSetup = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SetupActivity.class));
            }
        };
        btnSetup.setOnClickListener(openSetup);
        btnAdAction.setOnClickListener(openSetup);
        btnJunkAction.setOnClickListener(openSetup);
        btnBootAction.setOnClickListener(openSetup);

        findViewById(R.id.btnClean).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, CleanActivity.class));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        selfHealVpn();
        refreshUi();
        Notifier.updateAccessibilityAlert(this);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /**
     * If the foreground service was killed by an aggressive OEM while the family
     * had protection enabled, opening the app should quietly restore filtering.
     * Starting the FGS is allowed here because MainActivity is in the foreground.
     */
    private void selfHealVpn() {
        if (!Prefs.isVpnDesired(this) || AdBlockVpnService.isRunning()) return;
        try {
            if (VpnService.prepare(this) == null) {
                AdBlockVpnService.startVpn(this);
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        refreshUi();
                    }
                }, 700L);
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        refreshUi();
                    }
                }, 1700L);
            }
        } catch (Exception ignored) {
        }
    }

    private void openSettingsProtected() {
        if (Prefs.isPinEnabled(this)) {
            Intent intent = new Intent(this, PinActivity.class);
            intent.putExtra(PinActivity.EXTRA_MODE, PinActivity.MODE_VERIFY);
            startActivityForResult(intent, REQ_PIN_SETTINGS);
        } else {
            startActivity(new Intent(this, SettingsActivity.class));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PIN_SETTINGS && resultCode == RESULT_OK) {
            startActivity(new Intent(this, SettingsActivity.class));
        }
    }

    private void refreshUi() {
        boolean vpnOn = AdBlockVpnService.isRunning() && Prefs.isVpnDesired(this);
        boolean accOn = GuardAccessibilityService.isEnabled(this);
        boolean batteryOk = OemHelper.isIgnoringBatteryOptimizations(this);
        boolean fullyOn = vpnOn && accOn;

        heroCard.setBackgroundResource(fullyOn ? R.drawable.bg_hero_ok : R.drawable.bg_hero_warn);
        if (fullyOn) {
            tvHeroBadge.setText("保护中");
            tvHeroTitle.setText("手机正在被保护");
            tvHeroSubtitle.setText("广告过滤和垃圾拦截都在工作，手机会更清爽。");
            btnSetup.setVisibility(View.GONE);
            tvHeroNote.setVisibility(View.VISIBLE);
            tvHeroNote.setText(batteryOk
                    ? "开机后会自动恢复保护"
                    : "建议再允许后台运行，避免系统省电时把守护关掉");
        } else {
            tvHeroBadge.setText((vpnOn || accOn) ? "进行中" : "待设置");
            tvHeroTitle.setText((vpnOn || accOn) ? "保护还没有全部开启" : "开启保护，手机会更清爽");
            if (vpnOn) {
                tvHeroSubtitle.setText("广告过滤已开启，再完成垃圾拦截，就更安心了。");
            } else if (accOn) {
                tvHeroSubtitle.setText("垃圾拦截已开启，再开启广告过滤，就更清爽了。");
            } else {
                tvHeroSubtitle.setText("跟着引导完成设置，广告过滤和垃圾拦截会一直在后台工作。");
            }
            btnSetup.setVisibility(View.VISIBLE);
            btnSetup.setText((vpnOn || accOn) ? "继续完成保护" : "开启保护");
            tvHeroNote.setVisibility(View.GONE);
        }

        showOnOff(tvAdStatus, btnAdAction, vpnOn, "去开启");
        showOnOff(tvJunkStatus, btnJunkAction, accOn, "去开启");

        boolean bootReady = batteryOk;
        if (bootReady) {
            tvBootStatus.setVisibility(View.VISIBLE);
            tvBootStatus.setText("已设置");
            btnBootAction.setVisibility(View.GONE);
        } else {
            tvBootStatus.setVisibility(View.GONE);
            btnBootAction.setVisibility(View.VISIBLE);
            btnBootAction.setText("去优化");
        }

        AdBlockVpnService.flushPendingStats();
        long ads = Prefs.getStat(this, Prefs.STAT_AD_BLOCKED)
                + Prefs.getStat(this, Prefs.STAT_POPUP_BLOCKED);
        long junk = Prefs.getStat(this, Prefs.STAT_JUNK_BLOCKED);
        long installs = Prefs.getStat(this, Prefs.STAT_INSTALL_BLOCKED);
        tvBlockedCount.setText(Ui.formatCount(ads));
        tvJunkCount.setText(Ui.formatCount(junk));
        tvInstallCount.setText(Ui.formatCount(installs));
    }

    private static void showOnOff(TextView status, Button action, boolean on, String actionText) {
        if (on) {
            status.setText("已开启");
            status.setVisibility(View.VISIBLE);
            action.setVisibility(View.GONE);
        } else {
            status.setVisibility(View.GONE);
            action.setText(actionText);
            action.setVisibility(View.VISIBLE);
        }
    }
}
