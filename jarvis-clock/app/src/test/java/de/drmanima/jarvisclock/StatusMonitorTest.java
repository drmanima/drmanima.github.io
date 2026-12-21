package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.app.PendingIntent;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Looper;
import android.provider.CalendarContract;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 34})
public class StatusMonitorTest {

    private static final long HOUR = 3_600_000;

    private final Application app = RuntimeEnvironment.getApplication();
    private final StatusMonitor status = new StatusMonitor(app, () -> { });
    private FakeCalendar calendar;

    @Before
    public void setUp() {
        calendar = Robolectric.setupContentProvider(FakeCalendar.class, CalendarContract.AUTHORITY);
        calendar.begin = System.currentTimeMillis() + 2 * HOUR;
    }

    @After
    public void tearDown() {
        status.stop();
    }

    @Test
    public void readsBattery() {
        app.sendStickyBroadcast(new Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_LEVEL, 42)
                .putExtra(BatteryManager.EXTRA_SCALE, 50)
                .putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_USB));
        status.start();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(84, status.battery);
        assertTrue(status.charging);
    }

    @Test
    public void showsTheNextAlarmOnlyWithinADay() {
        long soon = System.currentTimeMillis() + 8 * HOUR;
        setAlarmClock(soon);
        status.start();
        assertEquals(soon, status.alarmAt);

        setAlarmClock(System.currentTimeMillis() + 30 * HOUR);
        status.refresh();
        assertEquals(0, status.alarmAt);
    }

    @Test
    public void readsTheNextEventOnceAllowed() throws Exception {
        status.start();
        awaitCalendar();
        assertEquals(0, status.eventAt);
        assertEquals(0, calendar.queries);

        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR);
        status.refresh();
        awaitCalendar();
        assertEquals(calendar.begin, status.eventAt);
        assertEquals("Zahnarzt", status.eventTitle);
    }

    @Test
    public void survivesABrokenCalendar() throws Exception {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR);
        calendar.broken = true;
        status.start();
        awaitCalendar();
        assertEquals(1, calendar.queries);
        assertEquals(0, status.eventAt);
    }

    private void setAlarmClock(long at) {
        app.getSystemService(AlarmManager.class).cancel(alarmIntent());
        app.getSystemService(AlarmManager.class)
                .setAlarmClock(new AlarmManager.AlarmClockInfo(at, null), alarmIntent());
    }

    private PendingIntent alarmIntent() {
        return PendingIntent.getBroadcast(app, 0, new Intent("test"), PendingIntent.FLAG_IMMUTABLE);
    }

    private void awaitCalendar() throws InterruptedException {
        for (int i = 0; i < 20; i++) {
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    public static class FakeCalendar extends ContentProvider {
        volatile long begin;
        volatile int queries;
        volatile boolean broken;

        @Override
        public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
            queries++;
            if (broken) throw new IllegalStateException("broken");
            MatrixCursor c = new MatrixCursor(columns);
            c.addRow(new Object[]{begin, " Zahnarzt "});
            return c;
        }

        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) { return null; }
        @Override public Uri insert(Uri uri, ContentValues v) { return null; }
        @Override public int delete(Uri uri, String w, String[] a) { return 0; }
        @Override public int update(Uri uri, ContentValues v, String w, String[] a) { return 0; }
    }
}
