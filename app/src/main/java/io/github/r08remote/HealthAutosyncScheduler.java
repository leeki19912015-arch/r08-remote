package io.github.r08remote;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import com.anezium.ringhealth.PeriodicSyncPolicy;
import com.anezium.ringhealth.RingHealthBackend;
import com.anezium.ringhealth.RingHealthSnapshot;

/** Opt-in, inexact alarms. A bounded CPU wake lock supports a due history sync. */
final class HealthAutosyncScheduler {
    static final String ACTION = "io.github.r08remote.HEALTH_AUTOSYNC";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static long scheduledAt;
    private static PowerManager.WakeLock lock;
    private static boolean syncSeen;
    private static final Runnable timeout = HealthAutosyncScheduler::finishWake;
    private HealthAutosyncScheduler() {}

    private static PendingIntent alarm(Context context) {
        return PendingIntent.getBroadcast(context, 73,
                new Intent(context, HealthAutosyncReceiver.class).setAction(ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void restore(Context context) {
        if (!RingHealthBackend.savedPeriodicSyncEnabled(context)) return;
        schedule(context, true, RingHealthBackend.savedPeriodicSyncIntervalMinutes(context),
                RingHealthBackend.ensureSavedNextPeriodicSyncAt(context));
    }

    static void onSnapshot(Context context, RingHealthSnapshot s) {
        schedule(context, s.periodicSyncEnabled, s.periodicSyncIntervalMinutes, s.nextPeriodicSyncAt);
        if (lock == null) return;
        if (s.syncing) syncSeen = true;
        if (!s.periodicSyncEnabled || (!s.scheduledSpotPending && s.activeMeasurement == null && !s.autoMeasurementSettings.updating
                && ((syncSeen && !s.syncing)
                || (!s.syncing && s.nextPeriodicSyncAt > System.currentTimeMillis() + 60_000L)))) {
            finishWake();
        }
    }

    private static void schedule(Context context, boolean enabled, int interval, long requested) {
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        if (manager == null) return;
        if (!enabled) {
            manager.cancel(alarm(context));
            scheduledAt = 0;
            return;
        }
        if (!RingHealthRuntime.hasPermissions(context)) return;
        long now = System.currentTimeMillis();
        if (!PeriodicSyncPolicy.isSupportedInterval(interval)) interval = PeriodicSyncPolicy.DEFAULT_INTERVAL_MINUTES;
        long at = requested > now ? requested : requested <= 0
                ? PeriodicSyncPolicy.deadlineAfter(now, interval)
                : scheduledAt > now ? scheduledAt : PeriodicSyncPolicy.retryDeadlineAfter(now);
        if (scheduledAt == at) return;
        try {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(context));
            scheduledAt = at;
        } catch (RuntimeException e) {
            Log.w("R08Health", "Cannot schedule health sync", e);
        }
    }

    static void fire(Context context) {
        scheduledAt = 0;
        finishWake();
        if (!RingHealthBackend.savedPeriodicSyncEnabled(context)) return;
        if (!RingHealthRuntime.hasPermissions(context)) return;
        long timeoutMs = RingHealthBackend.savedScheduledSpotEnabled(context) ? 300_000L : 120_000L;
        PowerManager power = context.getSystemService(PowerManager.class);
        if (power != null) {
            lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "r08:health-sync");
            lock.setReferenceCounted(false);
            lock.acquire(timeoutMs);
        }
        syncSeen = false;
        if (!RingHealthRuntime.beginAlarm(context)) {
            finishWake();
            return;
        }
        MAIN.postDelayed(timeout, timeoutMs);
        // A missed snapshot or interrupted process still leaves another bounded opportunity.
        restore(context);
    }

    private static void finishWake() {
        MAIN.removeCallbacks(timeout);
        if (lock != null && lock.isHeld()) lock.release();
        lock = null;
        syncSeen = false;
        RingHealthRuntime.endAlarm();
    }
}
