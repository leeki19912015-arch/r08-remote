package io.github.r08remote;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

public final class RingService extends AccessibilityService {
    static RingService active;
    private RemoteSettings settings;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService appMenuLoader = java.util.concurrent.Executors.newSingleThreadExecutor();
    private List<String> appMenuActions;
    private boolean appMenuRequested, appMenuLoading, appMenuInvalidated;
    private final BroadcastReceiver packageChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            appMenuActions = null;
            appMenuInvalidated = appMenuLoading;
            loadAppMenu();
        }
    };
    private final FocusNavigator focusNavigator = new FocusNavigator(this);
    private final LiveActionLauncher liveActions = new LiveActionLauncher(this, handler,
            () -> active == this && canAct() && !MainActivity.diagnosticsActive);
    private final RingInput recognizer = new RingInput(handler, this::onGesture, this::gestureEnabled,
            () -> settings.gestureWindow());
    private final RingInput wakeRecognizer = new RingInput(handler, this::onWakeGesture,
            gesture -> !RemoteSettings.NONE.equals(settings.gesture(gesture)),
            () -> settings.gestureWindow());
    private final WakeRequest wakeRequest = new WakeRequest();
    private PowerManager power;
    private KeyguardManager keyguard;
    private long wakeWindowId;
    private String pendingWakeAction;
    private MediaKeyGuard mediaGuard;
    private PowerManager.WakeLock inputWakeLock;
    private long lastAcceptedDownTime = -1;
    private int lastAcceptedCode = -1;
    private int lastAcceptedDevice = Integer.MIN_VALUE;
    private boolean lastAcceptedFromMedia;
    private long lastAcceptedAt = -1;
    private static final int MAX_QUEUED_TOUCHES = 3;
    private final ArrayDeque<String> touches = new ArrayDeque<>();
    private long touchSequence, runningTouch;
    private final Runnable touchTimeout = () -> finishTouch(runningTouch, "Gesture callback timed out");
    private final ArrayDeque<String> pendingActions = new ArrayDeque<>();
    private final Runnable dispatchActions = this::dispatchPendingActions;
    private final Runnable menuTimeout = this::closeMenu;
    private WindowManager windows;
    private LinearLayout overlay;
    private ScrollView menuScroll;
    private List<String> menuActions;
    private final List<Button> menuButtons = new ArrayList<>();
    private int selected;
    private int lastDeviceId = Integer.MIN_VALUE;
    private boolean restrictedInput;
    private final Runnable awaitUnlock = this::checkWakeRequest;

    private final android.hardware.input.InputManager.InputDeviceListener inputDevices=new android.hardware.input.InputManager.InputDeviceListener(){
        public void onInputDeviceAdded(int id){deviceChanged(id,"added");}
        public void onInputDeviceRemoved(int id){deviceChanged(id,"removed");}
        public void onInputDeviceChanged(int id){deviceChanged(id,"changed");}
    };
    private boolean watching;
    private final BroadcastReceiver screenState = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                liveActions.cancel();
                // The first ring key can arrive before Android broadcasts SCREEN_OFF.
                if (!restrictedInput) {
                    cancelWakeMenu();
                    resetInput();
                }
                restrictedInput = true;
            } else {
                scheduleWakeCheck(0);
                if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                    RingHealthRuntime.screenOn(RingService.this);
                } else {
                    RingHealthRuntime.resume(RingService.this);
                }
            }
            refreshMediaGuard();
        }
    };
    private void deviceChanged(int id,String kind){
        InputDevice device=InputDevice.getDevice(id);
        if (id == lastDeviceId && ("removed".equals(kind) || settings == null
                || !settings.matches(device))) {
            resetInput();
            lastDeviceId = Integer.MIN_VALUE;
        }
        if(device!=null&&settings!=null&&settings.matches(device)){RingInput.note("HID "+kind+": "+device.getName());refreshFilter();RingHealthRuntime.resume(this);}
        refreshMediaGuard();
    }

    void refreshFilter(){
        android.accessibilityservice.AccessibilityServiceInfo info=getServiceInfo();
        if (info != null && (info.flags & android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS) == 0) {
            info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
            setServiceInfo(info);
            RingInput.note("Key filter enabled");
        }
    }

    void refreshMediaGuard() {
        if (mediaGuard == null || settings == null || power == null) return;
        boolean ringPresent = false;
        for (int id : InputDevice.getDeviceIds()) {
            if (settings.matches(InputDevice.getDevice(id))) {
                ringPresent = true;
                break;
            }
        }
        com.anezium.ringhealth.RingHealthSnapshot health = RingHealthRuntime.snapshot();
        if (health != null && health.bonded && health.gattConnected) ringPresent = true;
        int mode = settings.mediaGuardMode();
        mediaGuard.setWanted(ringPresent && (mode == 2 || (mode == 1 && !power.isInteractive())));
    }
    @Override
    protected void onServiceConnected() {
        settings = new RemoteSettings(this);
        windows = getSystemService(WindowManager.class);
        power = getSystemService(PowerManager.class);
        keyguard = getSystemService(KeyguardManager.class);
        if (inputWakeLock != null && inputWakeLock.isHeld()) inputWakeLock.release();
        inputWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "r08:gesture");
        inputWakeLock.setReferenceCounted(false);
        if (mediaGuard != null) mediaGuard.stop();
        mediaGuard = new MediaKeyGuard(this, handler, event -> handleRingKey(event, true));
        restrictedInput = !canAct();
        active = this;
        RingHealthRuntime.serviceActive(this, true);
        refreshFilter();
        if (!watching) {
            getSystemService(android.hardware.input.InputManager.class)
                    .registerInputDeviceListener(inputDevices, handler);
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            registerReceiver(screenState, filter);
            IntentFilter packages = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
            packages.addAction(Intent.ACTION_PACKAGE_REMOVED);
            packages.addAction(Intent.ACTION_PACKAGE_CHANGED);
            packages.addDataScheme("package");
            registerReceiver(packageChanges, packages);
            watching = true;
        }
        loadAppMenu();
        refreshMediaGuard();
        RingInput.note(Lang.text("접근성 서비스 연결됨","Accessibility service connected"));
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        return handleRingKey(event, false);
    }

    private boolean handleRingKey(KeyEvent event, boolean fromMediaSession) {
        InputDevice device = event.getDevice();
        if (settings == null || !settings.matches(device)) {
            if (fromMediaSession && event.getAction() == KeyEvent.ACTION_DOWN) {
                RingInput.note("MediaSession: non-ring/unknown device " + event.getDeviceId());
            }
            return false;
        }
        if (RingInput.supports(event.getKeyCode()) && event.getAction() == KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0 && !event.isCanceled()) {
            long received = SystemClock.uptimeMillis();
            if (lastAcceptedDevice == event.getDeviceId() && lastAcceptedCode == event.getKeyCode()
                    && lastAcceptedDownTime == event.getDownTime()
                    && lastAcceptedFromMedia != fromMediaSession && received - lastAcceptedAt < 150L) return true;
            lastAcceptedFromMedia = fromMediaSession;
            lastAcceptedAt = received;
            appMenuRequested = false;
            lastAcceptedDevice = event.getDeviceId();
            lastAcceptedCode = event.getKeyCode();
            lastAcceptedDownTime = event.getDownTime();
        }
        if (lastDeviceId != event.getDeviceId()) {
            InputDevice previous = InputDevice.getDevice(lastDeviceId);
            // A single R08 can expose several HID interfaces under the same name.
            if (previous == null || !previous.getName().equalsIgnoreCase(device.getName())) {
                recognizer.reset();
                wakeRecognizer.reset();
            }
            lastDeviceId = event.getDeviceId();
        }
        boolean restricted = !canAct();
        if (restricted && !restrictedInput) {
            recognizer.reset();
            touches.clear();
            clearPendingActions();
            closeMenu();
        }
        restrictedInput = restricted;
        RingInput.log(event);
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            RingHealthRuntime.ringActivity(this);
        }
        if (fromMediaSession && event.getAction() == KeyEvent.ACTION_DOWN) {
            RingInput.note("MediaSession: " + KeyEvent.keyCodeToString(event.getKeyCode()));
        }
        if (restricted || wakeRecognizer.hasPendingInput()) {
            if (RingInput.supports(event.getKeyCode())) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                        && !event.isCanceled() && !MainActivity.diagnosticsActive && inputWakeLock != null) {
                    inputWakeLock.acquire(settings.gestureWindow() + 350L);
                }
                if (!MainActivity.diagnosticsActive) wakeRecognizer.accept(event);
                return true;
            }
            return false;
        }
        wakeRecognizer.reset();
        if (RingInput.supports(event.getKeyCode())) {
            recognizer.accept(event);
            return true;
        }
        if (MainActivity.diagnosticsActive) {
            RingInput.note(Lang.text("미지원 키: ", "Unsupported key: ") + KeyEvent.keyCodeToString(event.getKeyCode()));
            return true;
        }
        return false;
    }

    private boolean gestureEnabled(RemoteSettings.Gesture gesture) {
        if (MainActivity.diagnosticsActive) {
            return settings.matchesDiagnosticGesture(gesture);
        }
        if (overlay != null) {
            return switch (gesture) {
                case UP, DOWN, TAP, DOUBLE -> true;
                default -> false;
            };
        }
        return !RemoteSettings.NONE.equals(settings.gesture(gesture));
    }

    void diagnosticsChanged() {
        if (MainActivity.diagnosticsActive) {
            cancelWakeMenu();
            resetInput();
        } else {
            recognizer.reset();
            touches.clear();
            clearPendingActions();
            closeMenu();
        }
    }

    void resetInput() {
        appMenuRequested = false;
        liveActions.cancel();
        if (inputWakeLock != null && inputWakeLock.isHeld()) inputWakeLock.release();
        touches.clear();
        clearPendingActions();
        recognizer.reset();
        wakeRecognizer.reset();
        closeMenu();
    }

    private boolean canAct() {
        return power != null && keyguard != null && power.isInteractive() && !keyguard.isKeyguardLocked();
    }

    private void onGesture(RemoteSettings.Gesture gesture) {
        RingInput.noteGesture(gesture);
        if (MainActivity.diagnosticsActive) {
            return;
        }
        if (!canAct()) return;
        if (overlay == null) {
            String action=settings.gesture(gesture);
            RingInput.note(Lang.text("할당 동작: ","Mapped action: ") + ActionLabels.label(this,action));
            runAction(action);
            return;
        }
        switch (gesture) {
            case UP -> moveSelection(-1);
            case DOWN -> moveSelection(1);
            case TAP -> choose(selected);
            case DOUBLE -> closeMenu();
            default -> { }
        }
    }

    private void onWakeGesture(RemoteSettings.Gesture gesture) {
        RingInput.noteGesture(gesture);
        if (MainActivity.diagnosticsActive) return;
        String action = settings.gesture(gesture);
        if (RemoteSettings.NONE.equals(action)) return;
        if (RemoteSettings.MEDIA_PLAY_PAUSE.equals(action)) {
            if (mediaGuard != null) mediaGuard.togglePlayback();
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (wakeRequest.current(now) != 0) {
            RingInput.note(Lang.text("이전 깨우기 요청 대기 중", "Waiting for previous wake request"));
            return;
        }
        pendingWakeAction = action;
        long id = wakeRequest.begin(now);
        RingInput.note(Lang.text("화면 꺼짐/잠금 동작: ", "Screen-off/locked action: ") + ActionLabels.label(this, action));
        if (!canAct() && !tryLaunch(new Intent(this, WakeMenuActivity.class)
                .putExtra(WakeMenuActivity.EXTRA_REQUEST, id)
                .putExtra(WakeMenuActivity.EXTRA_ACTION, ActionLabels.label(this, action))
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS))) {
            RingInput.note(Lang.text("깨우기 화면을 열지 못했습니다.", "Could not open the wake screen."));
            cancelWakeMenu();
            return;
        }
        scheduleWakeCheck(0);
    }

    private void scheduleWakeCheck(long delay) {
        handler.removeCallbacks(awaitUnlock);
        if (pendingWakeAction != null) {
            handler.postDelayed(awaitUnlock, delay);
        }
    }

    private void checkWakeRequest() {
        long id = wakeRequest.current(SystemClock.elapsedRealtime());
        if (id == 0) {
            if (pendingWakeAction != null) {
                RingInput.note(Lang.text("깨우기 요청 시간 초과", "Wake request timed out"));
                cancelWakeMenu();
            }
            return;
        }
        if (wakeWindowId != id && completeWakeRequest(id)) return;
        scheduleWakeCheck(300);
    }

    boolean hasWakeRequest(long id) {
        return id != 0 && id == wakeRequest.current(SystemClock.elapsedRealtime());
    }

    void wakeWindowVisible(long id) {
        if (wakeRequest.windowStarted(id, SystemClock.elapsedRealtime())) wakeWindowId = id;
    }

    void wakeWindowHidden(long id) {
        if (wakeWindowId == id) wakeWindowId = 0;
        scheduleWakeCheck(0);
    }

    boolean completeWakeRequest(long id) {
        if (!wakeRequest.complete(id, SystemClock.elapsedRealtime(),
                power.isInteractive(), keyguard.isKeyguardLocked())) return false;
        String action = pendingWakeAction;
        boolean wakeActivityVisible = wakeWindowId == id;
        cancelWakeMenu();
        restrictedInput = false;
        resetInput();
        refreshMediaGuard();
        handler.postDelayed(() -> {
            if (active == this && canAct() && action != null && !MainActivity.diagnosticsActive) runAction(action);
        }, wakeActivityVisible && isTouchAction(action) ? 180L : 0L);
        return true;
    }

    void cancelWakeRequest(long id) {
        if (hasWakeRequest(id)) pendingWakeAction = null;
        wakeRequest.cancel(id);
        scheduleWakeCheck(0);
    }

    private void cancelWakeMenu() {
        wakeRequest.clear();
        pendingWakeAction = null;
        wakeWindowId = 0;
        handler.removeCallbacks(awaitUnlock);
    }

    void openMenu() {
        if (settings != null) {
            openMenu(settings.actions(), Lang.text("동작", "Actions"));
        }
    }

    void openAppMenu() {
        if (settings == null || !canAct() || overlay != null) return;
        if (appMenuActions != null) {
            openMenu(appMenuActions, Lang.text("앱 선택","App picker"));
        } else {
            appMenuRequested = true;
            loadAppMenu();
        }
    }

    private void loadAppMenu() {
        if (appMenuLoading || appMenuActions != null) return;
        appMenuLoading = true;
        appMenuLoader.execute(() -> {
            List<String> actions = new ArrayList<>();
            try {
                for (InstalledApps.Entry app : InstalledApps.list(this)) actions.add(app.action());
            } catch (RuntimeException failure) {
                android.util.Log.w("R08Remote", "Cannot load installed apps", failure);
                handler.post(() -> finishAppMenuLoad(null));
                return;
            }
            handler.post(() -> finishAppMenuLoad(actions));
        });
    }

    private void finishAppMenuLoad(List<String> actions) {
        appMenuLoading = false;
        if (active != this) return;
        if (appMenuInvalidated) {
            appMenuInvalidated = false;
            loadAppMenu();
            return;
        }
        appMenuActions = actions;
        if (appMenuRequested && actions != null && !MainActivity.diagnosticsActive) openAppMenu();
        appMenuRequested = false;
    }

    private void openMenu(List<String> actions, String titleText) {
        if (!canAct() || MainActivity.diagnosticsActive || overlay != null) {
            return;
        }
        menuActions = new ArrayList<>(actions);
        if (menuActions.isEmpty()) {
            toast(Lang.text("선택할 항목이 없습니다.","Nothing to select."));
            return;
        }

        LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable panel = new android.graphics.drawable.GradientDrawable();
        boolean dark = settings.darkTheme();
        panel.setColor(dark ? 0xff202124 : 0xffffffff);
        panel.setCornerRadius(dp(28));
        frame.setBackground(panel);
        frame.setClipToOutline(true);
        int padding = dp(16);
        frame.setPadding(padding, padding, padding, padding);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            frame.setAccessibilityPaneTitle(titleText);
        }

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextSize(22);
        title.setTextColor(dark ? Color.WHITE : 0xff18181b);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        frame.addView(title);

        TextView hint = new TextView(this);
        hint.setText(Lang.text("스와이프로 이동 · 한 번 탭해 실행 · 두 번 탭해 닫기",
                "Swipe to move · Tap to open · Double tap to close"));
        hint.setTextColor(dark ? 0xffa1a1aa : 0xff52525b);
        hint.setPadding(0, dp(4), 0, dp(12));
        frame.addView(hint);

        ScrollView scroll = new ScrollView(this);
        frame.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        for (int index = 0; index < menuActions.size(); index++) {
            int position = index;
            Button row = new Button(this);
            row.setAllCaps(false);
            String label = ActionLabels.label(this, menuActions.get(index));
            row.setText(label);
            row.setContentDescription(label);
            row.setStateListAnimator(null);
            row.setElevation(0);
            row.setOnClickListener(view -> choose(position));
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16),0,dp(16),0);
            row.setMinHeight(dp(56));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1,-2);
            rowParams.bottomMargin = dp(6);
            content.addView(row,rowParams);
            String action = menuActions.get(index);
            if (action.startsWith(RemoteSettings.APP_PREFIX)) {
                try {
                    android.graphics.drawable.Drawable icon = getPackageManager().getApplicationIcon(action.substring(RemoteSettings.APP_PREFIX.length()));
                    icon.setBounds(0,0,dp(28),dp(28));
                    row.setCompoundDrawablesRelative(icon,null,null,null);
                    row.setCompoundDrawablePadding(dp(12));
                } catch (android.content.pm.PackageManager.NameNotFoundException ignored) { }
            }
            menuButtons.add(row);
        }
        Button close = new Button(this);
        close.setText(Lang.text("닫기","Close"));
        close.setStateListAnimator(null);
        close.setBackgroundTintList(android.content.res.ColorStateList.valueOf(dark ? 0xff38393d : 0xffe4e4e7));
        close.setTextColor(dark ? Color.WHITE : 0xff18181b);
        close.setOnClickListener(view -> closeMenu());
        frame.addView(close);

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                Math.max(1, Math.min(dp(380), getResources().getDisplayMetrics().widthPixels - dp(32))),
                Math.max(1, Math.min(dp(460), getResources().getDisplayMetrics().heightPixels - dp(72))),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_DIM_BEHIND,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;
        params.dimAmount = 0.36f;
        try {
            windows.addView(frame, params);
            overlay = frame;
            menuScroll = scroll;
            recognizer.reset();
            touches.clear();
            selected = 0;
            moveSelection(0);
        } catch (WindowManager.BadTokenException | SecurityException | IllegalStateException exception) {
            menuButtons.clear();
            menuActions = null;
            RingInput.note(Lang.text("목록 열기 실패: ", "Menu open failed: ") + exception);
            toast(Lang.text("동작 목록을 열 수 없습니다.","Cannot open action list."));
        }
    }

    private void moveSelection(int direction) {
        if (menuButtons.isEmpty()) return;
        boolean dark = settings.darkTheme();
        selected = Math.floorMod(selected + direction, menuButtons.size());
        for (int index = 0; index < menuButtons.size(); index++) {
            Button row = menuButtons.get(index);
            boolean current = index == selected;
            if (row.isSelected() == current && row.getTag() != null) {
                continue;
            }
            row.setTag(Boolean.TRUE);
            row.setSelected(current);
            row.setText((current ? "▶  " : "") + row.getContentDescription());
            android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
            shape.setCornerRadius(dp(16));
            shape.setColor(current ? (dark ? 0xffc4f4e0 : 0xffd9eee5) : (dark ? 0xff303134 : 0xfff4f4f5));
            row.setBackground(shape);
            row.setTextColor(current ? 0xff102b22 : (dark ? 0xfff4f4f5 : 0xff18181b));
        }
        ScrollView scroll = menuScroll;
        Button row = menuButtons.get(selected);
        scroll.post(() -> {
            if (scroll == menuScroll && row.isSelected()) {
                int top = row.getTop();
                int bottom = row.getBottom();
                if (top < scroll.getScrollY()) {
                    scroll.smoothScrollTo(0, top);
                } else if (bottom > scroll.getScrollY() + scroll.getHeight()) {
                    scroll.smoothScrollTo(0, bottom - scroll.getHeight() + dp(16));
                }
            }
        });
        handler.removeCallbacks(menuTimeout);
        handler.postDelayed(menuTimeout, 15000);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void choose(int position) {
        if (overlay == null || position >= menuActions.size()) {
            return;
        }
        String action = menuActions.get(position);
        closeMenu();
        if (canAct() && !MainActivity.diagnosticsActive) {
            runAction(action);
        }
    }

    private void closeMenu() {
        handler.removeCallbacks(menuTimeout);
        if (overlay != null) {
            windows.removeView(overlay);
            overlay = null;
            recognizer.reset();
        }
        menuScroll = null;
        menuActions = null;
        menuButtons.clear();
    }

    void runAction(String action) {
        if (!canAct()) { toast(Lang.text("잠금을 먼저 해제하세요.","Unlock your phone first.")); return; }
        if (RemoteSettings.NONE.equals(action)) return;
        appMenuRequested = false;
        liveActions.cancel();
        if (isTouchAction(action)) {
            queueTouch(action);
            return;
        }
        // Execute outside the HID callback and never overlap an injected drag with a launch/menu.
        touches.clear();
        if (pendingActions.size() >= MAX_QUEUED_TOUCHES) {
            RingInput.note("Action queue full: " + pendingActions.removeFirst());
        }
        pendingActions.addLast(action);
        handler.removeCallbacks(dispatchActions);
        handler.post(dispatchActions);
    }

    private void clearPendingActions() {
        handler.removeCallbacks(dispatchActions);
        pendingActions.clear();
    }

    private void dispatchPendingActions() {
        if (active != this || !canAct() || MainActivity.diagnosticsActive) {
            clearPendingActions();
            return;
        }
        if (runningTouch != 0 || pendingActions.isEmpty()) return;
        String action = pendingActions.removeFirst();
        RingInput.note(Lang.text("동작 실행: ", "Executing action: ") + ActionLabels.label(this, action));
        executeAction(action);
        if (!pendingActions.isEmpty()) handler.post(dispatchActions);
        else dispatchNextTouch();
    }

    private void executeAction(String action) {
        liveActions.cancel();
        switch (action) {
            case RemoteSettings.MENU -> openMenu();
            case RemoteSettings.APP_MENU -> openAppMenu();
            case RemoteSettings.HOME -> global(GLOBAL_ACTION_HOME);
            case RemoteSettings.BACK -> global(GLOBAL_ACTION_BACK);
            case RemoteSettings.MEDIA_PLAY_PAUSE -> {
                if (mediaGuard != null) mediaGuard.togglePlayback();
            }
            case RemoteSettings.GPT_LIVE -> ChatGptVoice.launch(this);
            case RemoteSettings.TRANSLATE_LIVE, RemoteSettings.BIXBY_VOICE, RemoteSettings.CLAUDE_LIVE ->
                    liveActions.launch(action);
            default -> {
                if (action.startsWith(RemoteSettings.APP_PREFIX)) {
                    String packageName = action.substring(RemoteSettings.APP_PREFIX.length());
                    if (!tryLaunch(getPackageManager().getLaunchIntentForPackage(packageName))) {
                        toast(ActionLabels.label(this, action) + Lang.text("을(를) 열 수 없습니다."," could not be opened."));
                    }
                }
            }
        }
    }

    private static boolean isTouchAction(String action) {
        return RemoteSettings.DRAG_UP.equals(action) || RemoteSettings.DRAG_DOWN.equals(action)
                || RemoteSettings.ACTIVATE.equals(action)
                || RemoteSettings.FOCUS_PREVIOUS.equals(action) || RemoteSettings.FOCUS_NEXT.equals(action);
    }

    private void queueTouch(String action) {
        if (touches.size() == MAX_QUEUED_TOUCHES) {
            touches.removeFirst();
        }
        touches.addLast(action);
        dispatchNextTouch();
    }

    private void dispatchNextTouch() {
        if (runningTouch != 0 || !pendingActions.isEmpty() || touches.isEmpty()) return;
        if (!canAct() || MainActivity.diagnosticsActive || overlay != null) {
            touches.clear();
            return;
        }
        String action = touches.removeFirst();
        if (RemoteSettings.ACTIVATE.equals(action)) {
            FocusNavigator.Result result = focusNavigator.activate();
            if (result == FocusNavigator.Result.NONE) {
                toast(Lang.text("선택할 항목이 없습니다.", "No selectable item."));
            }
            handler.post(this::dispatchNextTouch);
            return;
        }
        if (RemoteSettings.FOCUS_PREVIOUS.equals(action) || RemoteSettings.FOCUS_NEXT.equals(action)) {
            if (!focusNavigator.move(RemoteSettings.FOCUS_NEXT.equals(action))) {
                toast(Lang.text("선택할 항목이 없습니다.", "No selectable item."));
            }
            handler.post(this::dispatchNextTouch);
            return;
        }
        Rect screen = new Rect();
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            screen.set(windows.getCurrentWindowMetrics().getBounds());
        } else {
            android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
            windows.getDefaultDisplay().getRealMetrics(metrics);
            screen.set(0, 0, metrics.widthPixels, metrics.heightPixels);
        }
        float x = screen.exactCenterX();
        Path path = new Path();
        boolean up = RemoteSettings.DRAG_UP.equals(action);
        float top = screen.top + screen.height() * 0.29f;
        float bottom = screen.top + screen.height() * 0.71f;
        path.moveTo(x, up ? bottom : top);
        path.lineTo(x, up ? top : bottom);
        GestureDescription stroke = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 135))
                .build();
        long id = ++touchSequence;
        runningTouch = id;
        boolean dispatched = dispatchGesture(stroke, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription completedGesture) {
                finishTouch(id, null);
            }

            @Override
            public void onCancelled(GestureDescription cancelledGesture) {
                finishTouch(id, "Android cancelled gesture");
            }
        }, handler);
        if (dispatched) {
            handler.postDelayed(touchTimeout, 1_000L);
        } else {
            touches.clear();
            finishTouch(id, "Android rejected gesture");
            toast(Lang.text("화면 조작을 위해 접근성 서비스를 껐다 켜세요.",
                    "Turn the accessibility service off and on to enable screen controls."));
        }
    }

    private void finishTouch(long id, String failure) {
        if (id == 0 || id != runningTouch) return;
        runningTouch = 0;
        handler.removeCallbacks(touchTimeout);
        if (failure != null) RingInput.note(failure);
        if (active != this) return;
        if (!pendingActions.isEmpty()) handler.post(dispatchActions);
        else handler.post(this::dispatchNextTouch);
    }

    private void global(int action) {
        if (!performGlobalAction(action)) {
            RingInput.note(Lang.text("시스템 동작 실패: ", "Global action failed: ") + action);
            toast(Lang.text("시스템 동작을 실행할 수 없습니다.","System action failed."));
        }
    }

    private boolean tryLaunch(Intent intent) {
        if (intent != null) {
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (ActivityNotFoundException | SecurityException exception) {
                RingInput.note(Lang.text("앱 실행 실패: ", "App launch failed: ") + exception);
            }
        }
        return false;
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        resetInput();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { resetInput(); RingInput.note(Lang.text("접근성 서비스 중단 신호","Accessibility service interrupted")); }

    @Override
    public void onDestroy() {
        if (watching) {
            getSystemService(android.hardware.input.InputManager.class).unregisterInputDeviceListener(inputDevices);
            unregisterReceiver(screenState);
            unregisterReceiver(packageChanges);
            watching = false;
        }
        if (mediaGuard != null) { mediaGuard.stop(); mediaGuard = null; }
        handler.removeCallbacks(touchTimeout);
        runningTouch = 0;
        cancelWakeMenu();
        resetInput();
        if (active == this) {
            active = null;
            RingHealthRuntime.serviceActive(this, false);
        }
        appMenuLoader.shutdownNow();
        super.onDestroy();
    }
}
