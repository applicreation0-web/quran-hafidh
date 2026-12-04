package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.quransafeguard.hifz.core.QuranCanon;
import com.quransafeguard.hifz.core.VerseRef;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Reads audited bundled translations and atomically installs explicitly imported replacements. */
final class PrivateTranslationStore {
    static final int MAX_BYTES = 64 * 1024 * 1024;
    private static final int MAX_TEXT = 64 * 1024;
    private static final Object PACK_LOCK = new Object();
    private final File directory;
    private final BundledPacks bundledPacks;
    private final BundledPacks reviewPacks;
    private final Function<ReadingSource, String> bundledHash;
    private final EnumMap<ReadingSource, VerifiedFile> verifiedFiles = new EnumMap<>(ReadingSource.class);

    interface BundledPacks {
        InputStream open(ReadingSource source) throws IOException;
    }

    private static final class VerifiedFile {
        final File file;
        final long size, modified;

        VerifiedFile(File file) {
            this.file = file;
            this.size = file.length();
            this.modified = file.lastModified();
        }

        boolean matches(File candidate) {
            return file.equals(candidate) && size == candidate.length() && modified == candidate.lastModified();
        }
    }

    PrivateTranslationStore(Context context) {
        this(context, source -> context.getAssets().open("reading_packs/" + source.id + ".sqlite"),
            ReadingSource::bundledSha256,
            source -> context.getAssets().open("reading_review/" + source.id + ".sqlite"));
    }

    PrivateTranslationStore(Context context, BundledPacks bundledPacks,
            Function<ReadingSource, String> bundledHash) {
        this(context, bundledPacks, bundledHash, null);
    }

    private PrivateTranslationStore(Context context, BundledPacks bundledPacks,
            Function<ReadingSource, String> bundledHash, BundledPacks reviewPacks) {
        directory = new File(context.getNoBackupFilesDir(), "reading_packs");
        this.reviewPacks = reviewPacks;
        this.bundledPacks = bundledPacks;
        this.bundledHash = bundledHash;
    }

    static final class Entry {
        final String text, edition, provenance;
        final List<String> notes;
        final int firstAyah, lastAyah;
        final boolean editorialReview;

        Entry(String text, String edition, String provenance, List<String> notes, int firstAyah, int lastAyah, boolean editorialReview) {
            this.text = text;
            this.edition = edition;
            this.provenance = provenance;
            this.notes = notes;
            this.firstAyah = firstAyah;
            this.lastAyah = lastAyah;
            this.editorialReview = editorialReview;
        }
    }

    private File selectionFile(ReadingSource source) {
        if (source.kind != ReadingSource.Kind.TRANSLATION) throw new IllegalArgumentException("translation required");
        return new File(directory, source.id + ".active");
    }

    private File packFile(ReadingSource source, String hash) {
        return new File(directory, source.id + "-" + hash + ".sqlite");
    }

    /** Owns the input stream and activates a pack only after the provider has closed it successfully. */
    void install(ReadingSource source, InputStream input, String expectedHash) throws IOException {
        File selection = selectionFile(source);
        File staging = stagePack(input, expectedHash, path -> validate(path, source));
        try {
            String hash = expectedHash.toLowerCase(Locale.ROOT);
            synchronized (PACK_LOCK) {
                File content = packFile(source, hash);
                File marker = File.createTempFile("selection-", ".tmp", directory);
                try {
                    try (FileOutputStream output = new FileOutputStream(marker)) {
                        output.write(hash.getBytes(StandardCharsets.US_ASCII));
                        output.getFD().sync();
                    }
                    moveAtomically(staging, content);
                    moveAtomically(marker, selection);
                    verifiedFiles.remove(source);
                    File[] obsolete = directory.listFiles((dir, name) ->
                        name.startsWith(source.id + "-") && name.endsWith(".sqlite") && !name.equals(content.getName()));
                    if (obsolete != null) for (File older : obsolete) older.delete();
                } finally {
                    marker.delete();
                }
            }
        } finally {
            staging.delete();
        }
    }

