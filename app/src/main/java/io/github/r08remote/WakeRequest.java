package io.github.r08remote;

final class WakeRequest {
    static final long EXPIRES_AFTER_MS = 60_000L;
    static final long WINDOW_START_TIMEOUT_MS = 4_000L;

    private long sequence;
    private long pendingId;
    private long expiresAt;
    private long windowDeadline;
    private boolean windowStarted;

    long begin(long now) {
        pendingId = ++sequence;
        expiresAt = now + EXPIRES_AFTER_MS;
        windowDeadline = now + WINDOW_START_TIMEOUT_MS;
        windowStarted = false;
        return pendingId;
    }

    long current(long now) {
        if (pendingId != 0 && (now >= expiresAt || (!windowStarted && now >= windowDeadline))) {
            pendingId = 0;
        }
        return pendingId;
    }

    boolean windowStarted(long id, long now) {
        if (id == 0 || id != current(now)) return false;
        windowStarted = true;
        return true;
    }

    boolean complete(long id, long now, boolean interactive, boolean locked) {
        if (id == 0 || id != current(now) || !interactive || locked) return false;
        pendingId = 0;
        return true;
    }

    void cancel(long id) {
        if (id == pendingId) pendingId = 0;
    }

    void clear() {
        pendingId = 0;
    }
}
