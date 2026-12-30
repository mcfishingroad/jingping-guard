package com.jingping.guard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lists suspicious non-system apps, lets the family choose what to remove, and
 * walks through the system uninstall confirmation for each app. The accessibility
 * service may confirm those dialogs only during this explicitly-started session.
 */
public class CleanActivity extends Activity implements JunkAdapter.Listener {
    private static final int REQ_UNINSTALL = 3201;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService scanExecutor = Executors.newSingleThreadExecutor();

    private JunkAdapter adapter;
    private ListView listJunk;
    private ProgressBar progressScan;
    private LinearLayout emptyView;
    private TextView tvScanSummary;
    private TextView tvSelected;
    private TextView tvAutoConfirm;
    private View tvAutoConfirmPanel;
    private CheckBox cbSelectAll;
    private Button btnCleanSelected;

    private boolean scanning;
    private boolean bindingSelectAll;
    private int checkedCount;
    private int foundCount;

    private boolean inCleanup;
    private boolean waitingForResult;
    private String currentCleanupPackage;
    private List<String> cleanupQueue = new ArrayList<>();
    private int cleanupIndex;
    private int removedThisRun;

    private final Runnable reconcileRunnable = new Runnable() {
        @Override
        public void run() {
            reconcileUninstallIfNeeded();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.applySystemBars(this);
        setContentView(R.layout.activity_clean);

        Notifier.cancelRiskAlert(this);

        listJunk = (ListView) findViewById(R.id.listJunk);
        progressScan = (ProgressBar) findViewById(R.id.progressScan);
        emptyView = (LinearLayout) findViewById(R.id.emptyView);
        tvScanSummary = (TextView) findViewById(R.id.tvScanSummary);
        tvSelected = (TextView) findViewById(R.id.tvSelected);
        tvAutoConfirm = (TextView) findViewById(R.id.tvAutoConfirm);
        tvAutoConfirmPanel = findViewById(R.id.tvAutoConfirmPanel);
        cbSelectAll = (CheckBox) findViewById(R.id.cbSelectAll);
        btnCleanSelected = (Button) findViewById(R.id.btnCleanSelected);

        adapter = new JunkAdapter(this, this);
        listJunk.setAdapter(adapter);

        findViewById(R.id.btnCleanBack).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        cbSelectAll.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (bindingSelectAll) return;
                if (isChecked) {
                    adapter.selectOnlyRecommended();
                } else {
                    adapter.clearSelection();
                }
            }
        });

        btnCleanSelected.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmCleanup();
            }
        });

        scan();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateAutoConfirmHint();
        updateSelectionUi();
        // Some OEM package installers ignore EXTRA_RETURN_RESULT. Once we are
        // resumed again, reconcile from the package's installed state.
        if (inCleanup && waitingForResult) {
            handler.removeCallbacks(reconcileRunnable);
            handler.postDelayed(reconcileRunnable, 1800L);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        scanExecutor.shutdownNow();
        GuardAccessibilityService.disarmAutoUninstall();
        super.onDestroy();
    }

    private void scan() {
        if (scanning || inCleanup) return;
        scanning = true;
        checkedCount = 0;
        foundCount = 0;
        tvScanSummary.setText("正在检查已安装的应用…");
        progressScan.setVisibility(View.VISIBLE);
        listJunk.setVisibility(View.INVISIBLE);
        emptyView.setVisibility(View.GONE);
        cbSelectAll.setVisibility(View.GONE);
        tvAutoConfirmPanel.setVisibility(View.GONE);
        btnCleanSelected.setEnabled(false);
        btnCleanSelected.setText("正在检查…");

        scanExecutor.execute(new Runnable() {
            @Override
            public void run() {
                AppScanner.invalidateAll();
                final AppScanner.ScanResult result = AppScanner.scanAll(getApplicationContext());
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        scanning = false;
                        checkedCount = result.checked;
                        foundCount = result.junk.size();
                        progressScan.setVisibility(View.GONE);
                        adapter.setItems(result.junk);
                        if (foundCount > 0) {
                            listJunk.setVisibility(View.VISIBLE);
                            emptyView.setVisibility(View.GONE);
                            cbSelectAll.setVisibility(View.VISIBLE);
                        } else {
                            listJunk.setVisibility(View.GONE);
                            emptyView.setVisibility(View.VISIBLE);
                            cbSelectAll.setVisibility(View.GONE);
                        }
                        updateSummary();
                        updateAutoConfirmHint();
                        updateSelectionUi();
                    }
                });
            }
        });
    }

    private void updateSummary() {
        if (foundCount > 0) {
            tvScanSummary.setText("检查了 " + checkedCount + " 个应用（不含系统/预装），发现 " + foundCount
                    + " 个可疑应用。建议优先清理高风险应用；放行过的应用不再出现。");
        } else {
            tvScanSummary.setText("检查了 " + checkedCount
                    + " 个应用（不含系统/预装），没有发现明显可疑的应用。");
        }
    }

    private void updateAutoConfirmHint() {
        boolean visible = !scanning && foundCount > 0
                && !GuardAccessibilityService.isEnabled(this);
        tvAutoConfirmPanel.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            tvAutoConfirm.setText("自动确认还没有开启。清理时，每个应用都需要你在系统弹窗里手动点「确定」。");
        }
    }

    private void updateSelectionUi() {
        if (tvSelected == null) return;
        int selected = adapter.getSelectedCount();
        if (inCleanup) {
            tvSelected.setText("正在清理，请按系统提示操作…");
            btnCleanSelected.setEnabled(false);
            btnCleanSelected.setText("正在清理…");
            cbSelectAll.setEnabled(false);
            return;
        }
        boolean hasRecommended = adapter.getRecommendedCount() > 0;
        cbSelectAll.setEnabled(!scanning && adapter.getCount() > 0 && hasRecommended);
        cbSelectAll.setText(hasRecommended ? "全选推荐清理的应用" : "没有高风险推荐应用");
        tvSelected.setText("已选 " + selected + " 个应用");
        btnCleanSelected.setEnabled(!scanning && selected > 0);
        btnCleanSelected.setText(selected > 0 ? "清理所选（" + selected + "）" : "清理所选");
        bindingSelectAll = true;
        cbSelectAll.setChecked(adapter.isAllRecommendedSelected());
        bindingSelectAll = false;
    }

    @Override
    public void onSelectionChanged() {
        updateSelectionUi();
    }

    @Override
    public void onIgnoreRequested(final JunkApp app) {
        if (inCleanup) return;
        new AlertDialog.Builder(this)
                .setTitle("放行这个应用？")
                .setMessage("「" + app.label + "」将不再出现在可疑列表里，也不会被自动退出。你之后可以在「设置 → 恢复之前放行的应用」中恢复检查。")
                .setPositiveButton("放行", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Prefs.addWhitelist(CleanActivity.this, app.packageName);
                        AppScanner.invalidate(app.packageName);
                        adapter.removePackage(app.packageName);
                        foundCount = adapter.getCount();
                        updateSummary();
                        if (adapter.getCount() == 0) {
                            listJunk.setVisibility(View.GONE);
                            emptyView.setVisibility(View.VISIBLE);
                            cbSelectAll.setVisibility(View.GONE);
                        }
                        updateAutoConfirmHint();
                        updateSelectionUi();
                        Ui.toast(CleanActivity.this, "已放行：" + app.label);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmCleanup() {
        if (scanning || inCleanup) return;
        final List<String> selected = adapter.getSelectedPackages();
        if (selected.isEmpty()) {
            Ui.toast(this, "请先勾选要清理的应用");
            return;
        }
        StringBuilder names = new StringBuilder();
        int shown = 0;
        for (JunkApp app : adapter.getItems()) {
            if (!selected.contains(app.packageName)) continue;
            if (shown >= 5) {
                names.append(" 等");
                break;
            }
            if (shown > 0) names.append("、");
            names.append(app.label);
            shown++;
        }
        boolean auto = GuardAccessibilityService.isEnabled(this);
        String message = "即将卸载 " + selected.size() + " 个应用：\n" + names + "\n\n"
                + (auto
                ? "净屏守护会自动点系统卸载弹窗里的「确定」。"
                : "自动确认未开启，你需要在每个系统弹窗里手动点「确定」。")
                + "卸载后应用数据会一起删除。";
        new AlertDialog.Builder(this)
                .setTitle("清理所选应用")
                .setMessage(message)
                .setPositiveButton("开始卸载", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        startCleanup(selected);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void startCleanup(List<String> selected) {
        inCleanup = true;
        cleanupQueue = new ArrayList<>(selected);
        cleanupIndex = 0;
        removedThisRun = 0;
        updateSelectionUi();
        startNextUninstall();
    }

    private void startNextUninstall() {
        if (!inCleanup) return;
        if (isFinishing() || isDestroyed()) {
            inCleanup = false;
            GuardAccessibilityService.disarmAutoUninstall();
            return;
        }
        handler.removeCallbacks(reconcileRunnable);
        if (cleanupIndex >= cleanupQueue.size()) {
            finishCleanup(false, 0);
            return;
        }
        final String packageName = cleanupQueue.get(cleanupIndex);
        if (!isInstalled(packageName)) {
            removedThisRun++;
            Prefs.addStat(this, Prefs.STAT_APPS_REMOVED, 1L);
            adapter.removePackage(packageName);
            foundCount = adapter.getCount();
            cleanupIndex++;
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    startNextUninstall();
                }
            }, 200L);
            return;
        }

        currentCleanupPackage = packageName;
        if (GuardAccessibilityService.isEnabled(this)) {
            GuardAccessibilityService.armAutoUninstall();
        }
        Intent intent = new Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:" + packageName));
        intent.putExtra(Intent.EXTRA_RETURN_RESULT, true);
        waitingForResult = true;
        try {
            startActivityForResult(intent, REQ_UNINSTALL);
        } catch (ActivityNotFoundException e) {
            waitingForResult = false;
            GuardAccessibilityService.disarmAutoUninstall();
            cleanupIndex++;
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    startNextUninstall();
                }
            }, 200L);
        } catch (Exception e) {
            waitingForResult = false;
            GuardAccessibilityService.disarmAutoUninstall();
            finishCleanup(true, cleanupQueue.size() - cleanupIndex);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_UNINSTALL) return;
        handler.removeCallbacks(reconcileRunnable);
        waitingForResult = false;
        GuardAccessibilityService.disarmAutoUninstall();
        String packageName = currentCleanupPackage;
        if (packageName == null) {
            finishCleanup(true, cleanupQueue.size() - cleanupIndex);
            return;
        }
        boolean removed = !isInstalled(packageName);
        if (removed) {
            removedThisRun++;
            Prefs.addStat(this, Prefs.STAT_APPS_REMOVED, 1L);
            adapter.removePackage(packageName);
            foundCount = adapter.getCount();
            updateSummary();
            cleanupIndex++;
            if (cleanupIndex < cleanupQueue.size()) {
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        startNextUninstall();
                    }
                }, 260L);
            } else {
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        finishCleanup(false, 0);
                    }
                }, 160L);
            }
        } else {
            // The user cancelled or the system refused. Stop the batch here.
            int skipped = cleanupQueue.size() - cleanupIndex;
            finishCleanup(true, skipped);
        }
    }

    private void reconcileUninstallIfNeeded() {
        if (!inCleanup || !waitingForResult) return;
        if (isFinishing() || isDestroyed()) {
            inCleanup = false;
            waitingForResult = false;
            GuardAccessibilityService.disarmAutoUninstall();
            return;
        }
        waitingForResult = false;
        GuardAccessibilityService.disarmAutoUninstall();
        String packageName = currentCleanupPackage;
        if (packageName != null && !isInstalled(packageName)) {
            removedThisRun++;
            Prefs.addStat(this, Prefs.STAT_APPS_REMOVED, 1L);
            adapter.removePackage(packageName);
            foundCount = adapter.getCount();
            updateSummary();
            cleanupIndex++;
            if (cleanupIndex < cleanupQueue.size()) {
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        startNextUninstall();
                    }
                }, 260L);
            } else {
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        finishCleanup(false, 0);
                    }
                }, 160L);
            }
        } else {
            finishCleanup(true, cleanupQueue.size() - cleanupIndex);
        }
    }

    private void finishCleanup(boolean stoppedEarly, int skipped) {
        if (!inCleanup) return;
        inCleanup = false;
        waitingForResult = false;
        currentCleanupPackage = null;
        GuardAccessibilityService.disarmAutoUninstall();
        if (isFinishing() || isDestroyed()) return;
        updateSummary();
        updateListVisibility();
        updateAutoConfirmHint();
        updateSelectionUi();
        if (foundCount == 0) Notifier.cancelRiskAlert(this);

        StringBuilder message = new StringBuilder();
        message.append("已卸载 ").append(removedThisRun).append(" 个应用。");
        if (stoppedEarly) {
            if (skipped > 0) {
                message.append("还有 ").append(skipped).append(" 个没有继续处理，你可以稍后再清理。");
            } else {
                message.append("本次清理已提前结束。");
            }
        }
        if (foundCount > 0) {
            message.append("列表中还有 ").append(foundCount).append(" 个可疑应用。");
        }
        new AlertDialog.Builder(this)
                .setTitle("清理完成")
                .setMessage(message.toString())
                .setPositiveButton("好的", null)
                .show();
    }

    private void updateListVisibility() {
        if (scanning) return;
        if (adapter.getCount() > 0) {
            listJunk.setVisibility(View.VISIBLE);
            emptyView.setVisibility(View.GONE);
            cbSelectAll.setVisibility(View.VISIBLE);
        } else {
            listJunk.setVisibility(View.GONE);
            emptyView.setVisibility(View.VISIBLE);
            cbSelectAll.setVisibility(View.GONE);
        }
    }

    private boolean isInstalled(String packageName) {
        try {
            getPackageManager().getPackageInfo(packageName, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}
