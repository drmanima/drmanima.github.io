package de.drmanima.jarvisclock;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;

/** The installed apps: their nicknames, and which of them the user picked for the quick menu. */
final class FavoriteApps {

    static final int MAX = 4;

    static final class App {
        final ComponentName component;
        final String label;
        /** What the user calls it, or empty. */
        final String nickname;

        App(ComponentName component, String label, String nickname) {
            this.component = component;
            this.label = label;
            this.nickname = nickname;
        }

        Intent launchIntent() {
            return new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(component)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        }

        Drawable icon(Context context) {
            try {
                return context.getPackageManager().getActivityIcon(component);
            } catch (PackageManager.NameNotFoundException e) {
                return context.getPackageManager().getDefaultActivityIcon();
            }
        }
    }

    private FavoriteApps() { }

    /** Every app with a launcher icon except this one, by name. Slow with many apps. */
    static List<App> installed(Context context) {
        PackageManager pm = context.getPackageManager();
        List<App> apps = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            ActivityInfo a = r.activityInfo;
            if (a.packageName.equals(context.getPackageName())) continue;
            ComponentName component = new ComponentName(a.packageName, a.name);
            apps.add(new App(component, r.loadLabel(pm).toString(), nickname(context, component)));
        }
        Collator byName = Collator.getInstance();
        apps.sort((x, y) -> byName.compare(x.label, y.label));
        return apps;
    }

    /** The picked apps that are still installed. */
    static List<App> picked(Context context) {
        PackageManager pm = context.getPackageManager();
        List<App> apps = new ArrayList<>();
        String saved = prefs(context).getString("apps", "");
        for (String name : TextUtils.split(saved, ",")) {
            ComponentName component = ComponentName.unflattenFromString(name);
            if (component == null) continue;
            try {
                apps.add(new App(component,
                        pm.getActivityInfo(component, 0).loadLabel(pm).toString(),
                        nickname(context, component)));
            } catch (PackageManager.NameNotFoundException e) {
                // Uninstalled since it was picked.
            }
        }
        return apps;
    }

    static void pick(Context context, List<App> apps) {
        List<String> names = new ArrayList<>();
        for (App app : apps) names.add(app.component.flattenToString());
        prefs(context).edit().putString("apps", TextUtils.join(",", names)).apply();
    }

    /** An empty nickname removes it. */
    static void setNickname(Context context, ComponentName app, String nickname) {
        prefs(context).edit().putString(nicknameKey(app), nickname.trim()).apply();
    }

    private static String nickname(Context context, ComponentName app) {
        return prefs(context).getString(nicknameKey(app), "");
    }

    private static String nicknameKey(ComponentName app) {
        return "nickname:" + app.flattenToString();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(ClockService.PREFS, Context.MODE_PRIVATE);
    }
}
