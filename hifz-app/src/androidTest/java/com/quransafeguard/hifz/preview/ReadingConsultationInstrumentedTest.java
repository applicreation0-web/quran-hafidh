package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;

import com.quransafeguard.hifz.core.QuranCanon;
import com.quransafeguard.hifz.core.VerseRef;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.*;

public final class ReadingConsultationInstrumentedTest {
    private static final VerseRef FIRST = new VerseRef(1, 1);
    private static final VerseRef SECOND = new VerseRef(1, 2);
    private static final String BODY = "SYNTHETIC ë ñ ŋ à — DO NOT READ AS QURAN";
    private static final String ZERO_HASH = String.format(Locale.ROOT, "%064d", 0);

    @Test public void validatesCanonicalCoverageAndRetainsPreviousPackAfterRejectedImport() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        ReadingSource source = ReadingSource.CLEARY;
        PrivateTranslationStore store = new PrivateTranslationStore(context);
        removePack(context, source);
        assertNull(store.load(source, FIRST));

        byte[] verified = fixture(context, source);
        try {
            install(store, source, verified);
            PrivateTranslationStore.Entry grouped = store.load(source, SECOND);
            assertEquals(1, grouped.firstAyah);
            assertEquals(2, grouped.lastAyah);
            assertEquals(BODY, grouped.text);
            assertEquals(Collections.singletonList("SYNTHETIC NOTE"), grouped.notes);
            for (int ordinal = 1; ordinal <= QuranCanon.TOTAL_VERSES; ordinal++) {
                VerseRef verse = QuranCanon.INSTANCE.fromOrdinal(ordinal);
                if (verse.getAyah() == 1 || verse.getAyah() == QuranCanon.INSTANCE.ayahCount(verse.getSurah()))
                    assertEquals(BODY, store.load(source, verse).text);
            }
            assertThrows(IOException.class, () -> store.install(source, new ByteArrayInputStream(verified), ZERO_HASH));
            assertThrows(IOException.class, () -> install(store, source, new byte[128]));
            assertThrows(IOException.class, () -> install(store, ReadingSource.CHIADMI, verified));
            assertThrows(IOException.class, () -> install(store, source, mutate(context, verified,
                "DELETE FROM segments WHERE surah=114 AND first_ayah=6")));
            assertThrows(IOException.class, () -> install(store, source, mutate(context, verified,
                "UPDATE segments SET last_ayah=3 WHERE surah=1 AND first_ayah=1")));
            assertThrows(IOException.class, () -> install(store, source, mutate(context, verified,
                "UPDATE notes SET first_ayah=2 WHERE surah=1")));
            assertEquals(BODY, store.load(source, SECOND).text);
        } finally {
            removePack(context, source);
        }
    }

    @Test public void offlinePanelKeepsVerseAndFontOnRecreationAndClosesOnMask() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        ReadingSource source = ReadingSource.LOO_NGAABU;
        PrivateTranslationStore store = new PrivateTranslationStore(context);
        install(store, source, fixture(context, source));
        int originalLanguage = HaafidhActivity.languageIndex(context);
        assertTrue(HaafidhActivity.setLanguage(context, 0));
        SharedPreferences reading = context.getSharedPreferences("hifz_tafsir_reading", Context.MODE_PRIVATE);
        reading.edit().clear().putString("consultation_tab", ReadingSource.Kind.TRANSLATION.name())
            .putString("translation_source", source.id).commit();
        Intent intent = new Intent(context, StudyReaderActivity.class)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE, 1)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE, FIRST.toString());
        try (ActivityScenario<StudyReaderActivity> scenario = ActivityScenario.launch(intent)) {
            await(scenario, activity -> FIRST.equals(field(activity, "selected")));
            String storesBefore = hifzStores(context);
            scenario.onActivity(activity -> ((Button) field(activity, "tafsirButton")).performClick());
            await(scenario, activity -> text(host(activity), BODY) != null);
            scenario.onActivity(activity -> {
                assertEquals(FIRST, field(activity, "consultationVerse"));
                assertEquals(1, field(activity, "page"));
                View advance = byDescription(host(activity), activity.getString(R.string.reading_next));
                assertNotNull(advance);
                assertTrue(advance.performClick());
                View larger = byDescription(host(activity), activity.getString(R.string.reading_font_up));
                assertNotNull(larger);
                assertTrue(larger.performClick());
                assertEquals(20f, reading.getFloat("commentary_font_size_sp", 0), 0f);
            });
            for (int language : new int[]{1, 2, 0, 2, 1, 0}) {
                assertTrue(HaafidhActivity.setLanguage(context, language));
                scenario.recreate();
                await(scenario, activity -> SECOND.equals(field(activity, "consultationVerse"))
                    && text(host(activity), BODY) != null
                    && new String[]{"fr","en","wo"}[language].equals(
                        activity.getResources().getConfiguration().getLocales().get(0).getLanguage()));
            }
            await(scenario, activity -> SECOND.equals(field(activity, "consultationVerse"))
                && text(host(activity), BODY) != null);
            scenario.onActivity(activity -> {
                assertEquals(FIRST, field(activity, "selected"));
                assertEquals(1, field(activity, "page"));
                assertEquals(source.id, reading.getString("translation_source", ""));
                assertEquals(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 20f,
                        activity.getResources().getDisplayMetrics()),
                    text(host(activity), BODY).getTextSize(), 0.5f);
                enableSyntheticCueIndex(activity);
                call(activity, "toggleFreeActiveMask");
                assertEquals(View.GONE, host(activity).getVisibility());
                assertEquals(0, host(activity).getChildCount());
                ((Button) field(activity, "tafsirButton")).performClick();
                assertEquals(View.GONE, host(activity).getVisibility());
                assertEquals(0, host(activity).getChildCount());
            });
            assertEquals(storesBefore, hifzStores(context));
        } finally {
            reading.edit().clear().commit();
            assertTrue(HaafidhActivity.setLanguage(context, originalLanguage));
            removePack(context, source);
        }
    }

    private static String hifzStores(Context context) throws org.json.JSONException {
        org.json.JSONObject backup = HifzBackup.export(context);
        backup.remove("exportedAtEpochMs");
        return backup.toString();
    }

    private static File temporary(Context context) throws IOException {
        File file = File.createTempFile("reading-fixture", ".sqlite", context.getCacheDir());
        Files.delete(file.toPath());
        return file;
    }

    private static byte[] fixture(Context context, ReadingSource source) throws Exception {
        File file = temporary(context);
        try {
            try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(file, null)) {
                db.disableWriteAheadLogging();
                db.execSQL("CREATE TABLE manifest (key TEXT PRIMARY KEY, value TEXT NOT NULL)");
                db.execSQL("CREATE TABLE segments (surah INTEGER, first_ayah INTEGER, last_ayah INTEGER, body TEXT, "
                    + "PRIMARY KEY(surah,first_ayah))");
                db.execSQL("CREATE TABLE notes (surah INTEGER, first_ayah INTEGER, position INTEGER, body TEXT, "
                    + "PRIMARY KEY(surah,first_ayah,position))");
                db.beginTransaction();
                try {
                    String[][] manifest = {{"source_id", source.id}, {"language", source.language},
                        {"kind","translation"}, {"canon","hafs-6236"}, {"schema_version","1"},
                        {"expected_keys","6236"}, {"actual_keys","6236"}, {"rights_scope","personal-local"},
                        {"status","approved"}, {"source_sha256",ZERO_HASH}, {"work_title","SYNTHETIC WORK"},
                        {"author","SYNTHETIC AUTHOR"}, {"editor","SYNTHETIC EDITOR"}, {"edition","SYNTHETIC EDITION"},
                        {"source_url","https://example.invalid"}, {"retrieval_date","2026-11-29"},
                        {"provenance","SYNTHETIC TEST ONLY"}, {"rights_evidence","SYNTHETIC TEST ONLY"}};
                    for (String[] item : manifest) db.execSQL("INSERT INTO manifest VALUES(?,?)", item);
                    db.execSQL("INSERT INTO segments VALUES(1,1,2,?)", new Object[]{BODY});
                    for (int ordinal = 3; ordinal <= QuranCanon.TOTAL_VERSES; ordinal++) {
                        VerseRef verse = QuranCanon.INSTANCE.fromOrdinal(ordinal);
                        db.execSQL("INSERT INTO segments VALUES(?,?,?,?)",
                            new Object[]{verse.getSurah(), verse.getAyah(), verse.getAyah(), BODY});
                    }
                    db.execSQL("INSERT INTO notes VALUES(1,1,1,'SYNTHETIC NOTE')");
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            }
            return Files.readAllBytes(file.toPath());
        } finally {
            Files.deleteIfExists(file.toPath());
        }
    }

    private static byte[] mutate(Context context, byte[] baseline, String statement) throws Exception {
        File file = temporary(context);
        try {
            Files.write(file.toPath(), baseline);
            try (SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(file, null)) {
                db.disableWriteAheadLogging();
                db.execSQL(statement);
            }
            return Files.readAllBytes(file.toPath());
        } finally {
            Files.deleteIfExists(file.toPath());
        }
    }

    private static void install(PrivateTranslationStore store, ReadingSource source, byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder hex = new StringBuilder();
        for (byte value : digest) hex.append(String.format(Locale.ROOT, "%02x", value & 255));
        store.install(source, new ByteArrayInputStream(data), hex.toString());
    }

    private static void removePack(Context context, ReadingSource source) throws IOException {
        Files.deleteIfExists(new File(context.getNoBackupFilesDir(), "reading_packs/" + source.id + ".sqlite").toPath());
    }

    private static ViewGroup host(StudyReaderActivity activity) {
        return (ViewGroup) field(activity, (Boolean) field(activity, "largeScreen") ? "sideTafsir" : "bottomTafsir");
    }

    private static TextView text(View view, String fragment) {
        if (view instanceof TextView && ((TextView) view).getText().toString().contains(fragment))
            return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = text(group.getChildAt(i), fragment);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static View byDescription(View view, String label) {
        if (label.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = byDescription(group.getChildAt(i), label);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Object field(Object object, String name) {
        try {
            Field field = object.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(object);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void call(Object object, String name) {
        try {
            Method method = object.getClass().getDeclaredMethod(name);
            method.setAccessible(true);
            method.invoke(object);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void enableSyntheticCueIndex(StudyReaderActivity activity) {
        try {
            java.lang.reflect.Constructor<AyahThemesCueIndex> constructor = AyahThemesCueIndex.class
                .getDeclaredConstructor(java.util.Map.class, java.util.Map.class, WordGeometryRepository.class);
            constructor.setAccessible(true);
            Field field = StudyReaderActivity.class.getDeclaredField("ayahThemesCues");
            field.setAccessible(true);
            field.set(activity, constructor.newInstance(Collections.emptyMap(), Collections.emptyMap(),
                WordGeometryRepository.shared(activity)));
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private interface Check { boolean ready(StudyReaderActivity activity); }

    private static void await(ActivityScenario<StudyReaderActivity> scenario, Check check) throws InterruptedException {
        long timeout = android.os.SystemClock.uptimeMillis() + 15000;
        AtomicBoolean ready = new AtomicBoolean();
        while (android.os.SystemClock.uptimeMillis() < timeout) {
            scenario.onActivity(activity -> ready.set(check.ready(activity)));
            if (ready.get()) return;
            Thread.sleep(100);
        }
        fail("Reading panel did not reach the requested state");
    }
}
