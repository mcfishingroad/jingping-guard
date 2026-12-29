package com.jingping.guard;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** A low-frequency periodic check in case a junk app slips in without an event. */
public class GuardJobService extends JobService {
    private static final int JOB_ID = 7301;
    private static final long PERIOD_MS = 12L * 60L * 60L * 1000L;

    public static void schedule(Context context) {
        try {
            JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) return;
            for (JobInfo existing : scheduler.getAllPendingJobs()) {
                if (existing.getId() == JOB_ID) return;
            }
            JobInfo job = new JobInfo.Builder(JOB_ID,
                    new ComponentName(context, GuardJobService.class))
                    .setPeriodic(PERIOD_MS)
                    .setPersisted(true)
                    .build();
            scheduler.schedule(job);
        } catch (Exception ignored) {
        }
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    AppScanner.invalidateAll();
                    AppScanner.ScanResult result = AppScanner.scanAll(app);
                    int count = result.junk.size();
                    Prefs.setLastScan(app, System.currentTimeMillis());
                    int lastCount = Prefs.getLastRiskAlertCount(app);
                    if (count > 0) {
                        if (count != lastCount) {
                            Notifier.notifyRiskCount(app, count);
                        }
                        Prefs.setLastRiskAlertCount(app, count);
                    } else {
                        Prefs.setLastRiskAlertCount(app, 0);
                        Notifier.cancelRiskAlert(app);
                    }
                } catch (Exception ignored) {
                } finally {
                    jobFinished(params, false);
                }
            }
        }, "jp-periodic-scan").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
