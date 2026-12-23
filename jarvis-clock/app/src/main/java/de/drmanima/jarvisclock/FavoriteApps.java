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

/** The apps the user picked for the quick menu. */
final class FavoriteApps {

    static final int MAX = 4;

    static final class App {
        final ComponentName component;
        final String label;

        App(ComponentName component, String label) {
            this.component = component;
            this.label = label;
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
            apps.add(new App(new ComponentName(a.packageName, a.name), r.loadLabel(pm).toString()));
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
                        pm.getActivityInfo(component, 0).loadLabel(pm).toString()));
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

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(ClockService.PREFS, Context.MODE_PRIVATE);
    }
}
