package io.github.r08remote;

import android.app.Activity;
import android.app.KeyguardManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class WakeMenuActivity extends Activity {
    static final String EXTRA_REQUEST = "wake_request";
    static final String EXTRA_ACTION = "wake_action";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable checkState = this::advance;
    private KeyguardManager keyguard;
    private PowerManager power;
    private long requestId;
    private boolean resumed;
    private boolean requestedAuthentication;

    @Override
    protected void onCreate(Bundle state) {
        setTheme(new RemoteSettings(this).darkTheme() ? R.style.R08DarkTheme : R.style.R08LightTheme);
        super.onCreate(state);
        requestId = getIntent().getLongExtra(EXTRA_REQUEST, 0);
        if (RingService.active == null || !RingService.active.hasWakeRequest(requestId)) {
            finish();
            return;
        }
        keyguard = getSystemService(KeyguardManager.class);
        power = getSystemService(PowerManager.class);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        showWakeScreen();
    }

    private void showWakeScreen() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER);
        int padding = Math.round(28 * getResources().getDisplayMetrics().density);
        body.setPadding(padding, padding, padding, padding);
        boolean dark = new RemoteSettings(this).darkTheme();
        int background = dark ? 0xff101113 : 0xfff5f5f6;
        body.setBackgroundColor(background);
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        TextView heading = new TextView(this);
        heading.setText("R08");
        heading.setTextSize(24);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setTextColor(dark ? Color.WHITE : 0xff18181b);
        heading.setGravity(Gravity.CENTER);
        body.addView(heading, -1, -2);

        TextView message = new TextView(this);
        String action = getIntent().getStringExtra(EXTRA_ACTION);
        message.setText(Lang.text("잠금을 해제하면 지정된 동작을 실행합니다.",
                "Unlock your phone to run the assigned action.") + (action == null ? "" : "\n" + action));
        message.setTextColor(dark ? 0xffa1a1aa : 0xff52525b);
        message.setTextSize(16);
        message.setGravity(Gravity.CENTER);
        message.setPadding(0, padding / 2, 0, padding / 2);
        body.addView(message, -1, -2);

        Button cancel = new Button(this);
        cancel.setText(Lang.text("취소", "Cancel"));
        cancel.setOnClickListener(view -> cancel());
        body.addView(cancel, -2, -2);
        setContentView(body);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (RingService.active != null) RingService.active.wakeWindowVisible(requestId);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        scheduleCheck(0);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) scheduleCheck(0);
    }

    private void scheduleCheck(long delay) {
        handler.removeCallbacks(checkState);
        if (resumed && !isFinishing()) handler.postDelayed(checkState, delay);
    }

    private void advance() {
        RingService service = RingService.active;
        if (service == null || !service.hasWakeRequest(requestId)) {
            finish();
            return;
        }
        if (service.completeWakeRequest(requestId)) {
            finish();
            return;
        }
        // Keep this window visible until the display actually wakes.
        if (power.isInteractive() && keyguard.isKeyguardLocked()
                && hasWindowFocus() && !requestedAuthentication) {
            requestedAuthentication = true;
            keyguard.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
                @Override public void onDismissSucceeded() { scheduleCheck(0); }
                @Override public void onDismissCancelled() { cancel(); }
                @Override public void onDismissError() {
                    // The system lock screen can still complete authentication.
                    scheduleCheck(0);
                }
            });
        }
        scheduleCheck(150);
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacks(checkState);
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (RingService.active != null) RingService.active.wakeWindowHidden(requestId);
        super.onStop();
    }

    private void cancel() {
        if (RingService.active != null) RingService.active.cancelWakeRequest(requestId);
        finish();
    }

    @Override
    public void onBackPressed() {
        cancel();
    }
}
