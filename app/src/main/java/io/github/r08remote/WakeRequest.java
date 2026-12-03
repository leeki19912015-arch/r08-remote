package io.github.r08remote;

final class WakeRequest {
    static final long EXPIRES_AFTER_MS = 60_000L;

    private long sequence;
    private long pendingId;
    private long expiresAt;

    long begin(long now) {
        pendingId = ++sequence;
        expiresAt = now + EXPIRES_AFTER_MS;
        return pendingId;
    }

    long current(long now) {
        if (pendingId != 0 && now >= expiresAt) {
            pendingId = 0;
        }
        return pendingId;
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
