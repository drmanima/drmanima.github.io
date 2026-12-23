package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.ListView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowPackageManager;

import java.util.ArrayList;

@RunWith(RobolectricTestRunner.class)
// Not 34: creating an activity there needs classes newer than compileSdk 34.
@Config(sdk = {28, 33})
public class MainActivityTest {

    @Test
    public void picksAtMostFourApps() throws Exception {
        ShadowPackageManager pm = shadowOf(RuntimeEnvironment.getApplication().getPackageManager());
        IntentFilter launcher = new IntentFilter(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        for (String name : "a b c d e f".split(" ")) {
            ComponentName app = new ComponentName("com.example." + name, "com.example." + name + ".Main");
            pm.addActivityIfNotPresent(app);
            pm.addIntentFilterForActivity(app, launcher);
        }
        MainActivity activity = Robolectric.buildActivity(MainActivity.class,
                new Intent().putExtra(MainActivity.EXTRA_PICK_APPS, true)).setup().get();
        AlertDialog dialog = awaitDialog();
        ListView list = dialog.getListView();
        assertEquals(6, list.getCount());

        for (int i = 0; i < 5; i++) shadowOf(list).performItemClick(i);
        assertTrue(list.isItemChecked(3));
        assertFalse("the fifth is refused", list.isItemChecked(4));
        shadowOf(list).performItemClick(0); // swap the first for the last
        shadowOf(list).performItemClick(5);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        StringBuilder picked = new StringBuilder();
        for (FavoriteApps.App app : FavoriteApps.picked(activity)) {
            picked.append(app.component.getPackageName().substring(12));
        }
        assertEquals("bcdf", picked.toString());
    }

    @Test
    public void givesAnAppANickname() throws Exception {
        ComponentName app = new ComponentName("com.example.tan", "com.example.tan.Main");
        ShadowPackageManager pm = shadowOf(RuntimeEnvironment.getApplication().getPackageManager());
        IntentFilter launcher = new IntentFilter(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        pm.addActivityIfNotPresent(app);
        pm.addIntentFilterForActivity(app, launcher);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();

        nameFirstApp(activity, " Bank ");
        assertEquals("Bank", FavoriteApps.installed(activity).get(0).nickname);
        assertTrue(nameFirstApp(activity, "").contains("„Bank“"));
        assertEquals("", FavoriteApps.installed(activity).get(0).nickname);
    }

    /** Returns the app's line in the list. */
    private String nameFirstApp(MainActivity activity, String nickname) throws Exception {
        ShadowAlertDialog.reset();
        ArrayList<View> buttons = new ArrayList<>();
        activity.findViewById(android.R.id.content)
                .findViewsWithText(buttons, "Spitznamen für Apps", View.FIND_VIEWS_WITH_TEXT);
        buttons.get(0).performClick();
        ListView list = awaitDialog().getListView();
        String line = list.getItemAtPosition(0).toString();
        shadowOf(list).performItemClick(0);
        shadowOf(Looper.getMainLooper()).idle();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        ((EditText) dialog.findViewById(android.R.id.edit)).setText(nickname);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        return line;
    }

    private AlertDialog awaitDialog() throws InterruptedException {
        for (int i = 0; i < 100 && ShadowAlertDialog.getLatestAlertDialog() == null; i++) {
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
        return ShadowAlertDialog.getLatestAlertDialog();
    }
}
