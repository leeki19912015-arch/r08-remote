package io.github.r08remote;


import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

final class ChatGptVoice {
    private static final String PACKAGE = "com.openai.chatgpt";
    private static final String[] VOICE_ACTIVITIES = {
        "com.openai.voice.assistant.AssistantActivity",
        "com.openai.voice.VoiceModeActivity"
    };
    private static final Uri VOICE_LINK = Uri.parse("https://chat.com/?mode=voice");

    private ChatGptVoice() {}

    static String availableRoute(Context context) {
        List<Route> routes = routes(context);
        return routes.isEmpty() ? Lang.text("음성 진입점 없음","Voice route unavailable") : routes.get(0).label();
    }

    static boolean launch(Context activity) {
        for (Route route : routes(activity)) {
            try {
                activity.startActivity(route.intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                RingInput.note(Lang.text("GPT Live 실행 요청: ","GPT Live launch requested: ") + route.label());
                return true;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                RingInput.note(Lang.text("GPT Live 호출 실패: ","GPT Live launch failed: ") + ignored.getClass().getSimpleName());
            }
        }
        RingInput.note(Lang.text("GPT Live: 접근 가능한 음성 진입점 없음","GPT Live: no accessible voice route"));
        android.widget.Toast.makeText(activity,Lang.text("ChatGPT 앱 설치·로그인 및 음성 기능을 확인하세요.","Check ChatGPT installation, sign-in and voice access."),android.widget.Toast.LENGTH_LONG).show();
        return false;
    }

    private static List<Route> routes(Context context) {
        PackageManager packages = context.getPackageManager();
        List<Route> routes = new ArrayList<>();
        for (String name : VOICE_ACTIVITIES) {
            ComponentName component = new ComponentName(PACKAGE, name);
            try {
                ActivityInfo info = packages.getActivityInfo(
                        component, 0);
                if (canLaunch(context, info)) {
                    routes.add(new Route(new Intent().setComponent(component), Lang.text("음성 액티비티","Voice activity")));
                }
            } catch (PackageManager.NameNotFoundException ignored) {
                // ChatGPT versions expose different voice activities.
            }
        }
        Intent voiceLink = new Intent(Intent.ACTION_VIEW, VOICE_LINK)
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .setPackage(PACKAGE);
        ResolveInfo resolved = packages.resolveActivity(
                voiceLink, PackageManager.MATCH_DEFAULT_ONLY);
        if (resolved != null && canLaunch(context, resolved.activityInfo)) {
            routes.add(new Route(voiceLink, Lang.text("음성 링크","Voice link")));
        }
        Intent assistant = new Intent(Intent.ACTION_ASSIST).setPackage(PACKAGE);
        ResolveInfo assist = packages.resolveActivity(assistant, PackageManager.MATCH_DEFAULT_ONLY);
        if (assist != null && canLaunch(context, assist.activityInfo)) {
            routes.add(new Route(assistant, Lang.text("음성 어시스턴트", "Voice assistant")));
        }
        return routes;
    }

    private static boolean canLaunch(Context context, ActivityInfo info) {
        return info != null && PACKAGE.equals(info.packageName) && info.exported
                && info.enabled && info.applicationInfo.enabled
                && (info.permission == null
                    || context.checkSelfPermission(info.permission) == PackageManager.PERMISSION_GRANTED);
    }

    private record Route(Intent intent, String label) {}
}