    private interface PackValidator {
        void validate(File path) throws IOException;
    }

    private File stagePack(InputStream input, String expectedHash, PackValidator validator) throws IOException {
        File staging = null;
        boolean complete = false;
        try {
            MessageDigest digest = sha256();
            try (InputStream selected = input) {
                if (selected == null) throw new IOException("No readable selection");
                if (!isHash(expectedHash)) throw new IOException("Invalid detached SHA-256");
                if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory())
                    throw new IOException("Private storage unavailable");
                staging = File.createTempFile("reading-", ".sqlite", directory);
                try (FileOutputStream output = new FileOutputStream(staging)) {
                    byte[] buffer = new byte[32768];
                    int total = 0;
                    for (int size; (size = selected.read(buffer)) != -1;) {
                        if ((total += size) > MAX_BYTES) throw new IOException("Pack exceeds size limit");
                        digest.update(buffer, 0, size);
                        output.write(buffer, 0, size);
                    }
                    output.getFD().sync();
                }
            }
            if (!MessageDigest.isEqual(digest.digest(), decodeHash(expectedHash.toLowerCase(Locale.ROOT))))
                throw new IOException("Pack checksum mismatch");
            validator.validate(staging);
            complete = true;
            return staging;
        } finally {
            if (!complete && staging != null) staging.delete();
        }
    }

    private static void moveAtomically(File source, File target) throws IOException {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING);
    }

    Entry load(ReadingSource source, VerseRef verse) {
        synchronized (PACK_LOCK) {
            File selection = selectionFile(source);
            try {
                if (!selection.isFile()) {
                    File bundled = materializeBundled(source);
                    return bundled == null ? loadReview(source, verse) : readEntry(bundled, source, verse, false);
                }
                if (selection.length() != 64) throw new IOException("Invalid active translation selection");
                String hash = new String(Files.readAllBytes(selection.toPath()), StandardCharsets.US_ASCII);
                if (!isHash(hash)) throw new IOException("Invalid active translation hash");
                File pack = packFile(source, hash);
                if (!verifyFile(source, pack, hash)) throw new IOException("Installed pack checksum mismatch");
                return readEntry(pack, source, verse, false);
            } catch (IOException damaged) {
                throw new IllegalStateException("Invalid installed translation", damaged);
            }
        }
    }

    /** Materialize only when needed. No bundled copy can overwrite a user's active selection. */
    private File materializeBundled(ReadingSource source) throws IOException {
        String hash = bundledHash.apply(source);
        if (hash == null) return null;
        File pack = new File(directory, "bundled-" + source.id + "-" + hash + ".sqlite");
        if (verifyFile(source, pack, hash)) return pack;
        InputStream input;
        try {
            input = bundledPacks.open(source);
        } catch (FileNotFoundException absent) {
            // Public/test builds do not carry private translation assets.
            return null;
        }
        File staging = stagePack(input, hash, path -> validate(path, source));
        try {
            moveAtomically(staging, pack);
            verifiedFiles.put(source, new VerifiedFile(pack));
            return pack;
        } finally {
            staging.delete();
        }
    }

    private boolean verifyFile(ReadingSource source, File file, String hash) throws IOException {
        VerifiedFile verified = verifiedFiles.get(source);
        if (verified != null && verified.matches(file)) return true;
        if (!file.isFile() || file.length() > MAX_BYTES || !MessageDigest.isEqual(digest(file), decodeHash(hash)))
            return false;
        verifiedFiles.put(source, new VerifiedFile(file));
        return true;
    }

    private static byte[] digest(File file) throws IOException {
        MessageDigest digest = sha256();
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[32768];
            for (int size; (size = input.read(buffer)) != -1;) digest.update(buffer, 0, size);
        }
        return digest.digest();
    }

    private Entry loadReview(ReadingSource source, VerseRef verse) throws IOException {
        String hash = source == ReadingSource.CHIADMI ? BuildConfig.CHIADMI_REVIEW_SHA256
            : source == ReadingSource.LOO_NGAABU ? BuildConfig.LOO_NGAABU_REVIEW_SHA256 : "";
        if (reviewPacks == null || hash.isEmpty()) return null;
        if (!isHash(hash)) throw new IOException("Invalid editorial review fingerprint");
        File pack = new File(directory, "review-" + source.id + "-" + hash + ".sqlite");
        if (!verifyFile(source, pack, hash)) {
            File staging = stagePack(reviewPacks.open(source), hash, path -> {
                try (SQLiteDatabase db = open(path)) {
                    if (!source.id.equals(metadata(db, "source_id"))
                            || !"editorial-review".equals(metadata(db, "status")))
                        throw new IOException("Translation review identity mismatch");
                }
            });
            try {
                moveAtomically(staging, pack);
                verifiedFiles.put(source, new VerifiedFile(pack));
            } finally {
                staging.delete();
            }
        }
        return readEntry(pack, source, verse, true);
    }

    private static Entry readEntry(File pack, ReadingSource source, VerseRef verse, boolean review) {
        try (SQLiteDatabase db = open(pack);
             Cursor row = db.rawQuery("SELECT first_ayah,last_ayah,body FROM segments "
                 + "WHERE surah=? AND first_ayah<=? AND last_ayah>=?", new String[]{
                     Integer.toString(verse.getSurah()), Integer.toString(verse.getAyah()),
                     Integer.toString(verse.getAyah())})) {
            if (!source.id.equals(metadata(db, "source_id")) || (review ? !"editorial-review".equals(metadata(db, "status"))
                        : !source.author.equals(metadata(db, "author"))))
                throw new IllegalStateException("Installed source identity mismatch");
            if (!row.moveToFirst()) throw new IllegalStateException("Pack coverage damaged");
            int first = row.getInt(0);
            List<String> notes = new ArrayList<>();
            try (Cursor note = db.rawQuery("SELECT body FROM notes WHERE surah=? AND first_ayah=? ORDER BY position",
                new String[]{Integer.toString(verse.getSurah()), Integer.toString(first)})) {
                while (note.moveToNext()) notes.add(note.getString(0));
            }
            return new Entry(row.getString(2), review ? "" : metadata(db, "edition"),
                review ? metadata(db, "provenance")
                    : metadata(db, "provenance") + "\n" + metadata(db, "source_url"),
                notes, first, row.getInt(1), review);
        }
    }

    private static SQLiteDatabase open(File file) {
        return SQLiteDatabase.openDatabase(file.getPath(), null,
            SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
    }

    private static void validate(File path, ReadingSource source) throws IOException {
        try (RandomAccessFile header = new RandomAccessFile(path, "r")) {
            byte[] magic = new byte[16];
            header.readFully(magic);
            if (!java.util.Arrays.equals(magic, "SQLite format 3\0".getBytes(StandardCharsets.US_ASCII)))
                throw new IOException("Invalid SQLite header");
            header.seek(18);
            if (header.read() != 1 || header.read() != 1)
                throw new IOException("Pack must be a standalone SQLite file without a WAL");
        }
        try (SQLiteDatabase db = open(path)) {
            validateSchema(db);
            try (Cursor integrity = db.rawQuery("PRAGMA integrity_check(1)", null)) {
                if (!integrity.moveToFirst() || !"ok".equals(integrity.getString(0)))
                    throw new IOException("SQLite integrity failure");
            }
            requireMetadata(db, source);
            validateSegments(db);
            validateNotes(db);
        } catch (android.database.sqlite.SQLiteException | IllegalStateException malformed) {
            throw new IOException("Invalid translation database", malformed);
        }
    }

    /** Only the v1 data tables, their implicit constraint indexes and Android's
     * optional locale metadata may be present. Never accept views, triggers,
     * virtual tables or additional user-defined schema objects. */
    private static void validateSchema(SQLiteDatabase db) throws IOException {
        java.util.Set<String> tables = new java.util.HashSet<>();
        try (Cursor row = db.rawQuery("SELECT type,name,tbl_name,sql FROM sqlite_master", null)) {
            while (row.moveToNext()) {
                String type = row.getString(0), name = row.getString(1), table = row.getString(2);
                boolean dataTable = "manifest".equals(table) || "segments".equals(table) || "notes".equals(table);
                if ("table".equals(type) && name.equals(table)
                        && (dataTable || "android_metadata".equals(table))
                        && !row.isNull(3) && row.getString(3).startsWith("CREATE TABLE")) {
                    if (!tables.add(table)) throw new IOException("Repeated table");
                } else if ("index".equals(type) && dataTable && row.isNull(3)
                        && name.startsWith("sqlite_autoindex_" + table + "_")) {
                    // SQLite-created PRIMARY KEY/UNIQUE indexes are data-only.
                } else {
                    throw new IOException("Unexpected SQLite schema object");
                }
            }
        }
        if (!tables.contains("manifest") || !tables.contains("segments") || !tables.contains("notes"))
            throw new IOException("Missing translation table");
        validateColumns(db, "manifest", new String[]{"key", "value"}, new String[]{"TEXT", "TEXT"});
        validateColumns(db, "segments", new String[]{"surah", "first_ayah", "last_ayah", "body"},
            new String[]{"INTEGER", "INTEGER", "INTEGER", "TEXT"});
        validateColumns(db, "notes", new String[]{"surah", "first_ayah", "position", "body"},
            new String[]{"INTEGER", "INTEGER", "INTEGER", "TEXT"});
        if (tables.contains("android_metadata"))
            validateColumns(db, "android_metadata", new String[]{"locale"}, new String[]{"TEXT"});
    }

    private static void validateColumns(SQLiteDatabase db, String table, String[] names, String[] types)
            throws IOException {
        // Names are hard-coded above, never derived from imported SQL.
        // table_xinfo sees generated/hidden columns. Older SQLite versions
        // (including API 26) ignore unknown PRAGMAs; use table_info there.
        try (Cursor columns = db.rawQuery("PRAGMA table_xinfo(" + table + ")", null)) {
            if (columns.getCount() > 0) {
                validateColumnRows(columns, table, names, types, true);
                return;
            }
        }
        try (Cursor columns = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
            validateColumnRows(columns, table, names, types, false);
        }
    }

    private static void validateColumnRows(Cursor columns, String table, String[] names, String[] types,
            boolean extended) throws IOException {
        int index = 0;
        while (columns.moveToNext()) {
            if (index >= names.length || !names[index].equals(columns.getString(1))
                    || !types[index].equalsIgnoreCase(columns.getString(2))
                    || extended && columns.getInt(6) != 0)
                throw new IOException("Unexpected translation column");
            if ("manifest".equals(table) && (index == 0 && columns.getInt(5) != 1
                    || index == 1 && (columns.getInt(3) != 1 || columns.getInt(5) != 0)))
                throw new IOException("Invalid manifest constraints");
            index++;
        }
        if (index != names.length) throw new IOException("Missing translation column");
    }

    private static String metadata(SQLiteDatabase db, String key) {
        try (Cursor row = db.rawQuery("SELECT value FROM manifest WHERE key=?", new String[]{key})) {
            if (!row.moveToFirst() || !validText(row, 0, 4096)) throw new IllegalStateException("Missing metadata");
            String value = row.getString(0);
            if (row.moveToNext()) throw new IllegalStateException("Repeated metadata");
            return value;
        }
    }

    private static void requireMetadata(SQLiteDatabase db, ReadingSource source) throws IOException {
        if (!source.id.equals(metadata(db, "source_id")) || !source.language.equals(metadata(db, "language"))
                || !source.author.equals(metadata(db, "author")) || !source.title.equals(metadata(db, "work_title"))
                || !source.acceptsEdition(metadata(db, "edition_id"))
                || !"translation".equals(metadata(db, "kind")) || !"hafs-6236".equals(metadata(db, "canon"))
                || !"1".equals(metadata(db, "schema_version"))
                || !"6236".equals(metadata(db, "expected_keys")) || !"6236".equals(metadata(db, "actual_keys"))
                || !"personal-local".equals(metadata(db, "rights_scope"))
                || !"approved".equals(metadata(db, "status")) || !isHash(metadata(db, "source_sha256")))
            throw new IOException("Manifest does not match this source");
        for (String key : new String[]{"editor", "edition", "source_url",
                "retrieval_date", "provenance", "rights_evidence"}) metadata(db, key);
        if (ReadingSource.WOLOF_CONSOLIDATED_EDITION.equals(metadata(db, "edition_id"))) {
            for (String key : new String[]{"base_pdf_sha256", "comparison_pdf_sha256", "correction_log_sha256"})
                if (!isHash(metadata(db, key))) throw new IOException("Invalid consolidation provenance");
        }
    }

    private static void validateSegments(SQLiteDatabase db) throws IOException {
        int ordinal = 1;
        try (Cursor row = db.rawQuery("SELECT surah, first_ayah, last_ayah, body FROM segments "
                + "ORDER BY surah, first_ayah", null)) {
            while (row.moveToNext()) {
                if (ordinal > QuranCanon.TOTAL_VERSES) throw new IOException("Unexpected segment");
                VerseRef next = QuranCanon.INSTANCE.fromOrdinal(ordinal);
                if (!integer(row, 0, next.getSurah(), next.getSurah())
                        || !integer(row, 1, next.getAyah(), next.getAyah())
                        || !integer(row, 2, next.getAyah(), QuranCanon.INSTANCE.ayahCount(next.getSurah()))
                        || !validText(row, 3, MAX_TEXT))
                    throw new IOException("Invalid, overlapping or missing verse segment");
                ordinal += row.getInt(2) - next.getAyah() + 1;
            }
        }
        if (ordinal != QuranCanon.TOTAL_VERSES + 1) throw new IOException("Incomplete verse coverage");
    }

    private static void validateNotes(SQLiteDatabase db) throws IOException {
        try (Cursor row = db.rawQuery("SELECT n.surah,n.first_ayah,n.position,n.body,s.surah "
                + "FROM notes n LEFT JOIN segments s ON s.surah=n.surah AND s.first_ayah=n.first_ayah "
                + "ORDER BY n.surah,n.first_ayah,n.position", null)) {
            long surah = 0, first = 0, position = 0;
            int size = 0;
            while (row.moveToNext()) {
                if (!integer(row, 0, 1, 114) || !integer(row, 1, 1, 286)
                        || row.isNull(4) || !validText(row, 3, MAX_TEXT))
                    throw new IOException("Invalid translation note");
                if (surah != row.getLong(0) || first != row.getLong(1)) {
                    surah = row.getLong(0);
                    first = row.getLong(1);
                    position = 0;
                    size = 0;
                }
                if (!integer(row, 2, ++position, position) || position > 64
                        || (size += row.getString(3).length()) > MAX_TEXT)
                    throw new IOException("Invalid note sequence or size");
            }
        }
    }

    private static boolean integer(Cursor row, int column, long min, long max) {
        return row.getType(column) == Cursor.FIELD_TYPE_INTEGER
            && row.getLong(column) >= min && row.getLong(column) <= max;
    }

    private static boolean validText(Cursor row, int column, int max) {
        if (row.getType(column) != Cursor.FIELD_TYPE_STRING) return false;
        String text = row.getString(column);
        return text.length() <= max && !text.trim().isEmpty() && text.indexOf(0) < 0
            && text.indexOf('\uFFFD') < 0;
    }

    private static boolean isHash(String hash) {
        return hash != null && hash.matches("[0-9a-fA-F]{64}");
    }

    private static byte[] decodeHash(String hash) {
        byte[] bytes = new byte[32];
        for (int i = 0; i < bytes.length; i++)
            bytes[i] = (byte) Integer.parseInt(hash.substring(i * 2, i * 2 + 2), 16);
        return bytes;
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException error) { throw new AssertionError(error); }
    }
}
