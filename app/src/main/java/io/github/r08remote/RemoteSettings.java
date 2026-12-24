package io.github.r08remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.InputDevice;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

final class RemoteSettings {
    private static final String TRIPLE_EXPLICIT = "triple_action_explicit";
    static final String NONE = "none";
    static final String MENU = "menu";
    static final String APP_MENU = "app_menu";
    static final String HOME = "home";
    static final String BACK = "back";
    static final String DRAG_UP = "drag_up";
    static final String DRAG_DOWN = "drag_down";
    static final String ACTIVATE = "activate";
    static final String MEDIA_PLAY_PAUSE = "media_play_pause";
    static final String FOCUS_PREVIOUS = "focus_previous";
    static final String FOCUS_NEXT = "focus_next";
    static final String GPT_LIVE = "gpt_live";
    static final String CLAUDE_LIVE = "claude_live";
    static final String TRANSLATE_LIVE = "translate_live";
    static final String BIXBY_VOICE = "bixby_voice";
    private static String migrate(String action) {
        if ("gemini_live".equals(action) || "system_assistant".equals(action)) return NONE;
        if ("click_center".equals(action)) return ACTIVATE;
        return "assist".equals(action) || "app:io.homeassistant.companion.android".equals(action) ? GPT_LIVE : action;
    }
    static final String APP_PREFIX = "app:";

    enum Gesture {
        UP(Lang.text("위로 스와이프","Swipe up"), NONE),
        DOWN(Lang.text("아래로 스와이프","Swipe down"), NONE),
        TAP(Lang.text("한 번 탭","Tap ×1"), MEDIA_PLAY_PAUSE),
        DOUBLE(Lang.text("두 번 탭","Tap ×2"), NONE),
        TRIPLE(Lang.text("세 번 탭","Tap ×3"), APP_MENU),
        QUADRUPLE(Lang.text("네 번 탭","Tap ×4"), NONE),
        TAP_UP(Lang.text("한 번 탭 + 위로","Tap ×1 + swipe up"), NONE),
        TAP_DOWN(Lang.text("한 번 탭 + 아래로","Tap ×1 + swipe down"), NONE),
        DOUBLE_TAP_UP(Lang.text("두 번 탭 + 위로","Tap ×2 + swipe up"), NONE),
        DOUBLE_TAP_DOWN(Lang.text("두 번 탭 + 아래로","Tap ×2 + swipe down"), NONE);

        final String label;
        final String defaultAction;

        Gesture(String label, String defaultAction) {
            this.label = label;
            this.defaultAction = defaultAction;
        }
    }

    private final SharedPreferences preferences;
    private final int contextUiMode;

    RemoteSettings(Context context) {
        contextUiMode = context.getResources().getConfiguration().uiMode;
        preferences = context.getSharedPreferences("remote", Context.MODE_PRIVATE);
        migrateSwipeBindings();
    }

    private void migrateSwipeBindings() {
        SharedPreferences.Editor edit = preferences.edit();
        migrateBinding(edit, "UP_DOUBLE", Gesture.TAP_UP);
        migrateBinding(edit, "DOWN_DOUBLE", Gesture.TAP_DOWN);
        migrateBinding(edit, "UP_TRIPLE", Gesture.DOUBLE_TAP_UP);
        migrateBinding(edit, "DOWN_TRIPLE", Gesture.DOUBLE_TAP_DOWN);
        edit.apply();
    }

    private void migrateBinding(SharedPreferences.Editor edit, String previous, Gesture replacement) {
        if (!preferences.contains(replacement.name()) && preferences.contains(previous)) {
            edit.putString(replacement.name(), preferences.getString(previous, NONE));
        }
    }

    String gesture(Gesture gesture) {
        // Migrate the legacy triple-tap menu to the app picker.
        String action = migrate(preferences.getString(gesture.name(), gesture.defaultAction));
        return gesture == Gesture.TRIPLE && MENU.equals(action)
                && !preferences.getBoolean(TRIPLE_EXPLICIT, false) ? APP_MENU : action;
    }

    boolean matchesDiagnosticGesture(Gesture gesture) {
        return true; // Diagnostics recognizes all ten gestures, even if unassigned.
    }

    void setGesture(Gesture gesture, String action) {
        SharedPreferences.Editor edit = preferences.edit().putString(gesture.name(), action);
        if (gesture == Gesture.TRIPLE) {
            edit.putBoolean(TRIPLE_EXPLICIT, true);
        }
        edit.apply();
    }

    List<String> actions() {
        String saved = preferences.getString("actions", null);
        if (saved == null) {
            return new ArrayList<>(Arrays.asList(HOME, BACK, GPT_LIVE, CLAUDE_LIVE));
        }
        List<String> actions = new ArrayList<>();
        try {
            JSONArray entries = new JSONArray(saved);
            for (int index = 0; index < entries.length(); index++) {
                String action=migrate(entries.getString(index));
                if (!NONE.equals(action) && (!GPT_LIVE.equals(action) || !actions.contains(action))) actions.add(action);
            }
        } catch (JSONException exception) {
            return new ArrayList<>(Arrays.asList(HOME, BACK, GPT_LIVE, CLAUDE_LIVE));
        }
        return actions;
    }

    boolean darkTheme() {
        boolean systemDark = (contextUiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        return preferences.getBoolean("dark_theme", systemDark);
    }

    void setDarkTheme(boolean dark) {
        preferences.edit().putBoolean("dark_theme", dark).apply();
    }

    int mediaGuardMode() {
        int mode = preferences.getInt("media_guard_mode", preferences.getBoolean("screen_off_guard", true) ? 1 : 0);
        return Math.max(0, Math.min(2, mode));
    }

    void setMediaGuardMode(int mode) {
        preferences.edit().putInt("media_guard_mode", mode).apply();
    }

    int gestureWindow() {
        int saved = preferences.getInt("gesture_window", RingInput.SLOW_WINDOW_MS);
        if (saved == RingInput.RELAXED_WINDOW_MS || saved == RingInput.SLOW_WINDOW_MS
                || saved == RingInput.EXTRA_SLOW_WINDOW_MS) return saved;
        // Existing short presets no longer fit the ring's physical tap/swipe timing.
        return RingInput.SLOW_WINDOW_MS;
    }

    void setGestureWindow(int milliseconds) {
        preferences.edit().putInt("gesture_window", milliseconds).apply();
    }

    void applyScreenControls() {
        preferences.edit()
                .putString(Gesture.UP.name(), DRAG_UP)
                .putString(Gesture.DOWN.name(), DRAG_DOWN)
                .putString(Gesture.TAP.name(), MEDIA_PLAY_PAUSE)
                .putString(Gesture.DOUBLE.name(), BACK)
                .apply();
    }

    void setActions(List<String> actions) {
        preferences.edit().putString("actions", new JSONArray(actions).toString()).apply();
    }

    String device() {
        return preferences.getString("device", "");
    }

    void setDevice(String descriptor) {
        preferences.edit().putString("device", descriptor).apply();
    }

    static boolean isCandidate(InputDevice device) {
        return device != null && (device.getName().toLowerCase(Locale.ROOT).contains("r08") || (!device.isVirtual()
                && (Build.VERSION.SDK_INT >= 29 ? device.isExternal() : device.getVendorId() != 0)));
    }

    boolean matches(InputDevice device) {
        if (!isCandidate(device)) {
            return false;
        }
        String selected = device();
        return selected.isEmpty() ? device.getName().toLowerCase(Locale.ROOT).contains("r08")
                : selected.equals(device.getDescriptor());
    }
}
