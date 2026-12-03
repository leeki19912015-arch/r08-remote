package io.github.r08remote;

import android.app.Activity;
import android.app.AlertDialog;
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
    private int INK, MUTED, ACCENT, SURFACE, BG, LINE;
    private boolean dark;
    private void palette(){dark=(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES; INK=dark?0xfff3f4f6:0xff18181b; MUTED=dark?0xffa1a1aa:0xff62626b; ACCENT=dark?0xffb5e4d0:0xff135c46; SURFACE=dark?0xff202124:0xffffffff; BG=dark?0xff101113:0xfff6f6f7; LINE=dark?0xff36373b:0xffe5e5e9; }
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
    private boolean ko(){return BuildConfig.KOREAN;}
    private String tr(String korean,String english){return ko()?korean:english;}
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable refresh = new Runnable() { public void run() { updateStatus(); ui.postDelayed(this,1000); } };
    private final android.hardware.input.InputManager.InputDeviceListener devices = new android.hardware.input.InputManager.InputDeviceListener() {
        public void onInputDeviceAdded(int id) { deviceChanged(id); }
        public void onInputDeviceRemoved(int id) { deviceChanged(id); }
        public void onInputDeviceChanged(int id) { deviceChanged(id); }
    };
    private void deviceChanged(int id) { updateStatus(); if(diagnostics) RingInput.note(Lang.text("입력 장치 변경 · ID ","Input device changed · ID ") + id); }
    private void updateStatus() {
        if(liveStatus==null) return;
        int count=0;
        for(int id:InputDevice.getDeviceIds()) if(settings.matches(InputDevice.getDevice(id))) count++;
        long age=RingInput.lastRingInput==0?-1:(android.os.SystemClock.elapsedRealtime()-RingInput.lastRingInput)/1000;
        boolean enabled=RingService.active!=null;
        if(connectionTitle!=null){connectionTitle.setText(enabled&&count>0?tr("연결됨","Connected"):tr("연결 확인","Check connection"));connectionTitle.setTextColor(enabled&&count>0?ACCENT:MUTED);}
        String service = tr("접근성 ", "Accessibility ") + (enabled ? tr("켜짐", "on") : tr("꺼짐", "off"));
        String lastInput = age < 0 ? tr("없음", "None") : age + tr("초 전", "s ago");
        if (diagnostics) {
            String connection = !enabled ? tr("접근성 서비스 꺼짐", "Accessibility off")
                    : count == 0 ? tr("반지 입력 장치 미감지", "Ring input not detected")
                    : tr("반지 입력 준비됨", "Ring input ready");
            liveStatus.setText(connection);
            liveStatus.setTextColor(enabled && count > 0 ? ACCENT : MUTED);
        } else {
            liveStatus.setText(service + "\nHID  ·  " + count
                    + "\n" + tr("최근 입력", "Last input") + "  ·  " + lastInput + "  /  " + RingInput.ringEvents
                    + "\n" + tr("제스처", "Gesture") + "  ·  " + RingInput.lastGesture);
        }
    }
    private boolean diagnostics;
    private final RingInput localDiagnostic = new RingInput(ui, RingInput::noteGesture,
            gesture -> settings.matchesDiagnosticGesture(gesture), () -> settings.gestureWindow());

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        palette();
        settings = new RemoteSettings(this);
        if (state != null) {
            diagnostics = state.getBoolean("diagnostics");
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
        state.putInt("tab", tab);
        state.putIntArray("scroll_offsets", scrollOffsets);
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onResume() {
        super.onResume();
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
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        rememberScroll();
        int offset = scrollOffsets[visibleTab()];
        gestureList = null;
        gestureAdapter = null;
        liveStatus = null;
        connectionTitle = null;
        if (diagnostics) {
            page = null;
            renderDiagnostics();
            return;
        }
        page = new ScrollView(this);
        page.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(16));
        page.addView(content);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.addView(page,new LinearLayout.LayoutParams(-1,0,1));
        if (!diagnostics) {
            LinearLayout nav = new LinearLayout(this);
            nav.setPadding(dp(12),dp(6),dp(12),dp(8));
            nav.setBackgroundColor(SURFACE);
            android.view.View line=new android.view.View(this);line.setBackgroundColor(LINE);root.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
            String[] labels = {tr("홈","Home"),tr("제스처","Gestures"),tr("동작","Actions"),tr("진단","Debug")};
            for (int i=0;i<labels.length;i++) {
                final int destination=i;
                TextView item=new TextView(this);
                item.setCompoundDrawablesWithIntrinsicBounds(null,new NavIcon(i,tab==i?ACCENT:MUTED),null,null);
                item.setCompoundDrawablePadding(dp(4));
                item.setTextSize(13);
                item.setGravity(Gravity.CENTER);
                item.setMinWidth(0);
                item.setMinHeight(dp(58));
                item.setPadding(0,dp(7),0,dp(5));
                item.setText(labels[i]);
                item.setTextColor(tab==i?ACCENT:MUTED);
                item.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x22555555),round(tab==i?(dark?0xff293a34:0xffe4f3eb):SURFACE,16),null));
                item.setSelected(tab == destination);
                item.setFocusable(true);
                item.setOnClickListener(view -> selectTab(destination));
                nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
            }
            root.addView(nav,new LinearLayout.LayoutParams(-1,-2));
        }
        setContentView(root);

        if(tab==0) {
        LinearLayout setup = card();
        LinearLayout hero=new LinearLayout(this);hero.setGravity(Gravity.CENTER_VERTICAL);setup.addView(hero);
        android.widget.ImageView mark=new android.widget.ImageView(this);mark.setImageResource(R.drawable.ic_r08);mark.setBackground(round(0xff132c26,20));mark.setClipToOutline(true);hero.addView(mark,new LinearLayout.LayoutParams(dp(64),dp(64)));
        LinearLayout identity=new LinearLayout(this);identity.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(0,-2,1);ip.leftMargin=dp(16);hero.addView(identity,ip);
        connectionTitle=text(identity,"",ACCENT);connectionTitle.setTextSize(20);connectionTitle.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        liveStatus=text(setup,"",INK); updateStatus();
        liveStatus.setBackground(round(BG,12));
        liveStatus.setPadding(dp(16),dp(14),dp(16),dp(14));

        primary(setup, tr("반지 다시 연결","Reconnect ring"), this::recoverInput);
        voiceTile(setup);
        LinearLayout controls=card();
        heading(controls, tr("연결 관리", "Connection settings"), 21);
        button(controls, Lang.text("블루투스 설정","Bluetooth settings"), () -> startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        button(controls,tr("접근성","Accessibility"),this::accessibilityGuide);
        button(controls, Lang.text("입력 장치 · ","Input device · ") + selectedDeviceLabel(), this::pickDevice);

        button(controls, Lang.text("앱 선택 창 미리보기","Preview app picker"), () -> {
            if (RingService.active == null) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } else {
                RingService.active.openAppMenu();
            }
        });

        } else if(tab==1) {
        LinearLayout mapping = card();
        heading(mapping, tr("제스처 설정", "Gesture settings"), 21);
        primary(mapping, tr("화면 조작 빠른 설정", "Set up screen controls"), this::confirmScreenControls);
        button(mapping, tr("다중 입력 간격 · ", "Multi-gesture timing · ") + timingLabel(settings.gestureWindow()),
                this::pickGestureTiming);
        text(mapping, tr("제스처를 눌러 실행할 동작을 선택하세요.",
                "Select a gesture to change its action."), MUTED);
        for (RemoteSettings.Gesture gesture : RemoteSettings.Gesture.values()) {
            gestureRow(mapping, gesture.label, ActionLabels.label(this, settings.gesture(gesture)), () -> pickAction(gesture, action -> {
                settings.setGesture(gesture, action);
                if (RingService.active != null) RingService.active.resetInput();
                render();
            }));
        }

        } else {
        LinearLayout quick=card();
        voiceTile(quick);
        LinearLayout actions = card();
        heading(actions, Lang.text("동작 목록","Action list"), 21);
        List<String> items = settings.actions();
        if (items.isEmpty()) {
            text(actions, Lang.text("등록된 동작이 없습니다.","No actions configured."), MUTED);
        }
        for (int index = 0; index < items.size(); index++) {
            int position = index;
            button(actions, (index + 1) + ". " + ActionLabels.label(this, items.get(index)),
                    () -> editListItem(items, position));
        }
        primary(actions, tr("동작 추가", "Add action"), () -> pickAction(null, action -> {
            items.add(action);
            saveActions(items);
        }));
        button(actions, Lang.text("동작 목록 열기","Open action list"), () -> {
            RingService service = RingService.active;
            if (service == null) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } else {
                service.openMenu();
            }
        });

        }
        restoreScroll(offset);
    }

    private void restoreScroll(int offset) {
        ScrollView rendered = page;
        rendered.post(() -> rendered.scrollTo(0, offset));
    }

    private void accessibilityGuide(){
        new AlertDialog.Builder(this).setTitle(tr("접근성 활성화","Enable accessibility"))
        .setMessage(tr("1. 접근성 → 설치된 앱 → R08 리모컨을 선택하세요.\n\n2. 제한된 설정 메시지가 나오면 설정 → 애플리케이션 → R08 리모컨 → 우측 상단 ⋮ → 제한된 설정 허용을 누르세요. 필요 시 인증하세요.\n\n3. 접근성으로 돌아와 R08 리모컨을 켜세요.\n\n메뉴 이름은 Android 버전에 따라 다를 수 있습니다.","1. Open Accessibility → Installed apps → R08 Remote.\n\n2. If Android blocks the setting, open Settings → Apps → R08 Remote → top-right ⋮ → Allow restricted settings. Authenticate if prompted.\n\n3. Return to Accessibility and enable R08 Remote.\n\nMenu names may vary by device."))
        .setPositiveButton(tr("접근성 열기","Accessibility"),(a,b)->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
        .setNeutralButton(tr("앱 정보","App info"),(a,b)->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName()))))
        .setNegativeButton(tr("닫기","Close"),null).show();
    }

    private void gestureRow(LinearLayout parent,String name,String action,Runnable click){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(52));row.setPadding(0,dp(8),0,dp(8));row.setFocusable(true);row.setOnClickListener(v->click.run());
        row.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x22555555),round(SURFACE,8),null));
        TextView label=new TextView(this);label.setText(name);label.setTextColor(INK);label.setTextSize(15);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        TextView value=new TextView(this);value.setText(action);value.setTextColor(MUTED);value.setTextSize(13);value.setGravity(Gravity.END);value.setMaxLines(2);row.addView(value,new LinearLayout.LayoutParams(0,-2,1));
        TextView arrow=new TextView(this);arrow.setText("›");arrow.setTextColor(MUTED);arrow.setTextSize(22);arrow.setGravity(Gravity.END);row.addView(arrow,new LinearLayout.LayoutParams(dp(20),-2));parent.addView(row);
        android.view.View line=new android.view.View(this);line.setBackgroundColor(LINE);parent.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
    }

    private void voiceTile(LinearLayout parent) {
        LinearLayout tile=new LinearLayout(this); tile.setGravity(Gravity.CENTER_VERTICAL); tile.setPadding(dp(14),dp(14),dp(14),dp(14)); tile.setBackground(round(dark?0xff293a34:0xffe4f3eb,16));
        TextView icon=new TextView(this); icon.setCompoundDrawablesWithIntrinsicBounds(new NavIcon(3,ACCENT),null,null,null); tile.addView(icon,new LinearLayout.LayoutParams(dp(40),dp(32)));
        LinearLayout words=new LinearLayout(this); words.setOrientation(LinearLayout.VERTICAL); tile.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        TextView title=new TextView(this);title.setText("GPT Live");title.setTextSize(18);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);title.setTextColor(INK);words.addView(title);

        TextView arrow=new TextView(this);arrow.setText("›");arrow.setTextSize(26);arrow.setTextColor(ACCENT);tile.addView(arrow);tile.setFocusable(true);tile.setContentDescription("GPT Live");tile.setOnClickListener(v->testAction(RemoteSettings.GPT_LIVE));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);parent.addView(tile,lp);
    }

    private void testAction(String action) {
        ChatGptVoice.launch(this);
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
    private void reconnectRing() {
        if (android.os.Build.VERSION.SDK_INT >= 31 && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT}, 81);
            return;
        }
        if(RingBle.busy()) { android.widget.Toast.makeText(this,Lang.text("이미 연결 중입니다","Already connecting"),android.widget.Toast.LENGTH_SHORT).show(); return; }
        RingBle.reconnect(this, status -> {
            if (!RingBle.busy() && RingService.active != null) RingService.active.refreshFilter();
            if (!isFinishing() && !isDestroyed()) {
                updateStatus();
                if (!RingBle.busy()) {
                    android.widget.Toast.makeText(this, status, android.widget.Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 81 && results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) reconnectRing();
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
        latest.setBackground(round(dark ? 0xff192d27 : 0xffe5f3ec, 18));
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
        TextView paused = text(root, tr("진단 중에는 지정된 동작이 일시정지됩니다.",
                "Assigned actions are paused during diagnostics."), MUTED);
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
        String details = RingBle.status + (entries.isEmpty() ? "" : "\n\n" + String.join("\n", entries));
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
        latestTime.setText(latest == null ? tr("반지를 탭하거나 위아래로 밀어보세요.",
                "Tap or swipe on the ring.") : tr("마지막 제스처  ·  ", "Last gesture  ·  ") + latest.time);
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
        new AlertDialog.Builder(this).setTitle(tr("화면 조작으로 설정할까요?", "Set up screen controls?"))
                .setMessage(tr("위로 밀기 → 위로 드래그\n아래로 밀기 → 아래로 드래그\n한 번 탭 → 화면 가운데 탭\n두 번 탭 → 뒤로 가기",
                        "Swipe up → Drag up\nSwipe down → Drag down\nSingle tap → Tap screen center\nDouble tap → Back"))
                .setNegativeButton(tr("취소", "Cancel"), null)
                .setPositiveButton(tr("적용", "Apply"), (dialog, which) -> {
                    settings.applyScreenControls();
                    if (RingService.active != null) RingService.active.resetInput();
                    render();
                }).show();
    }

    private String timingLabel(int value) {
        return switch (value) {
            case RingInput.FAST_WINDOW_MS -> tr("빠르게", "Fast");
            case RingInput.RELAXED_WINDOW_MS -> tr("여유 있게", "Relaxed");
            default -> tr("보통", "Balanced");
        };
    }

    private void pickGestureTiming() {
        int[] values = {RingInput.FAST_WINDOW_MS, RingInput.BALANCED_WINDOW_MS, RingInput.RELAXED_WINDOW_MS};
        String[] labels = new String[values.length];
        int selected = 1;
        for (int index = 0; index < values.length; index++) {
            labels[index] = timingLabel(values[index]) + " · " + values[index] + " ms";
            if (settings.gestureWindow() == values[index]) selected = index;
        }
        new AlertDialog.Builder(this).setTitle(tr("다중 입력 간격", "Multi-gesture timing"))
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
                RemoteSettings.CLICK_CENTER, RemoteSettings.BACK, RemoteSettings.HOME, RemoteSettings.GPT_LIVE);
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

    private void primary(LinearLayout parent,String label,Runnable action){
        TextView b=new TextView(this); b.setText(label);b.setTextColor(dark?0xff102b22:Color.WHITE);b.setTextSize(15);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(48));b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33ffffff),round(ACCENT,12),null));b.setFocusable(true);b.setOnClickListener(v->action.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);parent.addView(b,lp);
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
            else {android.graphics.Path p=new android.graphics.Path();p.moveTo(2,12);p.lineTo(6,12);p.lineTo(9,5);p.lineTo(14,19);p.lineTo(17,12);p.lineTo(22,12);c.drawPath(p,paint);}c.restore();}
        public void setAlpha(int a){paint.setAlpha(a);}public void setColorFilter(android.graphics.ColorFilter f){paint.setColorFilter(f);}public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
