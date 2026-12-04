package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Rect;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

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

    @Test public void releaseTranslationScopeKeepsDeferredSourceIdentity() throws Exception {
        assertArrayEquals(new ReadingSource[]{ReadingSource.CHIADMI, ReadingSource.LOO_NGAABU},
            ReadingSource.releaseTranslations());
        assertEquals(ReadingSource.CHIADMI, ReadingSource.preferredTranslation(null, "fr"));
        assertEquals(ReadingSource.LOO_NGAABU, ReadingSource.preferredTranslation(null, "wo"));
        assertNull(ReadingSource.preferredTranslation(null, "en"));
        assertNull(ReadingSource.preferredTranslation(ReadingSource.CLEARY.id, "en"));
        assertEquals(ReadingSource.CHIADMI, ReadingSource.preferredTranslation(ReadingSource.CHIADMI.id, "wo"));
        assertEquals(ReadingSource.LOO_NGAABU, ReadingSource.preferredTranslation(ReadingSource.LOO_NGAABU.id, "en"));
        assertEquals(ReadingSource.CLEARY, ReadingSource.translation(ReadingSource.CLEARY.id));
        assertEquals(ReadingSource.Kind.TAFSIR, ReadingSource.JALALAYN.kind);
        assertTrue(ReadingSource.CHIADMI.acceptsEdition(ReadingSource.CHIADMI_ELECTRONIC_EDITION));
        assertFalse(ReadingSource.LOO_NGAABU.acceptsEdition(ReadingSource.CHIADMI_ELECTRONIC_EDITION));
        assertFalse(ReadingSource.CHIADMI.acceptsEdition(ReadingSource.WOLOF_CONSOLIDATED_EDITION));
        Context context = ApplicationProvider.getApplicationContext();
        ReadingSource wolof = ReadingSource.LOO_NGAABU;
        PrivateTranslationStore store = new PrivateTranslationStore(context);
        removePack(context, wolof);
        try {
            byte[] original = fixture(context, wolof);
            install(store, wolof, original);
            byte[] missing = mutate(context, original,
                "UPDATE manifest SET value='latin-2020-consolidated' WHERE key='edition_id'");
            assertThrows(IOException.class, () -> install(store, wolof, missing));
            assertEquals(BODY, store.load(wolof, FIRST).text);
            byte[] consolidated = missing;
            for (String key : new String[]{"base_pdf_sha256","comparison_pdf_sha256","correction_log_sha256"})
                consolidated = mutate(context, consolidated, "INSERT INTO manifest VALUES('" + key + "','" + ZERO_HASH + "')");
            install(store, wolof, consolidated);
            assertEquals(BODY, new PrivateTranslationStore(context).load(wolof, FIRST).text);
            final byte[] approvedFixture = consolidated;
            assertThrows(IOException.class, () -> install(store, wolof, mutate(context, approvedFixture,
                "UPDATE manifest SET value='bad' WHERE key='correction_log_sha256'")));
            assertEquals(BODY, store.load(wolof, FIRST).text);

            // Exercise the bundled source path with a marked synthetic fixture only.
            removePack(context, wolof);
            String packHash = sha256(approvedFixture);
            PrivateTranslationStore tampered = new PrivateTranslationStore(context,
                source -> new ByteArrayInputStream(approvedFixture), source -> ZERO_HASH);
            assertThrows(IllegalStateException.class, () -> tampered.load(wolof, FIRST));
            PrivateTranslationStore bundled = new PrivateTranslationStore(context,
                source -> new ByteArrayInputStream(approvedFixture), source -> packHash);
            assertEquals(BODY, bundled.load(wolof, FIRST).text);
            File root = new File(context.getNoBackupFilesDir(), "reading_packs");
            assertFalse("Bundling must not store a manual selection",
                new File(root, wolof.id + ".active").exists());
            PrivateTranslationStore reopened = new PrivateTranslationStore(context,
                source -> { throw new AssertionError("A verified bundled copy should be reused"); },
                source -> packHash);
            assertEquals(BODY, reopened.load(wolof, FIRST).text);
            install(bundled, wolof, mutate(context, approvedFixture,
                "UPDATE segments SET body='SYNTHETIC USER OVERRIDE' WHERE surah=1"));
            assertEquals("SYNTHETIC USER OVERRIDE", reopened.load(wolof, FIRST).text);
            assertThrows(IOException.class, () -> reopened.install(wolof, new ByteArrayInputStream(approvedFixture), ZERO_HASH));
            assertEquals("SYNTHETIC USER OVERRIDE", bundled.load(wolof, FIRST).text);
        } finally {
            removePack(context, wolof);
        }
    }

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
            assertThrows(IOException.class, () -> install(store, source, mutate(context, verified,
                "UPDATE manifest SET value='unnamed author' WHERE key='author'")));
            assertThrows(IOException.class, () -> install(store, source, mutate(context, verified,
                "UPDATE manifest SET value='other edition' WHERE key='edition_id'")));
            byte[] replacement = mutate(context, verified, "UPDATE segments SET body='VALID REPLACEMENT' WHERE surah=1");
            assertThrows(IOException.class, () -> store.install(source, new ByteArrayInputStream(replacement) {
                @Override public void close() throws IOException { throw new IOException("Provider close failed"); }
            }, sha256(replacement)));
            assertEquals(BODY, store.load(source, SECOND).text);
            for (String statement : new String[]{
                    "CREATE VIEW unexpected AS SELECT body FROM segments",
                    "CREATE TRIGGER unexpected AFTER INSERT ON notes BEGIN SELECT 1; END",
                    "CREATE TABLE unexpected (body TEXT)",
                    "CREATE INDEX unexpected ON segments(body)",
                    "ALTER TABLE segments ADD COLUMN unexpected TEXT",
                    "DELETE FROM manifest WHERE key='rights_evidence'"}) {
                assertThrows(IOException.class, () -> install(store, source, mutate(context, verified, statement)));
                assertEquals("Each rejected schema preserves the previous active pack", BODY,
                    store.load(source, SECOND).text);
            }
            assertEquals(BODY, store.load(source, SECOND).text);
            File dir = new File(context.getNoBackupFilesDir(), "reading_packs");
            File[] installed = dir.listFiles((parent, name) -> name.startsWith(source.id + "-") && name.endsWith(".sqlite"));
            assertNotNull(installed);
            assertEquals(1, installed.length);
            byte[] damaged = mutate(context, verified, "UPDATE segments SET body='ALTERED' WHERE surah=1");
            Files.write(installed[0].toPath(), damaged);
            assertThrows(IllegalStateException.class, () -> new PrivateTranslationStore(context).load(source, FIRST));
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
        reading.edit().clear()
            .putString("translation_source", source.id).commit();
        Intent intent = new Intent(context, StudyReaderActivity.class)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE, 1)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE, FIRST.toString());
        try (ActivityScenario<StudyReaderActivity> scenario = ActivityScenario.launch(intent)) {
            await(scenario, activity -> FIRST.equals(field(activity, "selected")));
            String storesBefore = hifzStores(context);
            scenario.onActivity(activity -> ((Button) field(activity, "translationButton")).performClick());
            await(scenario, activity -> bodyLineVisible(host(activity)) && folioVisibleBesidePanel(activity));
            scenario.onActivity(activity -> {
                Button translation = (Button) field(activity, "translationButton");
                Button tafsir = (Button) field(activity, "tafsirButton");
                assertTrue(translation.isSelected());
                assertFalse(tafsir.isSelected());
                assertEquals(0, translation.getText().length());
                assertEquals(0, tafsir.getText().length());
                assertNull(text(host(activity), activity.getString(R.string.reading_translations)));
            });
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                HifzAndMapRuntimeSmokeInstrumentedTest.awaitMushafPage(
                    scenario, "mushaf", "Mushaf alongside the translation panel");
                HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot("consultation-synthetic.png");
            }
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
            scenario.onActivity(activity -> {
                Button tafsir = (Button) field(activity, "tafsirButton");
                assertTrue(tafsir.performClick());
                assertTrue(tafsir.isSelected());
                assertEquals(SECOND, field(activity, "consultationVerse"));
                assertTrue(((Button) field(activity, "translationButton")).performClick());
                assertFalse(tafsir.isSelected());
                assertEquals(SECOND, field(activity, "consultationVerse"));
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
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                AtomicBoolean rotatedPhone = new AtomicBoolean();
                scenario.onActivity(activity -> {
                    if (!(Boolean) field(activity, "largeScreen")) {
                        rotatedPhone.set(true);
                        activity.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
                    }
                });
                if (rotatedPhone.get()) {
                    await(scenario, activity -> activity.getResources().getConfiguration().orientation
                        == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                        && SECOND.equals(field(activity, "consultationVerse"))
                        && text(host(activity), BODY) != null
                        && (folioVisibleBesidePanel(activity)
                            || ((View) field(activity, "mushafContainer")).getVisibility() == View.GONE)
                        && host(activity).getHeight() > 0);
                    scenario.onActivity(activity -> activity.setRequestedOrientation(
                        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
                    // The orientation changes before the offline translation is reloaded.
                    await(scenario, activity -> activity.getResources().getConfiguration().orientation
                        == android.content.res.Configuration.ORIENTATION_PORTRAIT
                        && SECOND.equals(field(activity, "consultationVerse"))
                        && bodyLineVisible(host(activity)) && folioVisibleBesidePanel(activity));
                }
            }
            scenario.onActivity(activity -> {
                assertEquals(FIRST, field(activity, "selected"));
                assertEquals(1, field(activity, "page"));
                assertEquals(source.id, reading.getString("translation_source", ""));
                TextView body = text(host(activity), BODY);
                assertNotNull("The selected offline translation must survive the round trip", body);
                assertEquals(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 20f,
                        activity.getResources().getDisplayMetrics()), body.getTextSize(), 0.5f);
                enableSyntheticCueIndex(activity);
                call(activity, "toggleFreeActiveMask");
                assertEquals(View.GONE, host(activity).getVisibility());
                assertEquals(0, host(activity).getChildCount());
                ((Button) field(activity, "translationButton")).performClick();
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

    @Test public void atlasPanelKeepsItsBoundsAndReportsAnAbsentSourceWithoutFallback() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        ReadingSource missing = ReadingSource.CHIADMI;
        removePack(context, missing);
        SharedPreferences reading = context.getSharedPreferences("hifz_tafsir_reading", Context.MODE_PRIVATE);
        reading.edit().clear()
            .putString("translation_source", missing.id).commit();
        Intent intent = new Intent(context, StudyReaderActivity.class)
            .putExtra(StudyReaderActivity.EXTRA_MAP_PREVIEW, true)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE, 1)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE, FIRST.toString())
            .putExtra("map114FocusStart", 1)
            .putExtra("map114FocusEnd", 2);
        try (ActivityScenario<StudyReaderActivity> scenario = ActivityScenario.launch(intent)) {
            await(scenario, activity -> FIRST.equals(field(activity, "selected")));
            scenario.onActivity(activity -> ((Button) field(activity, "translationButton")).performClick());
            await(scenario, activity -> text(host(activity), activity.getString(R.string.reading_missing)) != null);
            scenario.onActivity(activity -> {
                assertNotNull(text(host(activity), missing.menuLabel()));
                assertNull(text(host(activity), BODY));
                assertFalse(byDescription(host(activity), activity.getString(R.string.reading_previous)).isEnabled());
                assertTrue(byDescription(host(activity), activity.getString(R.string.reading_next)).performClick());
                assertEquals(SECOND, field(activity, "consultationVerse"));
            });
            scenario.recreate();
            await(scenario, activity -> SECOND.equals(field(activity, "consultationVerse"))
                && text(host(activity), activity.getString(R.string.reading_missing)) != null);
            scenario.onActivity(activity -> {
                assertFalse(byDescription(host(activity), activity.getString(R.string.reading_next)).isEnabled());
                assertEquals(FIRST, field(activity, "selected"));
                assertEquals(1, field(activity, "page"));
                assertEquals(missing.id, reading.getString("translation_source", ""));
                activity.onBackPressed();
                assertFalse(activity.isFinishing());
                assertEquals(View.GONE, host(activity).getVisibility());
            });
        } finally {
            reading.edit().clear().commit();
        }
        int oldLanguage = HaafidhActivity.languageIndex(context);
        assertTrue(HaafidhActivity.setLanguage(context, 1));
        try (ActivityScenario<StudyReaderActivity> scenario = ActivityScenario.launch(intent)) {
            await(scenario, activity -> FIRST.equals(field(activity, "selected")));
            scenario.onActivity(activity -> ((Button) field(activity, "translationButton")).performClick());
            await(scenario, activity -> text(host(activity), activity.getString(R.string.reading_english_unavailable)) != null);
            scenario.onActivity(activity -> {
                assertNotNull(text(host(activity), activity.getString(R.string.reading_choose_translation)));
                assertNull(text(host(activity), missing.menuLabel()));
                assertFalse(reading.contains("translation_source"));
            });
        } finally {
            reading.edit().clear().commit();
            assertTrue(HaafidhActivity.setLanguage(context, oldLanguage));
        }
    }

    @Test public void acceptedDocumentAndChecksumDraftStayDuringRotation() throws InterruptedException {
        Context context = ApplicationProvider.getApplicationContext();
        Intent request = new Intent(context, StudyReaderActivity.class)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE, 1)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE, FIRST.toString());
        Uri synthetic = Uri.parse("content://example.invalid/synthetic-reading-pack");
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Instrumentation.ActivityMonitor picker = new Instrumentation.ActivityMonitor() {
            @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                if (!Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())) return null;
                assertTrue(intent.hasCategory(Intent.CATEGORY_OPENABLE));
                assertEquals("*/*", intent.getType());
                assertFalse("Provider MIME types must not hide valid SQLite packs",
                    intent.hasExtra(Intent.EXTRA_MIME_TYPES));
                return new Instrumentation.ActivityResult(Activity.RESULT_OK, new Intent().setData(synthetic));
            }
        };
        instrumentation.addMonitor(picker);
        try (ActivityScenario<StudyReaderActivity> scenario = ActivityScenario.launch(request)) {
            scenario.onActivity(activity -> {
                try {
                    Method select = StudyReaderActivity.class.getDeclaredMethod("selectTranslationFile", ReadingSource.class);
                    select.setAccessible(true);
                    select.invoke(activity, ReadingSource.CHIADMI);
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
            });
            await(scenario, activity -> synthetic.equals(field(activity, "pendingImportUri")));
            scenario.onActivity(activity ->
                ((android.widget.EditText) field(activity, "pendingChecksum")).setText("123abc"));
            scenario.recreate();
            scenario.onActivity(activity -> {
                assertEquals(ReadingSource.CHIADMI, field(activity, "pendingImportSource"));
                assertEquals(synthetic, field(activity, "pendingImportUri"));
                assertEquals("123abc", ((android.widget.EditText) field(activity, "pendingChecksum")).getText().toString());
                assertTrue(((android.app.AlertDialog) field(activity, "importDialog")).isShowing());
            });
        } finally {
            instrumentation.removeMonitor(picker);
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
                        {"status","approved"}, {"source_sha256",ZERO_HASH}, {"work_title",source.title},
                        {"author",source.author}, {"editor","SYNTHETIC EDITOR"}, {"edition","SYNTHETIC EDITION"},
                        {"edition_id",source.editionId},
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
        store.install(source, new ByteArrayInputStream(data), sha256(data));
    }

    private static String sha256(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder hex = new StringBuilder();
        for (byte value : digest) hex.append(String.format(Locale.ROOT, "%02x", value & 255));
        return hex.toString();
    }

    private static void removePack(Context context, ReadingSource source) throws IOException {
        File directory = new File(context.getNoBackupFilesDir(), "reading_packs");
        File[] files = directory.listFiles((dir, name) -> name.equals(source.id + ".active")
            || (name.startsWith(source.id + "-") || name.startsWith("bundled-" + source.id + "-"))
                && name.endsWith(".sqlite"));
        if (files != null) for (File installed : files) Files.deleteIfExists(installed.toPath());
    }

    private static boolean folioVisibleBesidePanel(StudyReaderActivity activity) {
        if (HaafidhActivity.isEinkDisplay(activity) && !(Boolean) field(activity, "largeScreen"))
            return true; // Established compact BOOX uses an overlay and reveals the selected verse.
        View mushaf = (View) field(activity, "mushaf");
        View panel = host(activity);
        Rect folioBounds = measuredScreenBounds(mushaf);
        Rect panelBounds = measuredScreenBounds(panel);
        return !folioBounds.isEmpty() && !panelBounds.isEmpty()
            && !Rect.intersects(folioBounds, panelBounds);
    }

    private static Rect measuredScreenBounds(View view) {
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        return new Rect(location[0], location[1], location[0] + view.getWidth(), location[1] + view.getHeight());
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

    private static boolean bodyLineVisible(View host) {
        TextView body = text(host, BODY);
        if (body == null || body.getLayout() == null) return false;
        android.graphics.Rect visible = new android.graphics.Rect();
        if (!body.getGlobalVisibleRect(visible)) return false;
        int[] origin = new int[2];
        body.getLocationOnScreen(origin);
        int offset = body.getText().toString().indexOf(BODY);
        int line = body.getLayout().getLineForOffset(offset);
        int baseline = origin[1] + body.getTotalPaddingTop() + body.getLayout().getLineBaseline(line);
        return visible.top <= baseline && baseline < visible.bottom;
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
        java.util.concurrent.atomic.AtomicReference<String> lastState = new java.util.concurrent.atomic.AtomicReference<>();
        while (android.os.SystemClock.uptimeMillis() < timeout) {
            scenario.onActivity(activity -> {
                ready.set(check.ready(activity));
                lastState.set("locale=" + activity.getResources().getConfiguration().getLocales().get(0)
                    + ", readerVerse=" + field(activity, "selected")
                    + ", consultationVerse=" + field(activity, "consultationVerse")
                    + ", panelChildren=" + host(activity).getChildCount()
                    + ", orientation=" + activity.getResources().getConfiguration().orientation
                    + ", panelHeight=" + host(activity).getHeight()
                    + ", readerHeight=" + ((View) field(activity, "readerPane")).getHeight());
            });
            if (ready.get()) return;
            Thread.sleep(100);
        }
        fail("Reading panel did not reach the requested state: " + lastState.get());
    }
}
