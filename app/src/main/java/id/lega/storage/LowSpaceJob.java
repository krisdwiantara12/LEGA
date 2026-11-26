package id.lega.storage;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.text.format.Formatter;

public final class LowSpaceJob extends JobService {
    private static final int JOB_ID = 4107;
    private static final int NOTIFICATION_ID = 4108;
    private static final String CHANNEL = "lega_low_space";
    private static final long PERIOD_MS = 12L * 60 * 60 * 1000;
    private static final long MIN_GAP_MS = 24L * 60 * 60 * 1000;

    static boolean isLow(long free, long total) {
        return total > 0 && (free < 2_000_000_000L || free * 10 < total);
    }

    static void schedule(Context context, boolean enabled) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        if (!enabled) {
            scheduler.cancel(JOB_ID);
            return;
        }
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, LowSpaceJob.class))
            .setPeriodic(PERIOD_MS)
            .setPersisted(true)
            .setRequiresBatteryNotLow(true)
            .build();
        scheduler.schedule(job);
    }

    static boolean notificationsAllowed(Context context) {
        return Build.VERSION.SDK_INT < 33
            || context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED;
    }

    @Override public boolean onStartJob(JobParameters params) {
        check(this);
        return false;
    }

    @Override public boolean onStopJob(JobParameters params) { return false; }

    static void check(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("local", Context.MODE_PRIVATE);
        if (!prefs.getBoolean("lowSpaceAlert", false) || !notificationsAllowed(context)) return;
        StatFs fs = new StatFs(Environment.getDataDirectory().getAbsolutePath());
        long free = fs.getAvailableBytes(), total = fs.getTotalBytes();
        if (!isLow(free, total)) return;
        long now = System.currentTimeMillis();
        if (now - prefs.getLong("lowSpaceNotified", 0) < MIN_GAP_MS) return;

        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
            Lang.t(context, "Ruang penyimpanan hampir penuh", "Storage almost full"),
            NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(context, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap = PendingIntent.getActivity(context, 0, open,
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String left = Formatter.formatShortFileSize(context, free);
        Notification notification = new Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lega)
            .setContentTitle(Lang.t(context, "Ruang penyimpanan hampir penuh", "Storage almost full"))
            .setContentText(Lang.t(context,
                "Tersisa " + left + ". Buka Lega untuk memeriksa berkas besar dan duplikat.",
                left + " left. Open Lega to review large files and duplicates."))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build();
        manager.notify(NOTIFICATION_ID, notification);
        prefs.edit().putLong("lowSpaceNotified", now).apply();
    }
}
