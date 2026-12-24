package io.github.r08remote;

import android.content.Context;
import android.content.pm.PackageManager;

final class ActionLabels {
    static String label(Context context, String action) {
        return switch (action) {
            case RemoteSettings.NONE -> Lang.text("지정 안 함","Unassigned");
            case RemoteSettings.MENU -> Lang.text("동작 목록 열기","Open action list");
            case RemoteSettings.APP_MENU -> Lang.text("앱 선택 창 열기","Open app picker");
            case RemoteSettings.HOME -> Lang.text("홈 화면","Home");
            case RemoteSettings.DRAG_UP -> Lang.text("위로 드래그", "Drag up");
            case RemoteSettings.DRAG_DOWN -> Lang.text("아래로 드래그", "Drag down");
            case RemoteSettings.ACTIVATE -> Lang.text("선택 항목 실행", "Activate selection");
            case RemoteSettings.MEDIA_PLAY_PAUSE -> Lang.text("재생 / 일시정지", "Play / pause");
            case RemoteSettings.FOCUS_PREVIOUS -> Lang.text("이전 항목 선택", "Select previous item");
            case RemoteSettings.FOCUS_NEXT -> Lang.text("다음 항목 선택", "Select next item");
            case RemoteSettings.BACK -> Lang.text("뒤로 가기","Back");
            case RemoteSettings.GPT_LIVE -> "GPT Live";
            case RemoteSettings.CLAUDE_LIVE -> "Claude Live";
            case RemoteSettings.TRANSLATE_LIVE -> Lang.text("구글 실시간 번역", "Google Live Translate");
            case RemoteSettings.BIXBY_VOICE -> Lang.text("빅스비 음성 호출", "Bixby Voice");
            default -> packageLabel(context, action);
        };
    }

    private static String packageLabel(Context context, String action) {
        if (!action.startsWith(RemoteSettings.APP_PREFIX)) {
            return action;
        }
        String packageName = action.substring(RemoteSettings.APP_PREFIX.length());
        PackageManager manager = context.getPackageManager();
        try {
            return manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString();
        } catch (PackageManager.NameNotFoundException exception) {
            return packageName + Lang.text(" (설치되지 않음)"," (not installed)");
        }
    }
}
