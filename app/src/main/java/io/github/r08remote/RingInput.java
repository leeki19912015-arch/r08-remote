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
    static final int TURBO_WINDOW_MS = 160;
    static final int FAST_WINDOW_MS = 240;
    static final int BALANCED_WINDOW_MS = 320;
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
    private final Runnable finishTaps = this::flushTaps;
    private final Runnable finishSwipes = this::flushSwipes;
    private int taps;
    private long lastTapTime;
    private RemoteSettings.Gesture swipe;
    private int swipes;
    private long lastSwipeTime;
    private long lastDown = -1;
    private int lastCode = -1;

    RingInput(Handler handler, Consumer<RemoteSettings.Gesture> callback,
              Predicate<RemoteSettings.Gesture> enabled, IntSupplier window) {
        this.handler = handler;
        this.callback = callback;
        this.enabled = enabled;
        this.window = window;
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
        long now = SystemClock.uptimeMillis();
        int interval = window.getAsInt();
        return (taps > 0 && now - lastTapTime < interval)
                || (swipes > 0 && now - lastSwipeTime < interval);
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
        RemoteSettings.Gesture gesture = gestureFor(event.getKeyCode());
        if (gesture == null) {
            return;
        }
        boolean samePress = lastDown == event.getDownTime() && lastCode == event.getKeyCode();
        if (event.isCanceled()) {
            if (samePress) reset();
            return;
        }
        // Count a press once, including firmware that only sends DOWN.
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() > 0 || samePress) {
            return;
        }
        if (gesture == TAP) {
            acceptTap(event);
        } else {
            acceptSwipe(event, gesture);
        }
    }

    private void acceptTap(KeyEvent event) {
        flushSwipes();
        int interval = window.getAsInt();
        if (taps > 0 && event.getEventTime() - lastTapTime >= interval) {
            flushTaps();
        }
        lastDown = event.getDownTime();
        lastCode = event.getKeyCode();
        lastTapTime = event.getEventTime();
        taps++;
        handler.removeCallbacks(finishTaps);
        if ((taps < 3 && enabled.test(TRIPLE)) || (taps == 1 && enabled.test(DOUBLE))) {
            handler.postAtTime(finishTaps, lastTapTime + interval);
        } else {
            flushTaps();
        }
    }

    private void acceptSwipe(KeyEvent event, RemoteSettings.Gesture direction) {
        flushTaps();
        if (swipes > 0 && (swipe != direction || event.getEventTime() - lastSwipeTime >= window.getAsInt())) {
            flushSwipes();
        }
        lastDown = event.getDownTime();
        lastCode = event.getKeyCode();
        swipe = direction;
        lastSwipeTime = event.getEventTime();
        swipes++;
        RemoteSettings.Gesture twice = direction == UP ? UP_DOUBLE : DOWN_DOUBLE;
        RemoteSettings.Gesture thrice = direction == UP ? UP_TRIPLE : DOWN_TRIPLE;
        if ((swipes < 3 && enabled.test(thrice)) || (swipes == 1 && enabled.test(twice))) {
            handler.removeCallbacks(finishSwipes);
            handler.postAtTime(finishSwipes, lastSwipeTime + window.getAsInt());
        } else {
            flushSwipes();
        }
    }

    void reset() {
        clearTaps();
        handler.removeCallbacks(finishSwipes);
        swipes = 0;
        swipe = null;
        lastDown = -1;
        lastCode = -1;
    }

    private void clearTaps() {
        handler.removeCallbacks(finishTaps);
        taps = 0;
    }

    private void flushTaps() {
        int count = taps;
        clearTaps();
        if (count > 0) {
            emit(count == 1 ? TAP : count == 2 ? DOUBLE : TRIPLE);
        }
    }

    private void flushSwipes() {
        handler.removeCallbacks(finishSwipes);
        int count = swipes;
        RemoteSettings.Gesture direction = swipe;
        swipe = null;
        swipes = 0;
        if (count > 0) {
            emit(count == 1 ? direction : direction == UP
                    ? (count == 2 ? UP_DOUBLE : UP_TRIPLE)
                    : (count == 2 ? DOWN_DOUBLE : DOWN_TRIPLE));
        }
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
