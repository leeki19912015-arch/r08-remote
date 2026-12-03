package io.github.r08remote;

import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

import static io.github.r08remote.RemoteSettings.Gesture.*;

final class RingInput {
    private static final int MAX_LOG_ENTRIES = 100;
    private static final int MAX_GESTURES = 12;
    static final int RELAXED_WINDOW_MS = 420;
    static final int SLOW_WINDOW_MS = 550;
    static final int EXTRA_SLOW_WINDOW_MS = 700;

    // Logging and recognition both run on the app's main thread.
    private static final SimpleDateFormat LOG_TIME = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault());
    private static final SimpleDateFormat GESTURE_TIME = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
    private static final ArrayDeque<String> LOG = new ArrayDeque<>();
    private static final ArrayDeque<GestureEvent> GESTURES = new ArrayDeque<>();

    static final class GestureEvent {
        final String label;
        final String time;

        GestureEvent(String label, String time) {
            this.label = label;
            this.time = time;
        }
    }
    static Runnable onLogChanged;
    static long lastRingInput;
    static int ringEvents;
    static String lastGesture = Lang.text("아직 없음", "None");

    private final Handler handler;
    private final Consumer<RemoteSettings.Gesture> callback;
    private final Predicate<RemoteSettings.Gesture> enabled;
    private final IntSupplier window;
    private final GestureSequence sequence;
    private final Runnable finishTaps = this::flushSequence;
    private long lastDown = -1;
    private int lastCode = -1;
    private long lastReceivedAt = -1;
    private boolean pressReleased = true;

    RingInput(Handler handler, Consumer<RemoteSettings.Gesture> callback,
              Predicate<RemoteSettings.Gesture> enabled, IntSupplier window) {
        this.handler = handler;
        this.callback = callback;
        this.enabled = enabled;
        this.window = window;
        sequence = new GestureSequence(enabled, this::emit);
    }

    static void note(String message) {
        if (LOG.size() >= MAX_LOG_ENTRIES) {
            LOG.removeFirst();
        }
        LOG.addLast(LOG_TIME.format(new Date()) + "  " + message);
        notifyLog();
    }

    static boolean isTapKey(int keyCode) {
        return gestureFor(keyCode) == TAP;
    }

    boolean hasPendingInput() {
        return sequence.hasPending();
    }

    static boolean supports(int keyCode) {
        return gestureFor(keyCode) != null;
    }

    static void log(KeyEvent event) {
        lastRingInput = SystemClock.elapsedRealtime();
        ringEvents++;
        String device = event.getDevice() == null ? "unknown" : event.getDevice().getName();
        note(device + " · " + KeyEvent.keyCodeToString(event.getKeyCode()) + " · "
                + keyAction(event.getAction()) + " · "
                + (event.getEventTime() - event.getDownTime()) + " ms"
                + (event.isCanceled() ? Lang.text(" · 취소", " · Canceled") : "")
                + (event.getRepeatCount() > 0 ? Lang.text(" · 반복 ", " · Repeat ") + event.getRepeatCount() : ""));
    }

    private static String keyAction(int action) {
        return switch (action) {
            case KeyEvent.ACTION_DOWN -> "DOWN";
            case KeyEvent.ACTION_UP -> "UP";
            default -> String.valueOf(action);
        };
    }

    static boolean hasLog() {
        return !LOG.isEmpty();
    }

    static List<String> logs() {
        return new ArrayList<>(LOG);
    }

    static List<GestureEvent> gestures() {
        return new ArrayList<>(GESTURES);
    }

    static void noteGesture(RemoteSettings.Gesture gesture) {
        lastGesture = gesture.label;
        if (GESTURES.size() == MAX_GESTURES) {
            GESTURES.removeFirst();
        }
        GESTURES.addLast(new GestureEvent(gesture.label, GESTURE_TIME.format(new Date())));
        note(Lang.text("제스처: ", "Gesture: ") + gesture.label);
    }

    static void clearLog() {
        LOG.clear();
        GESTURES.clear();
        ringEvents = 0;
        lastRingInput = 0;
        lastGesture = Lang.text("아직 없음", "None");
        notifyLog();
    }

    private static void notifyLog() {
        if (onLogChanged != null) {
            onLogChanged.run();
        }
    }

    void accept(KeyEvent event) {
        accept(event, SystemClock.uptimeMillis());
    }

    void accept(KeyEvent event, long now) {
        RemoteSettings.Gesture gesture = gestureFor(event.getKeyCode());
        if (gesture == null) {
            return;
        }
        boolean samePress = lastDown == event.getDownTime() && lastCode == event.getKeyCode();
        if (event.isCanceled()) {
            if (samePress) reset();
            return;
        }
        if (event.getAction() == KeyEvent.ACTION_UP) {
            if (lastCode == event.getKeyCode()) pressReleased = true;
            return;
        }
        // Use receipt time, as upstream does; delayed or reused HID timestamps are unreliable.
        boolean duplicate = samePress && event.getDownTime() > 0 && !pressReleased && now - lastReceivedAt < 75L;
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() > 0 || duplicate) {
            return;
        }
        lastDown = event.getDownTime();
        lastCode = event.getKeyCode();
        lastReceivedAt = now;
        pressReleased = false;
        handler.removeCallbacks(finishTaps);
        sequence.accept(gesture, now, window.getAsInt());
        if (sequence.hasPending()) {
            handler.postAtTime(finishTaps, sequence.deadline());
        }
    }

    private void flushSequence() {
        sequence.flush();
    }

    void reset() {
        handler.removeCallbacks(finishTaps);
        sequence.reset();
        lastDown = -1;
        lastCode = -1;
        lastReceivedAt = -1;
        pressReleased = true;
    }

    private void emit(RemoteSettings.Gesture gesture) {
        if (enabled.test(gesture)) {
            callback.accept(gesture);
        } else {
            note(Lang.text("할당되지 않은 제스처: ", "Unassigned gesture: ") + gesture.label);
        }
    }

    private static RemoteSettings.Gesture gestureFor(int keyCode) {
        return switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_VOLUME_UP -> RemoteSettings.Gesture.UP;
            case KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN -> RemoteSettings.Gesture.DOWN;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
                    KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_SPACE
                    -> RemoteSettings.Gesture.TAP;
            default -> null;
        };
    }
}
