package io.github.r08remote;

import android.app.Activity;
import android.app.AlertDialog;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.InputDevice;
import android.view.View;
import android.view.ViewGroup;
import android.view.KeyEvent;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

public final class MainActivity extends Activity {
    private int INK, MUTED, ACCENT, SURFACE, BG, LINE, TINT, ON_ACCENT;
    private boolean dark;

    private void palette() {
        dark = settings.darkTheme();
        INK = dark ? 0xfff4f4f5 : 0xff18181b;
        MUTED = dark ? 0xffa1a1aa : 0xff52525b;
        ACCENT = dark ? 0xffc4f4e0 : 0xff16664e;
        ON_ACCENT = dark ? 0xff10231b : Color.WHITE;
        SURFACE = dark ? 0xff202124 : Color.WHITE;
        BG = dark ? 0xff101113 : 0xfff5f5f6;
        LINE = dark ? 0xff38393d : 0xffe4e4e7;
        TINT = dark ? 0xff282c2b : 0xffedf5f1;
    }
    private static final int DIAGNOSTICS_TAB = 3;
    private int tab;
    private final int[] scrollOffsets = new int[4];
    static boolean diagnosticsActive;

    private RemoteSettings settings;
    private LinearLayout content;
    private ScrollView page;
    private ListView gestureList;
    private ArrayAdapter<RingInput.GestureEvent> gestureAdapter;
    private List<RingInput.GestureEvent> shownGestures;
    private TextView latestGesture;
    private TextView latestTime;
    private Button clearLog;
    private boolean logRefreshPending;
    private final Runnable logRefresh = () -> {
        logRefreshPending = false;
        renderGestureHistory();
    };
    private TextView liveStatus;
    private TextView connectionTitle;
    private Button connectionAction;
    private boolean ringReady;
    private boolean accessibilitySetupPending;
    private static final int RECOVER_PERMISSION_REQUEST = 82;
    private static final int REGISTER_PERMISSION_REQUEST = 83;
    private static final int ENABLE_BLUETOOTH_REQUEST = 84;
    private boolean ko(){return BuildConfig.KOREAN;}
    private String tr(String korean,String english){return ko()?korean:english;}
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        public void run() {
            if (accessibilitySetupPending && RingService.active != null) {
                accessibilitySetupPending = false;
                recoverAfterAccessibility();
            }
            updateStatus();
            ui.postDelayed(this, 1000);
        }
    };
    private final android.hardware.input.InputManager.InputDeviceListener devices = new android.hardware.input.InputManager.InputDeviceListener() {
        public void onInputDeviceAdded(int id) { deviceChanged(id); }
        public void onInputDeviceRemoved(int id) { deviceChanged(id); }
        public void onInputDeviceChanged(int id) { deviceChanged(id); }
    };
    private void deviceChanged(int id) { updateStatus(); if(diagnostics) RingInput.note(Lang.text("입력 장치 변경 · ID ","Input device changed · ID ") + id); }
    private void updateStatus() {
        if (liveStatus == null) return;
        InputDevice ring = null;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (settings.matches(device)) {
                ring = device;
                break;
            }
        }
        boolean enabled = RingService.active != null;
        ringReady = enabled && ring != null;
        if (diagnostics) {
            String connection = !enabled ? tr("접근성 서비스 꺼짐", "Accessibility off")
                    : ring == null ? tr("반지 입력 장치 미감지", "Ring input not detected")
                    : tr("반지 입력 준비됨", "Ring input ready");
            liveStatus.setText(connection);
            liveStatus.setTextColor(ringReady ? ACCENT : MUTED);
            return;
        }
        com.anezium.ringhealth.RingHealthSnapshot health = RingHealthRuntime.snapshot();
        boolean paired = health != null && health.bonded;
        connectionTitle.setText(ringReady ? tr("반지 연결됨", "Ring connected")
                : !paired && ring == null ? tr("반지 등록 및 연결", "Pair and connect ring")
                : enabled ? tr("반지 연결 확인", "Connect your ring")
                : tr("접근성 설정이 필요해요", "Enable accessibility"));
        String device = ring == null ? tr("입력 장치가 감지되지 않았습니다.", "No ring input device detected.")
                : ring.getName();
        String battery = health == null || health.batteryPercent < 0 ? "" : "\n"
                + tr("반지 배터리 ", "Ring battery ") + health.batteryPercent + "%"
                + (health.batteryCharging ? tr(" · 충전 중", " · Charging") : "");
        String connection = registrationStatus(health);
        liveStatus.setText(device + (connection.isEmpty() ? "" : "\n" + connection)
                + battery + (ringReady && RingInput.lastRingInput > 0
                ? "\n" + tr("최근 제스처 · ", "Last gesture · ") + RingInput.lastGesture : ""));
        connectionAction.setText(!paired && ring == null ? tr("반지 등록 및 연결", "Pair and connect ring")
                : !enabled ? tr("접근성 설정", "Set up accessibility")
                : ringReady ? tr("반지 입력 테스트", "Test ring input")
                : tr("반지 다시 연결", "Reconnect ring"));
    }

    private String registrationStatus(com.anezium.ringhealth.RingHealthSnapshot health) {
        if (!RingHealthRuntime.hasPermissions(this)) {
            return tr("주변 기기 권한 필요", "Nearby devices permission required");
        }
        if (health == null) return "";
        return switch (health.connectionState) {
            case SCANNING -> tr("반지 검색 중 · 반지를 터치하거나 충전기에 올려 주세요",
                    "Searching · touch the ring or place it on its charger");
            case BONDING -> tr("페어링 중 · Android 연결 요청을 확인해 주세요",
                    "Pairing · confirm Android's pairing request");
            case CONNECTING_GATT, DISCOVERING_SERVICES, ENABLING_NOTIFICATIONS, INITIALIZING ->
                    tr("반지 연결 및 초기 설정 중", "Connecting and configuring ring");
            case READY -> ringReady ? "" : tr("BLE 연결 완료 · 반지 입력 및 접근성 상태 확인",
                    "BLE connected · check ring input and accessibility");
            case WAITING_FOR_WAKE -> tr("반지 깨우기 대기 · 반지를 터치하거나 다시 연결해 주세요",
                    "Waiting for ring · touch it or reconnect");
            case UNPAIRED -> tr("반지 미등록 · 등록 및 연결을 눌러 주세요",
                    "Not paired · tap Pair and connect ring");
            case DISCONNECTED_RETRYING -> tr("반지 연결 대기 중", "Waiting for ring connection");
            case FATAL_ERROR -> tr("반지 연결 실패 · 다른 링 앱 연결을 종료한 뒤 다시 시도해 주세요",
                    "Connection failed · disconnect other ring apps and retry");
        };
    }

    private boolean diagnostics;
    private final RingInput localDiagnostic = new RingInput(ui, RingInput::noteGesture,
            gesture -> settings.matchesDiagnosticGesture(gesture), () -> settings.gestureWindow());

    @Override
    protected void onCreate(Bundle state) {
        settings = new RemoteSettings(this);
        setTheme(settings.darkTheme() ? R.style.R08DarkTheme : R.style.R08LightTheme);
        super.onCreate(state);
        palette();
        if (state != null) {
            diagnostics = state.getBoolean("diagnostics");
            accessibilitySetupPending = state.getBoolean("accessibility_setup_pending");
            tab = state.getInt("tab");
            int[] savedOffsets = state.getIntArray("scroll_offsets");
            if (savedOffsets != null && savedOffsets.length == scrollOffsets.length) {
                System.arraycopy(savedOffsets, 0, scrollOffsets, 0, scrollOffsets.length);
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        rememberScroll();
        state.putBoolean("diagnostics", diagnostics);
        state.putBoolean("accessibility_setup_pending", accessibilitySetupPending);
        state.putInt("tab", tab);
        state.putIntArray("scroll_offsets", scrollOffsets);
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onResume() {
        super.onResume();
        RingHealthRuntime.uiActive(this, true);
        setDiagnosticsActive(diagnostics);
        if(RingService.active!=null)RingService.active.refreshFilter();
        RingInput.onLogChanged = () -> {
            if (gestureAdapter != null && !logRefreshPending) {
                logRefreshPending = true;
                ui.postDelayed(logRefresh, 50);
            }
        };
        render();
        getSystemService(android.hardware.input.InputManager.class).registerInputDeviceListener(devices,ui);
        ui.removeCallbacks(refresh); ui.post(refresh);
    }

    @Override
    protected void onPause() {
        rememberScroll();
        ui.removeCallbacks(refresh);
        getSystemService(android.hardware.input.InputManager.class).unregisterInputDeviceListener(devices);
        RingInput.onLogChanged = null;
        ui.removeCallbacks(logRefresh);
        logRefreshPending = false;
        setDiagnosticsActive(false);
        localDiagnostic.reset();
        RingHealthRuntime.uiActive(this, false);
        super.onPause();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (diagnostics && settings.matches(event.getDevice())) {
            RingInput.log(event);
            localDiagnostic.accept(event);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent event) {
        if(diagnostics && settings.matches(event.getDevice())) RingInput.note(Lang.text("[모션 진단] ","[Motion] ") + event.getDevice().getName() + " · " + event.getActionMasked() + " · source=" + event.getSource());
        return super.dispatchGenericMotionEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if(diagnostics && settings.matches(event.getDevice()) && event.getActionMasked()!=android.view.MotionEvent.ACTION_MOVE) { RingInput.note(Lang.text("[터치 진단] ","[Touch] ") + event.getDevice().getName() + " · " + event.getActionMasked()); return true; }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (diagnostics) {
            showDiagnostics(false);
        } else {
            super.onBackPressed();
        }
    }

    private void showDiagnostics(boolean show) {
        rememberScroll();
        localDiagnostic.reset();
        diagnostics = show;
        setDiagnosticsActive(show);
        page = null;
        render();
    }

    private static void setDiagnosticsActive(boolean active) {
        if (diagnosticsActive != active) {
            diagnosticsActive = active;
            if (RingService.active != null) {
                RingService.active.diagnosticsChanged();
            }
        }
    }

    private int visibleTab() {
        return diagnostics ? DIAGNOSTICS_TAB : tab;
    }

    private void rememberScroll() {
        if (page != null) {
            scrollOffsets[visibleTab()] = page.getScrollY();
        }
    }

    private void selectTab(int destination) {
        if (destination == DIAGNOSTICS_TAB) {
            showDiagnostics(true);
        } else if (destination != tab) {
            rememberScroll();
            tab = destination;
            page = null;
            render();
        }
    }

    private void render() {
        palette();
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(SURFACE);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        rememberScroll();
        int offset = scrollOffsets[visibleTab()];
        gestureList = null;
        gestureAdapter = null;
        liveStatus = null;
        connectionTitle = null;
        connectionAction = null;
        if (diagnostics) {
            page = null;
            renderDiagnostics();
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(20), dp(6), dp(20), dp(5));
        String title = switch (tab) {
            case 1 -> tr("제스처", "Gestures");
            case 2 -> tr("동작 목록", "Actions");
            default -> getString(R.string.app_name);
        };
        heading(header, title, 25);
        root.addView(header, -1, -2);

        page = new ScrollView(this);
        page.setFillViewport(true);
        page.setClipToPadding(false);
        LinearLayout frame = new LinearLayout(this);
        frame.setGravity(Gravity.CENTER_HORIZONTAL);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), 0, dp(16), dp(18));
        int width = getResources().getConfiguration().screenWidthDp;
        frame.addView(content, width > 0 ? dp(Math.min(620, width)) : -1, -2);
        page.addView(frame, -1, -2);
        root.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));
        addNavigation(root);
        setContentView(root);

        switch (tab) {
            case 1 -> renderGestureSettings();
            case 2 -> renderActions();
            default -> renderHome();
        }
        restoreScroll(offset);
    }

    private void addNavigation(LinearLayout root) {
        View line = new View(this);
        line.setBackgroundColor(LINE);
        root.addView(line, -1, dp(1));
        LinearLayout nav = new LinearLayout(this);
        nav.setPadding(dp(9), dp(5), dp(9), dp(5));
        nav.setBackgroundColor(SURFACE);
        String[] labels = {tr("홈", "Home"), tr("제스처", "Gestures"),
                tr("동작", "Actions"), tr("진단", "Debug"), tr("건강", "Health")};
        for (int index = 0; index < labels.length; index++) {
            int destination = index;
            boolean selected = tab == destination;
            Button button = new Button(this);
            button.setAllCaps(false);
            button.setText(labels[index]);
            button.setTextColor(selected ? ACCENT : MUTED);
            button.setTextSize(12);
            button.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
            button.setCompoundDrawablesWithIntrinsicBounds(null,
                    new NavIcon(index, selected ? ACCENT : MUTED), null, null);
            button.setCompoundDrawablePadding(dp(3));
            button.setGravity(Gravity.CENTER);
            button.setMinWidth(0);
            button.setMinimumWidth(0);
            button.setMinimumHeight(dp(54));
            button.setPadding(0, dp(5), 0, dp(5));
            button.setStateListAnimator(null);
            button.setBackground(new android.graphics.drawable.RippleDrawable(
                    ColorStateList.valueOf(0x2260917d), round(selected ? TINT : SURFACE, 17), null));
            button.setSelected(selected);
            button.setOnClickListener(view -> {
                if (destination == 4) startActivity(new Intent(this, HealthActivity.class));
                else selectTab(destination);
            });
            LinearLayout.LayoutParams item = new LinearLayout.LayoutParams(0, -1, 1);
            if (index != 0) item.setMarginStart(dp(5));
            nav.addView(button, item);
        }
        root.addView(nav, -1, -2);
    }

    private void renderHome() {
        LinearLayout setup = card();
        setup.setBackground(round(TINT, 22));
        LinearLayout hero = new LinearLayout(this);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        setup.addView(hero, -1, -2);

        android.widget.ImageView mark = new android.widget.ImageView(this);
        mark.setImageResource(R.drawable.ic_r08);
        mark.setClipToOutline(true);
        mark.setBackground(round(0xff17191b, 16));
        hero.addView(mark, dp(52), dp(52));
        LinearLayout identity = new LinearLayout(this);
        identity.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMarginStart(dp(13));
        hero.addView(identity, params);
        connectionTitle = text(identity, "", INK);
        connectionTitle.setTextSize(21);
        connectionTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        liveStatus = text(identity, "", MUTED);
        liveStatus.setTextSize(13);
        connectionAction = primary(setup, "", () -> {
            com.anezium.ringhealth.RingHealthSnapshot health = RingHealthRuntime.snapshot();
            if (!ringReady && (health == null || !health.bonded) && !hasRingInput()) {
                registerRing();
            } else if (RingService.active == null) {
                accessibilityGuide();
            } else if (ringReady) {
                showDiagnostics(true);
            } else {
                reconnectRing();
            }
        });
        updateStatus();

        LinearLayout quick = card();
        heading(quick, tr("빠른 실행", "Quick actions"), 19);
        button(quick, tr("앱 선택 창 열기", "Open app picker"), () -> {
            RingService service = RingService.active;
            if (service == null) accessibilityGuide();
            else service.openAppMenu();
        });
        button(quick, "GPT Live", () -> ChatGptVoice.launch(this));
        for (String action : List.of(RemoteSettings.CLAUDE_LIVE, RemoteSettings.BIXBY_VOICE,
                RemoteSettings.TRANSLATE_LIVE)) {
            button(quick, ActionLabels.label(this, action), () -> {
                RingService service = RingService.active;
                if (service == null) accessibilityGuide();
                else service.runAction(action);
            });
        }

        LinearLayout controls = card();
        heading(controls, tr("연결 관리", "Connection settings"), 19);
        button(controls, tr("반지 등록 및 연결", "Pair and connect ring"), this::registerRing);
        button(controls, tr("반지 다시 연결", "Reconnect ring"), this::reconnectRing);
        button(controls, tr("블루투스 설정", "Bluetooth settings"),
                () -> startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        button(controls, tr("접근성 설정", "Accessibility settings"), this::accessibilityGuide);
        gestureRow(controls, tr("입력 장치", "Input device"), selectedDeviceLabel(), this::pickDevice);
        String[] guardModes = {tr("사용 안 함", "Off"), tr("화면 꺼짐 시", "Screen off"), tr("항상", "Always")};
        gestureRow(controls, tr("기본 음악 조작 차단", "Block default music controls"),
                guardModes[settings.mediaGuardMode()], this::pickScreenOffGuard);

        LinearLayout appearance = card();
        heading(appearance, tr("화면 설정", "Appearance"), 19);
        gestureRow(appearance, tr("테마", "Theme"),
                dark ? tr("다크", "Dark") : tr("라이트", "Light"), this::pickTheme);
    }

    private void pickScreenOffGuard() {
        String[] labels = {tr("사용 안 함", "Off"), tr("화면이 꺼져 있을 때만", "Only when screen is off"), tr("항상", "Always")};
        new AlertDialog.Builder(this).setTitle(tr("기본 음악 조작 차단", "Block default music controls"))
                .setSingleChoiceItems(labels, settings.mediaGuardMode(), (dialog, index) -> {
                    dialog.dismiss();
                    if (index == 2) {
                        new AlertDialog.Builder(this)
                                .setMessage(tr("항상 사용하면 다른 이어폰의 재생 버튼에 영향을 줄 수 있습니다.",
                                        "Always may affect other headset media buttons."))
                                .setNegativeButton(tr("취소", "Cancel"), null)
                                .setPositiveButton(tr("적용", "Apply"), (d, i) -> setMediaGuardMode(2)).show();
                    } else setMediaGuardMode(index);
                }).setNegativeButton(tr("취소", "Cancel"), null).show();
    }

    private void setMediaGuardMode(int mode) {
        settings.setMediaGuardMode(mode);
        if (RingService.active != null) RingService.active.refreshMediaGuard();
        render();
    }

    private void pickTheme() {
        String[] choices = {tr("라이트", "Light"), tr("다크", "Dark")};
        new AlertDialog.Builder(this).setTitle(tr("테마", "Theme"))
                .setSingleChoiceItems(choices, dark ? 1 : 0, (dialog, index) -> {
                    boolean selectedDark = index == 1;
                    dialog.dismiss();
                    if (selectedDark != dark) {
                        settings.setDarkTheme(selectedDark);
                        if (RingService.active != null) RingService.active.resetInput();
                        recreate();
                    }
                }).setNegativeButton(tr("취소", "Cancel"), null).show();
    }

    private void renderGestureSettings() {
        LinearLayout setup = card();
        heading(setup, tr("화면 조작", "Screen controls"), 19);
        primary(setup, tr("기본 설정 복원", "Restore defaults"), this::confirmScreenControls);
        gestureRow(setup, tr("입력 간격", "Input timing"),
                timingLabel(settings.gestureWindow()) + " · " + settings.gestureWindow() + " ms", this::pickGestureTiming);

        LinearLayout swipes = card();
        heading(swipes, tr("스와이프", "Swipes"), 19);
        LinearLayout taps = card();
        heading(taps, tr("탭", "Taps"), 19);
        LinearLayout combos = card();
        heading(combos, tr("탭 + 스와이프", "Tap + swipe"), 19);
        for (RemoteSettings.Gesture gesture : RemoteSettings.Gesture.values()) {
            LinearLayout group = switch (gesture) {
                case UP, DOWN -> swipes;
                case TAP, DOUBLE, TRIPLE, QUADRUPLE -> taps;
                case TAP_UP, TAP_DOWN, DOUBLE_TAP_UP, DOUBLE_TAP_DOWN -> combos;
            };
            gestureRow(group, gesture.label, ActionLabels.label(this, settings.gesture(gesture)),
                    () -> pickAction(gesture, action -> {
                        settings.setGesture(gesture, action);
                        if (RingService.active != null) RingService.active.resetInput();
                        render();
                    }));
        }
    }

    private void renderActions() {
        LinearLayout actions = card();
        List<String> items = settings.actions();
        if (items.isEmpty()) {
            text(actions, tr("등록된 동작이 없습니다.", "No actions configured."), MUTED);
        } else {
            heading(actions, tr("등록된 동작", "Saved actions"), 19);
        }
        for (int index = 0; index < items.size(); index++) {
            int position = index;
            button(actions, ActionLabels.label(this, items.get(index)), () -> editListItem(items, position));
        }
        primary(actions, tr("동작 추가", "Add action"), () -> pickAction(null, action -> {
            items.add(action);
            saveActions(items);
        }));
        if (!items.isEmpty()) {
            button(actions, tr("동작 목록 열기", "Open action list"), () -> {
                RingService service = RingService.active;
                if (service == null) accessibilityGuide();
                else service.openMenu();
            });
        }
    }

    private void restoreScroll(int offset) {
        ScrollView rendered = page;
        rendered.post(() -> rendered.scrollTo(0, offset));
    }

    private void accessibilityGuide() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(22), dp(20), dp(22), dp(14));
        ScrollView guide = new ScrollView(this);
        guide.setBackground(round(SURFACE, 24));
        guide.addView(body, -1, -2);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(guide).create();
        heading(body, tr("접근성 활성화", "Enable accessibility"), 21);
        TextView hint = text(body, tr("1. 접근성 설정을 엽니다.\n2. 설치된 앱에서 R08을 켭니다.",
                "1. Open Accessibility settings.\n2. Enable R08 under installed apps."), MUTED);
        hint.setTextSize(14);
        guideButton(body, tr("접근성 열기", "Open accessibility"), true, () -> {
            accessibilitySetupPending = true;
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        });
        TextView restricted = text(body, tr("3. 차단되면 앱 정보 → ⋮ → 제한된 설정 허용 후 다시 접근성을 열어주세요.",
                "3. If blocked, go to App info → ⋮ → Allow restricted settings, then reopen Accessibility."), MUTED);
        restricted.setTextSize(13);
        restricted.setPadding(0, dp(16), 0, dp(2));
        guideButton(body, tr("앱 정보", "App info"), true, () -> {
            accessibilitySetupPending = true;
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + getPackageName())));
        });
        TextView battery = text(body, tr("4. 배터리 제한 해제 (필수)", "4. Remove battery restrictions (required)"), INK);
        battery.setPadding(0, dp(16), 0, dp(2));
        battery.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView batteryHint = text(body, tr("화면이 꺼져도 링 입력을 받으려면 R08의 배터리 설정에서 ‘제한 없음’을 선택하세요.",
                "For screen-off ring input, set R08 to Unrestricted in its battery settings."), MUTED);
        batteryHint.setTextSize(13);
        guideButton(body, tr("배터리 설정 열기", "Open battery settings"), true, this::openBatterySettings);
        guideButton(body, tr("닫기", "Close"), false, () -> {
            accessibilitySetupPending = false;
            dialog.dismiss();
            recoverAfterAccessibility();
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(dp(400), getResources().getDisplayMetrics().widthPixels - dp(32));
            dialog.getWindow().setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private void openBatterySettings() {
        try {
            // Android app info provides the per-app Battery page on Samsung and other devices.
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", getPackageName(), null)));
        } catch (android.content.ActivityNotFoundException first) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (android.content.ActivityNotFoundException second) {
                android.widget.Toast.makeText(this, tr("설정 → 앱 → R08 → 배터리를 열어주세요.",
                        "Open Settings → Apps → R08 → Battery."), android.widget.Toast.LENGTH_LONG).show();
            }
        }
    }

    private void guideButton(LinearLayout parent, String label, boolean primaryAction, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setTextColor(primaryAction ? ON_ACCENT : INK);
        b.setStateListAnimator(null);
        b.setBackgroundTintList(null);
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x22555555), round(primaryAction ? ACCENT : LINE, 14), null));
        b.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(50));
        params.topMargin = dp(10);
        parent.addView(b, params);
    }

    private void gestureRow(LinearLayout parent, String label, String value, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(0, dp(5), 0, dp(5));
        row.setFocusable(true);
        row.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x225c8e77), round(SURFACE, 10), null));
        row.setOnClickListener(view -> action.run());
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        text(labels, label, INK).setPadding(0, 0, 0, 0);
        TextView detail = text(labels, value, MUTED);
        detail.setTextSize(13);
        detail.setPadding(0, dp(2), 0, 0);

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(22);
        chevron.setTextColor(MUTED);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(chevron, dp(18), -2);
        parent.addView(row, -1, -2);

        View line = new View(this);
        line.setBackgroundColor(LINE);
        parent.addView(line, -1, dp(1));
    }

    private GradientDrawable round(int color,int radius) {
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private void recoverInput(){
        if(RingService.active!=null){RingService.active.resetInput();RingService.active.refreshFilter();}
        else {accessibilityGuide();return;}
        settings.setDevice("");
        RingInput.note(tr("입력 복구: 자동 감지", "Input recovery: auto detection"));
        reconnectRing();
    }
    private void showInputDevices(){
        StringBuilder out=new StringBuilder();
        for(int id:InputDevice.getDeviceIds()){InputDevice dev=InputDevice.getDevice(id);if(dev!=null)out.append(dev.getName()).append(" #").append(id).append(settings.matches(dev)?" [R08]":"").append(" / 0x").append(Integer.toHexString(dev.getSources())).append('\n');}
        new AlertDialog.Builder(this).setTitle("HID").setMessage(out.toString()).setPositiveButton(Lang.text("닫기","Close"),null).show();
    }
    private void recoverAfterAccessibility() {
        RingService service = RingService.active;
        if (service != null) {
            service.refreshFilter();
            service.refreshMediaGuard();
        }
        if (!RingHealthRuntime.hasPermissions(this)) {
            requestPermissions(RingHealthRuntime.permissions(), RECOVER_PERMISSION_REQUEST);
            return;
        }
        RingHealthRuntime.recoverConnection(this);
        updateStatus();
    }

    private boolean hasRingInput() {
        for (int id : InputDevice.getDeviceIds()) {
            if (settings.matches(InputDevice.getDevice(id))) return true;
        }
        return false;
    }

    @SuppressLint("MissingPermission")
    private void registerRing() {
        if (!RingHealthRuntime.hasPermissions(this)) {
            requestPermissions(RingHealthRuntime.permissions(), REGISTER_PERMISSION_REQUEST);
            return;
        }
        BluetoothManager manager = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) {
            android.widget.Toast.makeText(this, tr("블루투스를 지원하지 않는 기기입니다.",
                    "Bluetooth is unavailable on this device."), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (!adapter.isEnabled()) {
            try {
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), ENABLE_BLUETOOTH_REQUEST);
            } catch (android.content.ActivityNotFoundException | SecurityException error) {
                startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            }
            return;
        }
        RingHealthRuntime.registerRing(this);
        android.widget.Toast.makeText(this, tr("반지를 가까이 두고 터치하세요. 페어링 요청이 뜨면 승인하세요.",
                "Keep the ring nearby, touch it and confirm the pairing request."),
                android.widget.Toast.LENGTH_LONG).show();
        updateStatus();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ENABLE_BLUETOOTH_REQUEST && resultCode == RESULT_OK) registerRing();
    }

    private void reconnectRing() {
        if (!RingHealthRuntime.hasPermissions(this)) {
            requestPermissions(RingHealthRuntime.permissions(), 81);
            return;
        }
        RingHealthRuntime.reconnect(this);
        android.widget.Toast.makeText(this, tr("BLE 연결 요청", "BLE connection requested"), android.widget.Toast.LENGTH_SHORT).show();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 81 && RingHealthRuntime.hasPermissions(this)) reconnectRing();
        else if (requestCode == RECOVER_PERMISSION_REQUEST && RingHealthRuntime.hasPermissions(this)) recoverAfterAccessibility();
        else if (requestCode == REGISTER_PERMISSION_REQUEST) {
            if (RingHealthRuntime.hasPermissions(this)) registerRing();
            else new AlertDialog.Builder(this)
                    .setTitle(tr("주변 기기 권한 필요", "Nearby devices permission required"))
                    .setMessage(tr("반지를 검색하고 등록하려면 권한을 허용해 주세요. Android 11 이하는 위치 권한이 필요합니다.",
                            "Allow permission to find and pair the ring. Android 11 and older require location permission."))
                    .setPositiveButton(tr("앱 설정", "App settings"), (dialog, which) ->
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton(tr("닫기", "Close"), null).show();
        }
    }

    private void renderDiagnostics() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), 0, dp(16), dp(12));
        root.setBackgroundColor(BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        Button back = diagnosticButton("‹", () -> showDiagnostics(false));
        back.setTextSize(26);
        back.setContentDescription(tr("설정으로 돌아가기", "Back to settings"));
        bar.addView(back, dp(48), -2);
        TextView title = new TextView(this);
        title.setText(tr("입력 진단", "Input diagnostics"));
        title.setTextSize(20);
        title.setTextColor(INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(diagnosticButton(tr("도구", "Tools"), this::showDiagnosticTools));
        root.addView(bar, -1, -2);

        LinearLayout latest = new LinearLayout(this);
        latest.setOrientation(LinearLayout.VERTICAL);
        latest.setPadding(dp(16), dp(10), dp(16), dp(12));
        latest.setBackground(round(TINT, 18));
        liveStatus = text(latest, "", ACCENT);
        liveStatus.setTextSize(13);
        liveStatus.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        latestGesture = text(latest, "", INK);
        latestGesture.setTextSize(26);
        latestGesture.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        latestTime = text(latest, "", MUTED);
        latestTime.setTextSize(12);
        root.addView(latest, -1, -2);

        LinearLayout historyBar = new LinearLayout(this);
        historyBar.setGravity(Gravity.CENTER_VERTICAL);
        historyBar.setPadding(dp(4), dp(6), 0, 0);
        TextView historyTitle = new TextView(this);
        historyTitle.setText(tr("제스처 기록", "Gesture history"));
        historyTitle.setTextSize(16);
        historyTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        historyTitle.setTextColor(INK);
        if (android.os.Build.VERSION.SDK_INT >= 28) historyTitle.setAccessibilityHeading(true);
        historyBar.addView(historyTitle, new LinearLayout.LayoutParams(0, -2, 1));
        clearLog = diagnosticButton(tr("지우기", "Clear"), RingInput::clearLog);
        clearLog.setContentDescription(tr("진단 기록 지우기", "Clear diagnostics history"));
        historyBar.addView(clearLog);
        root.addView(historyBar, -1, -2);

        android.widget.FrameLayout history = new android.widget.FrameLayout(this);
        root.addView(history, new LinearLayout.LayoutParams(-1, 0, 1));
        gestureList = new ListView(this);
        gestureList.setDivider(new android.graphics.drawable.ColorDrawable(LINE));
        gestureList.setDividerHeight(dp(1));
        history.addView(gestureList, -1, -1);
        TextView empty = new TextView(this);
        empty.setText(tr("이전 제스처가 여기에 표시됩니다.", "Earlier gestures appear here."));
        empty.setTextColor(MUTED);
        empty.setTextSize(14);
        empty.setPadding(dp(4), dp(12), dp(4), 0);
        history.addView(empty, -1, -1);
        gestureList.setEmptyView(empty);
        gestureAdapter = new ArrayAdapter<RingInput.GestureEvent>(this, android.R.layout.simple_list_item_1) {
            @Override
            public View getView(int index, View recycled, ViewGroup parent) {
                LinearLayout row;
                if (recycled instanceof LinearLayout) {
                    row = (LinearLayout) recycled;
                } else {
                    row = new LinearLayout(MainActivity.this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(4), dp(9), dp(4), dp(9));
                    row.setMinimumHeight(dp(40));
                    TextView label = new TextView(MainActivity.this);
                    label.setTextColor(INK);
                    label.setTextSize(15);
                    row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
                    TextView time = new TextView(MainActivity.this);
                    time.setTextColor(MUTED);
                    time.setTextSize(13);
                    row.addView(time, -2, -2);
                }
                RingInput.GestureEvent entry = getItem(index);
                ((TextView) row.getChildAt(0)).setText(entry.label);
                ((TextView) row.getChildAt(1)).setText(entry.time);
                return row;
            }

            @Override public boolean isEnabled(int position) { return false; }
            @Override public boolean areAllItemsEnabled() { return false; }
        };
        gestureList.setAdapter(gestureAdapter);
        shownGestures = null;
        TextView paused = text(root, tr("동작 일시정지", "Actions paused"), MUTED);
        paused.setTextSize(12);
        paused.setGravity(Gravity.CENTER);
        setContentView(root);
        updateStatus();
        renderGestureHistory();
    }

    private Button diagnosticButton(String label, Runnable click) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(14);
        button.setTextColor(ACCENT);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setMinimumWidth(dp(48));
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setStateListAnimator(null);
        button.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x22555555),
                null, round(SURFACE, 12)));
        button.setOnClickListener(view -> click.run());
        return button;
    }

    private void showDiagnosticTools() {
        String[] labels = {
                tr("반지 다시 연결", "Reconnect ring"),
                tr("키 수신 복구", "Recover key input"),
                tr("입력 장치 목록", "Input devices"),
                tr("접근성 설정 가이드", "Accessibility setup guide"),
                tr("입력 장치 다시 선택", "Select input device"),
                tr("상세 로그 보기", "Show detailed log")
        };
        Runnable[] actions = {this::reconnectRing, this::recoverInput, this::showInputDevices,
                this::accessibilityGuide, this::pickDevice, this::showDetailedLog};
        new AlertDialog.Builder(this).setTitle(tr("진단 도구", "Diagnostic tools"))
                .setItems(labels, (dialog, index) -> actions[index].run())
                .setNegativeButton(tr("닫기", "Close"), null).show();
    }

    private void showDetailedLog() {
        List<String> entries = RingInput.logs();
        Collections.reverse(entries);
        String details = RingHealthRuntime.connectionDescription() + (entries.isEmpty() ? "" : "\n\n" + String.join("\n", entries));
        ScrollView scroll = new ScrollView(this);
        TextView text = new TextView(this);
        text.setText(details);
        text.setTextColor(INK);
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextIsSelectable(true);
        text.setPadding(dp(18), dp(10), dp(18), dp(10));
        scroll.addView(text, -1, -2);
        LinearLayout frame = new LinearLayout(this);
        frame.addView(scroll, -1, dp(Math.min(320, getResources().getConfiguration().screenHeightDp / 2)));
        new AlertDialog.Builder(this).setTitle(tr("상세 로그", "Detailed log")).setView(frame)
                .setNegativeButton(tr("닫기", "Close"), null)
                .setPositiveButton(tr("복사", "Copy"), (dialog, which) -> {
                    getSystemService(ClipboardManager.class).setPrimaryClip(
                            ClipData.newPlainText("R08 log", details));
                    android.widget.Toast.makeText(this, tr("로그를 복사했습니다", "Log copied"),
                            android.widget.Toast.LENGTH_SHORT).show();
                }).show();
    }

    private void renderGestureHistory() {
        if (gestureAdapter == null) return;
        List<RingInput.GestureEvent> entries = RingInput.gestures();
        clearLog.setEnabled(RingInput.hasLog());
        clearLog.setAlpha(clearLog.isEnabled() ? 1f : 0.45f);
        if (entries.equals(shownGestures)) return;
        shownGestures = entries;
        RingInput.GestureEvent latest = entries.isEmpty() ? null : entries.get(entries.size() - 1);
        latestGesture.setText(latest == null ? tr("반지 입력 대기 중", "Waiting for input") : latest.label);
        latestTime.setText(latest == null ? "" : tr("마지막 제스처  ·  ", "Last gesture  ·  ") + latest.time);
        int top = gestureList.getFirstVisiblePosition();
        View row = gestureList.getChildAt(0);
        int offset = row == null ? 0 : row.getTop();
        RingInput.GestureEvent anchor = (top > 0 || offset < 0) && top < gestureAdapter.getCount()
                ? gestureAdapter.getItem(top) : null;
        List<RingInput.GestureEvent> history = new ArrayList<>(entries.subList(0, Math.max(0, entries.size() - 1)));
        Collections.reverse(history);
        gestureAdapter.setNotifyOnChange(false);
        gestureAdapter.clear();
        gestureAdapter.addAll(history);
        gestureAdapter.notifyDataSetChanged();
        if (!history.isEmpty()) {
            int index = anchor == null ? 0 : history.indexOf(anchor);
            gestureList.setSelectionFromTop(index >= 0 ? index : history.size() - 1, anchor == null ? 0 : offset);
        }
    }

    private void confirmScreenControls() {
        new AlertDialog.Builder(this).setTitle(tr("기본 설정 복원", "Restore defaults"))
                .setMessage(tr("위·아래 스와이프는 화면 이동, 한 번 탭은 재생 / 일시정지, 두 번 탭은 뒤로 가기로 설정합니다.",
                        "Set up/down swipes to screen drags, single tap to Play / pause, and double tap to Back."))
                .setNegativeButton(tr("취소", "Cancel"), null)
                .setPositiveButton(tr("적용", "Apply"), (dialog, which) -> {
                    settings.applyScreenControls();
                    if (RingService.active != null) RingService.active.resetInput();
                    render();
                }).show();
    }

    private String timingLabel(int value) {
        return switch (value) {
            case RingInput.RELAXED_WINDOW_MS -> tr("여유 있게", "Relaxed");
            case RingInput.SLOW_WINDOW_MS -> tr("느리게", "Slow");
            case RingInput.EXTRA_SLOW_WINDOW_MS -> tr("매우 느리게", "Very slow");
            default -> tr("느리게", "Slow");
        };
    }

    private void pickGestureTiming() {
        int[] values = {RingInput.RELAXED_WINDOW_MS, RingInput.SLOW_WINDOW_MS, RingInput.EXTRA_SLOW_WINDOW_MS};
        String[] labels = new String[values.length];
        int selected = 1;
        for (int index = 0; index < values.length; index++) {
            labels[index] = timingLabel(values[index]) + " · " + values[index] + " ms";
            if (settings.gestureWindow() == values[index]) selected = index;
        }
        new AlertDialog.Builder(this).setTitle(tr("입력 간격", "Input timing"))
                .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                    settings.setGestureWindow(values[index]);
                    if (RingService.active != null) RingService.active.resetInput();
                    dialog.dismiss();
                    render();
                }).setNegativeButton(tr("취소", "Cancel"), null).show();
    }

    private List<InputDevice> externalDevices() {
        List<InputDevice> devices = new ArrayList<>();
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (RemoteSettings.isCandidate(device)) {
                devices.add(device);
            }
        }
        return devices;
    }

    private String selectedDeviceLabel() {
        String descriptor = settings.device();
        if (descriptor.isEmpty()) {
            return Lang.text("R08 자동 감지","Auto-detect R08");
        }
        for (InputDevice device : externalDevices()) {
            if (descriptor.equals(device.getDescriptor())) {
                return device.getName();
            }
        }
        return Lang.text("선택한 장치 연결 끊김","Selected device disconnected");
    }

    private void pickDevice() {
        List<String> labels = new ArrayList<>();
        List<String> descriptors = new ArrayList<>();
        labels.add(Lang.text("R08 자동 감지","Auto-detect R08"));
        descriptors.add("");
        for (InputDevice device : externalDevices()) {
            labels.add(device.getName() + " · " + device.getId());
            descriptors.add(device.getDescriptor());
        }
        new AlertDialog.Builder(this).setTitle(Lang.text("반지 입력 장치","Ring input device"))
                .setSingleChoiceItems(labels.toArray(new String[0]),
                        descriptors.indexOf(settings.device()), (dialog, index) -> {
                            settings.setDevice(descriptors.get(index));
                            if (RingService.active != null) {
                                RingService.active.resetInput();
                            }
                            dialog.dismiss();
                            render();
                        })
                .setNegativeButton(Lang.text("취소","Cancel"), null).show();
    }

    private void editListItem(List<String> items, int position) {
        List<String> options = new ArrayList<>();
        List<Runnable> changes = new ArrayList<>();
        if (position > 0) {
            options.add(Lang.text("위로 이동","Move up"));
            changes.add(() -> moveAction(items, position, position - 1));
        }
        if (position + 1 < items.size()) {
            options.add(Lang.text("아래로 이동","Move down"));
            changes.add(() -> moveAction(items, position, position + 1));
        }
        String label = ActionLabels.label(this, items.get(position));
        options.add(tr("목록에서 삭제", "Remove from list"));
        changes.add(() -> new AlertDialog.Builder(this)
                .setTitle(tr("목록에서 삭제할까요?", "Remove this action?"))
                .setMessage(label)
                .setNegativeButton(tr("취소", "Cancel"), null)
                .setPositiveButton(tr("삭제", "Remove"), (dialog, which) -> {
                    items.remove(position);
                    saveActions(items);
                }).show());
        new AlertDialog.Builder(this).setTitle(label)
                .setItems(options.toArray(new String[0]), (dialog, index) -> {
                    changes.get(index).run();
                })
                .setNegativeButton(Lang.text("취소","Cancel"), null).show();
    }

    private void moveAction(List<String> items, int from, int to) {
        Collections.swap(items, from, to);
        saveActions(items);
    }

    private void saveActions(List<String> items) {
        settings.setActions(items);
        if (RingService.active != null) RingService.active.resetInput();
        render();
    }

    private void pickAction(RemoteSettings.Gesture gesture, Consumer<String> callback) {
        List<String> actions = new ArrayList<>();
        if (gesture != null) {
            actions.add(RemoteSettings.NONE);
            actions.add(RemoteSettings.MENU);
            actions.add(RemoteSettings.APP_MENU);
        }
        Collections.addAll(actions, RemoteSettings.DRAG_UP, RemoteSettings.DRAG_DOWN,
                RemoteSettings.MEDIA_PLAY_PAUSE,
                RemoteSettings.FOCUS_PREVIOUS, RemoteSettings.FOCUS_NEXT, RemoteSettings.ACTIVATE,
                RemoteSettings.BACK, RemoteSettings.HOME, RemoteSettings.GPT_LIVE,
                RemoteSettings.CLAUDE_LIVE, RemoteSettings.BIXBY_VOICE, RemoteSettings.TRANSLATE_LIVE);
        List<String> labels = new ArrayList<>();
        for (String action : actions) {
            labels.add(ActionLabels.label(this, action));
        }
        labels.add(Lang.text("설치된 앱에서 선택","Choose installed app"));
        new AlertDialog.Builder(this).setTitle(gesture == null ? tr("동작 추가", "Add action") : gesture.label)
                .setSingleChoiceItems(labels.toArray(new String[0]),
                        gesture == null ? -1 : actions.indexOf(settings.gesture(gesture)), (dialog, index) -> {
                    dialog.dismiss();
                    if (index == actions.size()) {
                        pickApp(callback);
                    } else {
                        callback.accept(actions.get(index));
                    }
                })
                .setNegativeButton(Lang.text("취소","Cancel"), null).show();
    }

    private void pickApp(Consumer<String> callback) {
        List<InstalledApps.Entry> apps = InstalledApps.list(this);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(tr("설치된 앱", "Installed apps"))
                .setNegativeButton(tr("닫기", "Close"), null);
        if (apps.isEmpty()) {
            builder.setMessage(tr("선택할 수 있는 앱이 없습니다.", "No apps available.")).show();
            return;
        }
        Map<String, Integer> nameCounts = new HashMap<>();
        for (InstalledApps.Entry app : apps) {
            nameCounts.merge(app.label, 1, Integer::sum);
        }
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(8), dp(20), 0);
        EditText search = new EditText(this);
        search.setHint(tr("앱 이름 또는 패키지 검색", "Search app name or package"));
        search.setSingleLine(true);
        body.addView(search, -1, -2);
        ListView list = new ListView(this);
        body.addView(list, -1, dp(Math.min(280, getResources().getConfiguration().screenHeightDp / 3)));
        TextView empty = text(body, tr("검색 결과가 없습니다.", "No matching apps."), MUTED);
        list.setEmptyView(empty);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        List<InstalledApps.Entry> visible = new ArrayList<>();
        Consumer<String> filter = query -> {
            String term = query.trim().toLowerCase(Locale.ROOT);
            List<String> labels = new ArrayList<>();
            visible.clear();
            for (InstalledApps.Entry app : apps) {
                if (app.matches(term)) {
                    visible.add(app);
                    labels.add(nameCounts.get(app.label) == 1 ? app.label : app.label + "\n" + app.packageName);
                }
            }
            adapter.setNotifyOnChange(false);
            adapter.clear();
            adapter.addAll(labels);
            adapter.notifyDataSetChanged();
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                filter.accept(text.toString());
            }
            @Override public void afterTextChanged(Editable text) { }
        });
        filter.accept("");
        AlertDialog dialog = builder.setView(body).create();
        list.setOnItemClickListener((parent, view, position, id) -> {
            String action = visible.get(position).action();
            dialog.dismiss();
            callback.accept(action);
        });
        dialog.show();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(18));
        background.setColor(SURFACE);
        background.setStroke(dp(1),LINE);
        card.setBackground(background);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(12);
        content.addView(card, layout);
        return card;
    }

    private void heading(LinearLayout parent, String label, int size) {
        TextView title = text(parent, label, INK);
        title.setTextSize(size);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            title.setAccessibilityHeading(true);
        }
    }

    private TextView text(LinearLayout parent, String label, int color) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextColor(color);
        view.setTextSize(15);
        view.setPadding(0, dp(3), 0, dp(5));
        view.setLineSpacing(dp(2),1f);
        parent.addView(view, -1, -2);
        return view;
    }

    private Button primary(LinearLayout parent, String label, Runnable action) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextColor(ON_ACCENT);
        button.setTextSize(15);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setMinimumHeight(dp(50));
        button.setStateListAnimator(null);
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x33ffffff), round(ACCENT, 14), null));
        button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(10);
        parent.addView(button, params);
        return button;
    }

    private void button(LinearLayout parent,String label,Runnable action){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(2),dp(10),dp(2),dp(10));row.setMinimumHeight(dp(48));row.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x22555555),round(SURFACE,8),null));row.setFocusable(true);row.setOnClickListener(v->action.run());
        TextView t=new TextView(this);t.setText(label);t.setTextColor(INK);t.setTextSize(15);row.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        TextView arrow=new TextView(this);arrow.setText("›");arrow.setTextColor(MUTED);arrow.setTextSize(24);row.addView(arrow,new LinearLayout.LayoutParams(dp(20),-2));
        parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
        android.view.View line=new android.view.View(this);line.setBackgroundColor(LINE);parent.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
    }
    private final class NavIcon extends android.graphics.drawable.Drawable{
        private final int type;private final android.graphics.Paint paint=new android.graphics.Paint(3);
        NavIcon(int type,int color){this.type=type;paint.setColor(color);paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(1.8f);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);}
        public int getIntrinsicWidth(){return dp(24);}public int getIntrinsicHeight(){return dp(24);}
        public void draw(android.graphics.Canvas c){c.save();c.translate(getBounds().left,getBounds().top);c.scale(getBounds().width()/24f,getBounds().height()/24f);
            if(type==0){android.graphics.Path p=new android.graphics.Path();p.moveTo(3,10);p.lineTo(12,3);p.lineTo(21,10);p.lineTo(21,21);p.lineTo(15,21);p.lineTo(15,14);p.lineTo(9,14);p.lineTo(9,21);p.lineTo(3,21);p.close();c.drawPath(p,paint);}
            else if(type==1){c.drawLine(7,4,7,20,paint);c.drawLine(4,7,7,4,paint);c.drawLine(10,7,7,4,paint);c.drawLine(17,4,17,20,paint);c.drawLine(14,17,17,20,paint);c.drawLine(20,17,17,20,paint);}
            else if(type==2){for(int i=0;i<2;i++)for(int j=0;j<2;j++)c.drawRoundRect(3+10*i,3+10*j,11+10*i,11+10*j,2,2,paint);}
            else if(type==4){android.graphics.Path p=new android.graphics.Path();p.moveTo(12,20);p.cubicTo(10,18,3,13,3,8);p.cubicTo(3,3,9,2,12,7);p.cubicTo(15,2,21,3,21,8);p.cubicTo(21,13,14,18,12,20);p.close();c.drawPath(p,paint);}
            else {android.graphics.Path p=new android.graphics.Path();p.moveTo(2,12);p.lineTo(6,12);p.lineTo(9,5);p.lineTo(14,19);p.lineTo(17,12);p.lineTo(22,12);c.drawPath(p,paint);}c.restore();}
        public void setAlpha(int a){paint.setAlpha(a);}public void setColorFilter(android.graphics.ColorFilter f){paint.setColorFilter(f);}public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
