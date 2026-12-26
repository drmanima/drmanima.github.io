package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Phone;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 34})
public class PhoneBookTest {

    private final FakeContacts contacts =
            Robolectric.setupContentProvider(FakeContacts.class, ContactsContract.AUTHORITY);

    @Test
    public void findsPeopleByTheirNameOrAPartOfIt() {
        contacts.add("Anna Müller", "0171 1111111", Phone.TYPE_MOBILE);
        contacts.add("Anna Schmidt", "0171 2222222", Phone.TYPE_MOBILE);
        contacts.add("Mama", "0431 333333", Phone.TYPE_HOME);
        assertFinds("sure: Mama", "mama");
        assertFinds("sure: Anna Müller", "anna müller");
        assertFinds("sure: Anna Schmidt", "schmidt");
        assertFinds("sure: Anna Müller, Anna Schmidt", "anna");
        assertFinds("unsure: ", "bernd");
    }

    @Test
    public void isUnsureAboutNamesThatOnlyComeClose() {
        contacts.add("Jana Meyer", "0171 1111111", Phone.TYPE_MOBILE);
        assertFinds("unsure: Jana Meyer", "jana maier");
        assertFinds("unsure: Jana Meyer", "jan");
        assertFinds("sure: Jana Meyer", "jana maier", "jana meyer");
    }

    @Test
    public void knowsWhichLineTheUserWants() {
        contacts.add("Anna", "0171 1111111", Phone.TYPE_MOBILE);
        contacts.add("Anna", "0431 222222", Phone.TYPE_HOME);
        contacts.add("Anna", "0431 333333", Phone.TYPE_WORK);
        assertNumbers("0171 1111111", "anna auf dem handy");
        assertNumbers("0171 1111111", "anna mobil");
        assertNumbers("0431 222222", "anna zu hause");
        assertNumbers("0431 222222", "anna auf dem festnetz");
        assertNumbers("0431 333333", "anna auf der arbeit");
        assertNumbers("0171 1111111, 0431 222222, 0431 333333", "anna");
    }

    @Test
    public void aMissingLineIsReplacedByWhatThereIs() {
        contacts.add("Anna", "0171 1111111", Phone.TYPE_MOBILE);
        assertNumbers("0171 1111111", "anna auf der arbeit");
    }

    @Test
    public void theLineMayBePartOfTheName() {
        contacts.add("Mama Handy", "0171 1111111", Phone.TYPE_MOBILE);
        contacts.add("Mama Festnetz", "0431 222222", Phone.TYPE_HOME);
        assertFinds("sure: Mama Handy", "mama auf dem handy");
        assertFinds("sure: Mama Festnetz", "mama festnetz");
    }

    @Test
    public void prefersTheDefaultNumber() {
        contacts.add("Anna", "0171 1111111", Phone.TYPE_MOBILE);
        contacts.addDefault("Anna", "0171 2222222", Phone.TYPE_MOBILE);
        contacts.add("Anna", "0431 333333", Phone.TYPE_HOME);
        assertNumbers("0171 2222222", "anna");
        assertNumbers("0431 333333", "anna zuhause");
    }

    @Test
    public void theSameNumberCountsOnce() {
        contacts.add("Anna", "0171 1111111", Phone.TYPE_MOBILE);
        contacts.add("Anna", "+49 171/1111111", Phone.TYPE_MOBILE);
        assertNumbers("0171 1111111", "anna");
    }

    @Test
    public void recognizesASpokenNumber() {
        assertEquals("01711234567", PhoneBook.spokenNumber("0171 123 45 67"));
        assertEquals("+491711234567", PhoneBook.spokenNumber("+49 171 1234567"));
        assertEquals("112", PhoneBook.spokenNumber("112"));
        assertNull(PhoneBook.spokenNumber("anna 2"));
        assertNull(PhoneBook.spokenNumber("12"));
    }

    @Test
    public void survivesABrokenPhoneBook() {
        contacts.broken = true;
        assertTrue(PhoneBook.read(RuntimeEnvironment.getApplication()).isEmpty());
    }

    private static PhoneBook.Result find(String... guesses) {
        return PhoneBook.find(Arrays.asList(guesses), PhoneBook.read(RuntimeEnvironment.getApplication()));
    }

    private static void assertFinds(String expected, String... guesses) {
        PhoneBook.Result result = find(guesses);
        List<String> names = new ArrayList<>();
        for (PhoneBook.Contact c : result.contacts) names.add(c.name);
        assertEquals(expected, (result.sure ? "sure: " : "unsure: ") + String.join(", ", names));
    }

    private static void assertNumbers(String expected, String spoken) {
        PhoneBook.Result result = find(spoken);
        assertEquals(spoken, 1, result.contacts.size());
        List<String> numbers = new ArrayList<>();
        for (PhoneBook.Number n : result.contacts.get(0).numbers(result.line)) numbers.add(n.number);
        assertEquals(spoken, expected, String.join(", ", numbers));
    }

    public static class FakeContacts extends ContentProvider {

        private final List<Object[]> rows = new ArrayList<>();
        volatile boolean broken;

        void add(String name, String number, int type) {
            rows.add(new Object[]{name, number, type, null, 0});
        }

        void addDefault(String name, String number, int type) {
            rows.add(new Object[]{name, number, type, null, 1});
        }

        @Override
        public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
            if (broken) throw new IllegalStateException("broken");
            assertEquals(Phone.CONTENT_URI, uri);
            List<String> known = Arrays.asList(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL,
                    Phone.IS_SUPER_PRIMARY);
            MatrixCursor c = new MatrixCursor(columns);
            for (Object[] row : rows) {
                Object[] values = new Object[columns.length];
                for (int i = 0; i < columns.length; i++) values[i] = row[known.indexOf(columns[i])];
                c.addRow(values);
            }
            return c;
        }

        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) { return null; }
        @Override public Uri insert(Uri uri, ContentValues v) { return null; }
        @Override public int delete(Uri uri, String w, String[] a) { return 0; }
        @Override public int update(Uri uri, ContentValues v, String w, String[] a) { return 0; }
    }
}
