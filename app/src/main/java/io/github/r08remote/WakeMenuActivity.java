package io.github.r08remote;

import android.app.Activity;
import android.app.KeyguardManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.widget.TextView;

public final class WakeMenuActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean completed;
    private boolean requested;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        TextView view = new TextView(this);
        view.setText(Lang.text("R08 — 휴대폰 잠금을 해제하면 앱 선택 창이 열립니다.","R08 — unlock your phone to open the app picker."));
        view.setGravity(android.view.Gravity.CENTER);
        view.setPadding(32, 32, 32, 32);
        view.setTextSize(20);
        setContentView(view);
        handler.postDelayed(() -> { cancel(); }, 60000);
    }
    @Override protected void onResume() {
        super.onResume();
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (!keyguard.isKeyguardLocked()) {
            completed = true;
            finish();
        } else if (!requested) {
            requested = true;
            keyguard.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
                @Override public void onDismissSucceeded() { completed = true; finish(); }
                @Override public void onDismissCancelled() { cancel(); }
                @Override public void onDismissError() { cancel(); }
            });
        }
    }
    private void cancel() {
        if (completed) return;
        if (RingService.active != null) RingService.active.cancelWakeMenu();
        finish();
    }
    @Override public void onBackPressed() { cancel(); }
    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
