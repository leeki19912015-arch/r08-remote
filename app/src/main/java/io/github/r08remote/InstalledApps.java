package io.github.r08remote;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class InstalledApps {
    static final class Entry {
        final String packageName;
        final String label;

        Entry(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }

        String action() {
            return RemoteSettings.APP_PREFIX + packageName;
        }

        boolean matches(String query) {
            return label.toLowerCase(Locale.ROOT).contains(query)
                    || packageName.toLowerCase(Locale.ROOT).contains(query);
        }
    }

    private InstalledApps() { }

    static List<Entry> list(Context context) {
        PackageManager manager = context.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Map<String, Entry> unique = new LinkedHashMap<>();
        for (ResolveInfo result : manager.queryIntentActivities(launcher, 0)) {
            String name = result.activityInfo.packageName;
            if (!name.equals(context.getPackageName()) && !unique.containsKey(name)
                    && manager.getLaunchIntentForPackage(name) != null) {
                String label = ActionLabels.label(context, RemoteSettings.APP_PREFIX + name);
                unique.put(name, new Entry(name, label));
            }
        }
        List<Entry> apps = new ArrayList<>(unique.values());
        apps.sort(Comparator.comparing((Entry app) -> app.label, Collator.getInstance())
                .thenComparing(app -> app.packageName));
        return apps;
    }
}
