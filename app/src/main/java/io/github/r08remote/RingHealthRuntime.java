package io.github.r08remote;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import com.anezium.ringhealth.RingHealthBackend;
import com.anezium.ringhealth.RingHealthSnapshot;
import com.anezium.ringhealth.domain.ConnectionState;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Main-thread lifecycle for the sole GATT owner. Health transport runs on its own worker. */
final class RingHealthRuntime {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<Consumer<RingHealthSnapshot>> listeners = new ArrayList<>();
    private static RemoteHealthBackend backend;
    private static RingHealthSnapshot current;
    private static Context app;
    private static boolean started, service, alarmActive;
    private static int uiOwners;
    private static long batteryAt = -240_000L, resumeAt = -1_000L;
    private static long inputActivityAt;
    private static ConnectionState previousState;
    private static PowerManager.WakeLock measurementLock;
    private static final Runnable idle = () -> {
        if (backend != null && started && !service && uiOwners == 0 && !alarmActive && !busy(current)) {
            backend.stop();
            started = false;
        }
    };

    private RingHealthRuntime() {}

    static String[] permissions() {
        if (Build.VERSION.SDK_INT >= 31) return new String[]{
                Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN};
        return new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
    }

    static boolean hasPermissions(Context context) {
        for (String permission : permissions()) {
            if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    static RemoteHealthBackend backend(Context context) {
        if (backend == null) {
            app = context.getApplicationContext();
            backend = new RemoteHealthBackend(app);
            backend.addListener(RingHealthRuntime::publish);
        }
        return backend;
    }

    static RingHealthSnapshot snapshot() { return current; }

    private static void publish(RingHealthSnapshot snapshot) {
        current = snapshot;
        updateMeasurementWakeLock(snapshot);
        HealthAutosyncScheduler.onSnapshot(app, snapshot);
        if (!busy(snapshot)) maybeIdle();
        if (previousState != snapshot.connectionState) {
            previousState = snapshot.connectionState;
            if (previousState == ConnectionState.READY) inputActivityAt = SystemClock.elapsedRealtime();
            RingInput.note("BLE: " + snapshot.connectionState.name());
            if (RingService.active != null) RingService.active.refreshMediaGuard();
        }
        for (Consumer<RingHealthSnapshot> listener : new ArrayList<>(listeners)) listener.accept(snapshot);
    }

    static void addListener(Context context, Consumer<RingHealthSnapshot> listener) {
        backend(context);
        if (!listeners.contains(listener)) listeners.add(listener);
        if (current != null) listener.accept(current);
    }

    static void removeListener(Consumer<RingHealthSnapshot> listener) {
        listeners.remove(listener);
    }

    private static boolean start(Context context) {
        if (!hasPermissions(context)) return false;
        MAIN.removeCallbacks(idle);
        RemoteHealthBackend b = backend(context);
        if (!started) {
            started = true;
            b.start();
        } else {
            b.onPermissionsChanged();
        }
        return true;
    }

    static void uiActive(Context context, boolean active) {
        if (active) {
            uiOwners++;
            if (start(context)) backend.resumePeriodicSync();
        } else {
            uiOwners = Math.max(0, uiOwners - 1);
            maybeIdle();
        }
    }

    static void serviceActive(Context context, boolean active) {
        service = active;
        if (active) recoverConnection(context);
        else maybeIdle();
    }

    private static boolean busy(RingHealthSnapshot s) {
        // Android's pairing confirmation may briefly pause the only Activity.
        // Keep the single BLE owner alive until the bounded bond attempt completes.
        return s != null && (s.connectionState == ConnectionState.BONDING
                || s.activeMeasurement != null || s.syncing || s.scheduledSpotPending || s.autoMeasurementSettings.updating);
    }

    private static void updateMeasurementWakeLock(RingHealthSnapshot s) {
        if (s.activeMeasurement != null) {
            if (measurementLock != null && measurementLock.isHeld()) return;
            PowerManager power = app.getSystemService(PowerManager.class);
            if (power != null) {
                measurementLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "r08:health-measure");
                measurementLock.setReferenceCounted(false);
                // Covers the longest measured session and bounded final-read retries.
                measurementLock.acquire(120_000L);
            }
        } else if (measurementLock != null) {
            if (measurementLock.isHeld()) measurementLock.release();
            measurementLock = null;
        }
    }

    private static void maybeIdle() {
        MAIN.removeCallbacks(idle);
        if (!service && uiOwners == 0 && !alarmActive && !busy(current)) MAIN.postDelayed(idle, 3_000L);
    }

    /** Restore a missing or paused connection without interrupting a healthy GATT session. */
    static void recoverConnection(Context context) {
        if (!start(context)) return;
        backend.resumeConnectionAttempts();
        backend.resumePeriodicSync();
    }

    static void registerRing(Context context) {
        if (!start(context)) return;
        backend.registerRing();
    }

    static void reconnect(Context context) {
        boolean wasStarted = started;
        if (!start(context)) return;
        if (wasStarted) backend.reconnect();
    }

    static void resume(Context context) {
        if (!start(context)) return;
        long now = SystemClock.elapsedRealtime();
        if (now - resumeAt >= 1_000L) {
            resumeAt = now;
            backend.resumeConnectionAttempts();
        }
    }

    static void ringActivity(Context context) {
        long now = SystemClock.elapsedRealtime();
        inputActivityAt = now;
        if (started && current != null && current.connectionState == ConnectionState.WAITING_FOR_WAKE) {
            backend.onRingInputWhileWaiting();
        }
        if (now - resumeAt >= 1_000L) resume(context);
        if (started && current != null && current.connectionState == ConnectionState.READY
                && !busy(current) && now - batteryAt >= 240_000L) {
            batteryAt = now;
            backend.requestBatteryRefresh();
        }
    }

    static void screenOn(Context context) {
        resume(context);
        if (!started || !hasPermissions(context) || current == null
                || current.connectionState != ConnectionState.READY || busy(current)) return;
        long now = SystemClock.elapsedRealtime();
        if (now - inputActivityAt < RemoteHealthBackend.TOUCH_SLEEP_MINUTES * 60_000L) return;
        inputActivityAt = now;
        backend.wakeInputAfterIdle();
    }

    static boolean beginAlarm(Context context) {
        if (!hasPermissions(context) || !RingHealthBackend.savedPeriodicSyncEnabled(context)) return false;
        alarmActive = true;
        if (!start(context)) {
            alarmActive = false;
            return false;
        }
        backend.resumeConnectionAttempts();
        backend.resumePeriodicSync();
        return true;
    }

    static void endAlarm() {
        alarmActive = false;
        maybeIdle();
    }

    static String connectionDescription() {
        RingHealthSnapshot s = current;
        if (s == null) return Lang.text("BLE 연결 대기", "Waiting for BLE");
        return "BLE: " + s.connectionState.name() + (s.batteryPercent < 0 ? "" : " · " + s.batteryPercent + "%");
    }
}
