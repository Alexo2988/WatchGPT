package dev.m0nkeypantz.ellawearlive.wear;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Small metadata checks; the watch owner chooses when to download a full APK. */
public final class WatchUpdateJob extends JobService {
    private volatile boolean stopped;
    static void schedule(Context context) {
        JobScheduler jobs = (JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (jobs.getPendingJob(8108) == null) jobs.schedule(new JobInfo.Builder(8108, new ComponentName(context, WatchUpdateJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(6 * 60 * 60 * 1000L)
            .setPersisted(true).build());
    }
    @Override public boolean onStartJob(JobParameters params) {
        stopped = false;
        WatchUpdateManager.get(this).check(false, () -> { if (!stopped) jobFinished(params, false); });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) { stopped = true; return true; }
}
