package io.github.r08remote;

import java.util.function.Consumer;
import java.util.function.Predicate;

import io.github.r08remote.RemoteSettings.Gesture;
import static io.github.r08remote.RemoteSettings.Gesture.*;

/** Pure tap-prefix recognizer shared by normal, diagnostic and wake input. */
final class GestureSequence {
    private final Predicate<Gesture> enabled;
    private final Consumer<Gesture> emit;
    static final long TAP_BOUNCE_MS = 75L;
    static final int COMBO_EXTRA_MS = 150;
    private int taps;
    private long deadline = -1L;
    private long lastTapAt = -1L;

    GestureSequence(Predicate<Gesture> enabled, Consumer<Gesture> emit) {
        this.enabled = enabled;
        this.emit = emit;
    }

    boolean hasPending() { return taps > 0; }
    long deadline() { return deadline; }

    void accept(Gesture input, long now, int windowMs) {
        // A late input never becomes part of an expired prefix, even if its timer
        // has not run yet. Receipt timestamps (uptime) match Handler scheduling.
        if (input == TAP && lastTapAt >= 0 && now - lastTapAt < TAP_BOUNCE_MS) return;
        if (hasPending() && now >= deadline) flush();
        if (input == TAP) {
            lastTapAt = now;
            taps++;
            if (canExtend(taps)) {
                deadline = now + waitFor(taps, windowMs);
            } else {
                flush();
            }
            return;
        }
        if (input != UP && input != DOWN) return;
        Gesture combo = taps == 1 ? (input == UP ? TAP_UP : TAP_DOWN)
                : taps == 2 ? (input == UP ? DOUBLE_TAP_UP : DOUBLE_TAP_DOWN) : null;
        if (combo != null && enabled.test(combo)) {
            clearPrefix(); // Suppress the pending tap action and ordinary swipe.
            emit.accept(combo);
        } else {
            flush();
            emit.accept(input);
        }
    }

    private long waitFor(int count, int windowMs) {
        boolean combo = count == 1
                ? enabled.test(TAP_UP) || enabled.test(TAP_DOWN) || enabled.test(DOUBLE_TAP_UP) || enabled.test(DOUBLE_TAP_DOWN)
                : count == 2 && (enabled.test(DOUBLE_TAP_UP) || enabled.test(DOUBLE_TAP_DOWN));
        return combo ? Math.max(500L, (long) windowMs + COMBO_EXTRA_MS) : Math.max(1, windowMs);
    }

    private boolean canExtend(int count) {
        if (count >= 4) return false;
        if (enabled.test(QUADRUPLE)) return true;
        if (count <= 2 && enabled.test(TRIPLE)) return true;
        if (count <= 2 && (enabled.test(DOUBLE_TAP_UP) || enabled.test(DOUBLE_TAP_DOWN))) return true;
        return count == 1 && (enabled.test(DOUBLE) || enabled.test(TAP_UP) || enabled.test(TAP_DOWN));
    }

    void flush() {
        int count = taps;
        clearPrefix();
        if (count > 0) {
            emit.accept(switch (count) {
                case 1 -> TAP;
                case 2 -> DOUBLE;
                case 3 -> TRIPLE;
                default -> QUADRUPLE;
            });
        }
    }

    private void clearPrefix() {
        taps = 0;
        deadline = -1L;
    }

    void reset() {
        clearPrefix();
        lastTapAt = -1L;
    }
}
