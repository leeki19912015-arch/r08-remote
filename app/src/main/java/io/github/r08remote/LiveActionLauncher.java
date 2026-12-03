package io.github.r08remote;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import java.util.function.BooleanSupplier;

/** User-initiated, package-limited live-mode launch. No screen data is logged or persisted. */
final class LiveActionLauncher {
    private static final long TIMEOUT_MS = 5_000L;
    private static final int MAX_NODES = 250;
    private final AccessibilityService service;
    private final Handler handler;
    private final BooleanSupplier allowed;
    private final Runnable probe = this::probe;
    private LiveActionSpec.Target target;
    private long deadline;
    private boolean targetSeen;

    LiveActionLauncher(AccessibilityService service, Handler handler, BooleanSupplier allowed) {
        this.service = service;
        this.handler = handler;
        this.allowed = allowed;
    }

    void cancel() {
        handler.removeCallbacks(probe);
        target = null;
        targetSeen = false;
        deadline = 0;
    }

    void launch(String action) {
        cancel();
        if (!allowed.getAsBoolean()) return;
        if (RemoteSettings.SYSTEM_ASSISTANT.equals(action)) {
            if (start(new Intent(Intent.ACTION_ASSIST))) {
                note("Default assistant requested");
            } else {
                toast(Lang.text("기본 AI 비서를 설정하세요.", "Set up your default assistant."));
            }
            return;
        }
        LiveActionSpec.Target requested = switch (action) {
            case RemoteSettings.TRANSLATE_LIVE -> LiveActionSpec.Target.TRANSLATION;
            case RemoteSettings.GEMINI_LIVE -> LiveActionSpec.Target.GEMINI_LIVE;
            case RemoteSettings.BIXBY_VOICE -> LiveActionSpec.Target.BIXBY_VOICE;
            default -> null;
        };
        if (requested == null) return;

        if (requested == LiveActionSpec.Target.BIXBY_VOICE) {
            // Only public, accessible intent handlers are eligible.
            for (String voiceAction : new String[]{Intent.ACTION_VOICE_COMMAND, Intent.ACTION_ASSIST}) {
                Intent voice = new Intent(voiceAction).setPackage(requested.launchPackage);
                if (accessible(voice, requested.launchPackage) && start(voice)) {
                    note("Bixby voice intent requested: " + voiceAction);
                    return;
                }
            }
        }
        Intent app = service.getPackageManager().getLaunchIntentForPackage(requested.launchPackage);
        boolean opened = accessible(app, requested.launchPackage) && start(app);
        if (!opened && requested == LiveActionSpec.Target.BIXBY_VOICE) {
            Intent home = new Intent().setComponent(new ComponentName(requested.launchPackage,
                    "com.samsung.android.bixby.agent.assistanthome.AssistantHomeLauncherActivity"));
            opened = accessible(home, requested.launchPackage) && start(home);
        }
        if (!opened) {
            note(requested.name() + ": app unavailable");
            toast(Lang.text("대상 앱 설치 및 초기 설정을 확인하세요.", "Install and set up the target app."));
            return;
        }
        note(requested.name() + ": app opened; looking for live button");
        target = requested;
        deadline = SystemClock.uptimeMillis() + TIMEOUT_MS;
        handler.postDelayed(probe, 250L);
    }

    private boolean accessible(Intent intent, String expectedPackage) {
        if (intent == null) return false;
        PackageManager pm = service.getPackageManager();
        ResolveInfo info = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        if (info == null) info = pm.resolveActivity(intent, 0);
        ActivityInfo activity = info == null ? null : info.activityInfo;
        return activity != null && expectedPackage.equals(activity.packageName) && activity.exported
                && activity.enabled && activity.applicationInfo.enabled
                && (activity.permission == null || service.checkSelfPermission(activity.permission)
                == PackageManager.PERMISSION_GRANTED);
    }

    private boolean start(Intent intent) {
        try {
            service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException failure) {
            note("Launch unavailable: " + failure.getClass().getSimpleName());
            return false;
        }
    }

    private void probe() {
        LiveActionSpec.Target requested = target;
        if (requested == null) return;
        if (!allowed.getAsBoolean()) {
            cancel();
            return;
        }
        if (SystemClock.uptimeMillis() >= deadline) {
            cancel();
            note(requested.name() + ": no unambiguous live button");
            toast(Lang.text("앱은 열렸습니다. 실시간 모드 버튼을 직접 눌러주세요.",
                    "App opened. Tap its live-mode button manually."));
            return;
        }

        AccessibilityNodeInfo root = null;
        Match match = new Match();
        try {
            root = service.getRootInActiveWindow();
            if (root != null && requested.acceptsPackage(root.getPackageName())) {
                targetSeen = true;
                scan(root, requested, match);
                if (!match.ambiguous && !match.truncated && match.button != null
                        && match.button.refresh() && match.button.isVisibleToUser()
                        && requested.acceptsPackage(match.button.getPackageName())
                        && allowed.getAsBoolean()) {
                    boolean clicked = match.button.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    if (clicked) {
                        cancel();
                        note(requested.name() + ": live button clicked (mode not verified)");
                        return;
                    }
                }
            } else if (root != null && targetSeen) {
                // User left the target app. Never interact with the new foreground app.
                cancel();
                return;
            }
        } catch (RuntimeException failure) {
            cancel();
            note(requested.name() + ": accessibility unavailable");
            toast(Lang.text("실시간 모드 버튼을 직접 눌러주세요.", "Tap the live-mode button manually."));
            return;
        } finally {
            if (match.button != null) match.button.recycle();
            if (root != null) root.recycle();
        }
        if (target == requested) handler.postDelayed(probe, 200L);
    }

    private static final class Match {
        AccessibilityNodeInfo button;
        boolean ambiguous, truncated;
        int nodes;
    }

    private void scan(AccessibilityNodeInfo node, LiveActionSpec.Target requested, Match match) {
        if (match.ambiguous || match.truncated) return;
        if (++match.nodes > MAX_NODES) { match.truncated = true; return; }
        if (!requested.acceptsPackage(node.getPackageName()) || !node.isVisibleToUser()) return;
        if (!node.isEditable() && (requested.matchesLabel(node.getContentDescription())
                || requested.matchesLabel(node.getText()))) {
            // Do not click a parent container or a coordinate. Require a named clickable control.
            if (node.isEnabled() && node.isClickable() && isButton(node)) {
                if (match.button == null) match.button = AccessibilityNodeInfo.obtain(node);
                else if (!match.button.equals(node)) match.ambiguous = true;
            }
        }
        for (int i = 0; i < node.getChildCount() && !match.ambiguous && !match.truncated; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            try { scan(child, requested, match); }
            finally { child.recycle(); }
        }
    }

    private boolean isButton(AccessibilityNodeInfo node) {
        CharSequence c = node.getClassName();
        if (c == null) return false;
        String name = c.toString();
        return name.equals("android.widget.Button") || name.equals("android.widget.ImageButton")
                || (node.getContentDescription() != null
                    && (name.equals("android.view.View") || name.equals("android.widget.ImageView")));
    }

    private void note(String message) { RingInput.note("Live: " + message); }

    private void toast(String message) { Toast.makeText(service, message, Toast.LENGTH_LONG).show(); }
}
