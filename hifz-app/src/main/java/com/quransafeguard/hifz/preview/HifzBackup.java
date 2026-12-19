package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Personal, offline Hifz export/import.
 * V2 preserves both the schema-6 progress AND the separate M9 completion ledger
 * and legacy J10 review history. V1 imports remain readable, without inventing
 * receipts that the old exporter never stored.
 */
final class HifzBackup {
    private static final String PREFS_NAME = "quran_hifz_preview_v1";
    private static final String DASHBOARD_NAME = "quran_hifz_dashboard_ledger_v1";
    private static final String LEGACY_GATES = "hifz_preview_session_gates";
    private static final String MAGIC = "quran-hifz-backup";
    private static final int VERSION = 3;
    private static final int PREVIOUS_VERSION = 2;
    private static final String VOICE_OPTIONS = "voice_options";
    private static final String DEFERRED_WORDS = "deferred_voice_words";
    private static final String FREE_MEM_NAME = "free_mem_preview";
    private static final String JOURNAL_NAME = "quran_hifz_restore_journal_v1";
    private static final String JOURNAL_KEY = "pending_restore";
    private static final String COVERAGE_KEY = "coverage_start_date_v1";
    private static final Object RESTORE_LOCK = new Object();
    // Instrumentation only; never set in production.
    static volatile String failAfterStoreForTest;

    private HifzBackup() {}

    static JSONObject export(Context context) throws JSONException {
        synchronized(RESTORE_LOCK) {
            synchronized(J10ReviewStore.LEGACY_STORE_LOCK) {
                recoverIfNecessary(context);
                return snapshot(context).put("magic", MAGIC).put("version", VERSION)
                    .put("exportedAtEpochMs", System.currentTimeMillis());
            }
        }
    }

    private static JSONObject snapshot(Context context) throws JSONException {
        JSONObject values=encoded(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getAll());
        return new JSONObject()
            .put("values", values)
            .put(DEFERRED_WORDS, exportDeferredWords(context,values))
            .put("dashboard", encoded(context.getSharedPreferences(DASHBOARD_NAME, Context.MODE_PRIVATE).getAll()))
            .put("j10", encoded(context.getSharedPreferences(J10ReviewStore.NAME, Context.MODE_PRIVATE).getAll()))
            .put("legacy_gates", encoded(context.getSharedPreferences(LEGACY_GATES, Context.MODE_PRIVATE).getAll()))
            .put("free_mem", encoded(context.getSharedPreferences(FREE_MEM_NAME, Context.MODE_PRIVATE).getAll()))
            .put(VOICE_OPTIONS, new JSONObject()
                .put(CarryoverTolerance.KEY, CarryoverTolerance.read(context).key)
                .put(VoiceCorrectionLevel.KEY, VoiceCorrectionLevel.read(context).key));
    }

    private static Set<String> eligibleDeferredWords(JSONObject values) throws JSONException {
        String raw=(String)typedUniversalValue(values,RecitationJournalStore.KEY,"s",String.class,"");
        try{
            RecitationJournal.Snapshot journal=RecitationJournal.project(
                RecitationJournalStore.decode(raw),java.time.Instant.MAX);
            Set<String> eligible=new LinkedHashSet<>();
            for(RecitationJournal.Event event:journal.reports)
                if(event.origin==RecitationJournal.Origin.VOICE
                        &&journal.verdicts.get(event.id)==RecitationJournal.Verdict.SIGNALLED
                        &&!VoiceCorrectionLevel.neutral(event))
                    eligible.add(event.id);
            return eligible;
        }catch(RuntimeException invalid){throw new JSONException("Invalid deferred word journal");}
    }

    private static JSONObject exportDeferredWords(Context context,JSONObject values) throws JSONException {
        Map<String,?> saved=VoiceQuickReview.deferredPreferences(context).getAll();
        Map<String,Boolean> valid=new TreeMap<>();
        if(!saved.isEmpty())
            for(String id:eligibleDeferredWords(values))
                if(Boolean.TRUE.equals(saved.get(id)))valid.put(id,true);
        return encoded(valid);
    }

    private static JSONObject deferredWords(JSONObject root) throws JSONException {
        return root.has(DEFERRED_WORDS)?root.getJSONObject(DEFERRED_WORDS):null;
    }

    private static void validateDeferredWords(JSONObject values,JSONObject deferred) throws JSONException {
        if(deferred==null||deferred.length()==0)return;
        Set<String> eligible=eligibleDeferredWords(values);
        for(Iterator<String> ids=deferred.keys();ids.hasNext();){
            String id=ids.next();
            JSONObject entry=deferred.getJSONObject(id);
            if(!eligible.contains(id)||entry.length()!=2||!"b".equals(entry.opt("t"))
                    ||!Boolean.TRUE.equals(entry.opt("v")))
                throw new JSONException("Invalid deferred word reference");
        }
    }

    private static JSONObject voiceOptions(JSONObject root) throws JSONException {
        if(!root.has(VOICE_OPTIONS))return null;
        JSONObject voice=root.getJSONObject(VOICE_OPTIONS);
        String tolerance=voice.getString(CarryoverTolerance.KEY);
        String correction=voice.getString(VoiceCorrectionLevel.KEY);
        if(voice.length()!=2||!java.util.Arrays.stream(CarryoverTolerance.values()).anyMatch(v->v.key.equals(tolerance))
                ||!java.util.Arrays.stream(VoiceCorrectionLevel.values()).anyMatch(v->v.key.equals(correction)))
            throw new JSONException("Invalid voice options");
        return voice;
    }

    private static void restoreVoiceOptions(Context context,JSONObject voice) throws JSONException {
        if(voice==null)return;
        SharedPreferences.Editor edit=context.getSharedPreferences(CarryoverTolerance.FILE,Context.MODE_PRIVATE).edit();
        edit.putString(CarryoverTolerance.KEY,voice.getString(CarryoverTolerance.KEY));
        edit.putString(VoiceCorrectionLevel.KEY,voice.getString(VoiceCorrectionLevel.KEY));
        if(!edit.commit())throw new JSONException("Unable to restore voice options");
    }

    static String restoreRevision(Context context) throws JSONException {
        synchronized(RESTORE_LOCK) {
            synchronized(J10ReviewStore.LEGACY_STORE_LOCK) {
                recoverIfNecessary(context);
                return sha256(snapshot(context).toString());
            }
        }
    }

    static final class RestoreConflict extends IllegalStateException {}

    private static JSONObject typed(String value) throws JSONException {
        return new JSONObject().put("t","s").put("v",value);
    }

    /** V1 never contained session receipts. Its pre-import attendance is UNKNOWN. */
    private static JSONObject legacyDashboard() throws JSONException {
        String today=HifzClock.today().toString();
        return new JSONObject().put("started",typed(today))
            .put(COVERAGE_KEY,typed(today))
            .put("completed_session_keys_v1",typed("[]"))
            .put("records",typed("[]"));
    }

    private static JSONObject withCoverage(JSONObject dashboard) throws JSONException {
        if(!dashboard.has(COVERAGE_KEY))
            dashboard.put(COVERAGE_KEY,typed(HifzClock.today().toString()));
        return dashboard;
    }

    private static String sha256(String value) {
        try {
            byte[] digest=MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result=new StringBuilder(digest.length*2);
            for(byte b:digest)result.append(String.format(java.util.Locale.ROOT,"%02x",b&0xff));
            return result.toString();
        }catch(java.security.NoSuchAlgorithmException impossible){
            throw new IllegalStateException("SHA-256 unavailable",impossible);
        }
    }

    /**
     * Roll back a pending multi-store import at process start, before any Activity
     * or HifzPrefs schema migration. If killed during rollback, the journal
     * remains and rollback is retried on next launch.
     */
    static void recoverIfNecessary(Context context) {
        synchronized(RESTORE_LOCK) {
            synchronized(J10ReviewStore.LEGACY_STORE_LOCK) {
                SharedPreferences journal=context.getSharedPreferences(JOURNAL_NAME,Context.MODE_PRIVATE);
                String pending=journal.getString(JOURNAL_KEY,null);
                if(pending==null)return;
                try {
                    JSONObject entry=new JSONObject(pending);
                    String beforeJson=entry.getString("before");
                    if(!sha256(beforeJson).equals(entry.getString("sha256")))
                        throw new JSONException("Corrupt restore journal.");
                    JSONObject before=new JSONObject(beforeJson);
                    JSONObject values=before.getJSONObject("values");
                    JSONObject dashboard=before.getJSONObject("dashboard");
                    JSONObject oldJ10=before.getJSONObject("j10");
                    JSONObject gates=before.getJSONObject("legacy_gates");
                    // Pre-v3 pending journals do not contain a free-memory snapshot.
                    JSONObject freeMem=before.optJSONObject("free_mem");
                    JSONObject voice=voiceOptions(before);
                    JSONObject deferred=deferredWords(before);
                    validateDeferredWords(values,deferred);
                    checkValues(values);checkValues(dashboard);
                    checkValues(oldJ10);checkValues(gates);
                    if(freeMem!=null)checkValues(freeMem);
                    replace(context.getSharedPreferences(PREFS_NAME,Context.MODE_PRIVATE),values);
                    replace(context.getSharedPreferences(DASHBOARD_NAME,Context.MODE_PRIVATE),dashboard);
                    replace(context.getSharedPreferences(J10ReviewStore.NAME,Context.MODE_PRIVATE),oldJ10);
                    replace(context.getSharedPreferences(LEGACY_GATES,Context.MODE_PRIVATE),gates);
                    if(freeMem!=null)replace(context.getSharedPreferences(FREE_MEM_NAME,Context.MODE_PRIVATE),freeMem);
                    restoreVoiceOptions(context,voice);
                    if(deferred!=null)replace(VoiceQuickReview.deferredPreferences(context),deferred);
                    if(!journal.edit().remove(JOURNAL_KEY).commit())
                        throw new JSONException("Unable to finalize restore recovery.");
                }catch(JSONException invalid) {
                    // Fail closed rather than boot a mixed Hifz state.
                    throw new IllegalStateException("Unfinished restore: keep original backup.",invalid);
                }
            }
        }
    }

    /** All-old or all-new after process death; four SharedPreferences are not atomic. */
    static int restore(Context context,JSONObject root) throws JSONException {
        return restore(context,root,null);
    }

    static int restore(Context context,JSONObject root,String expectedRevision) throws JSONException {
        synchronized(RESTORE_LOCK) {
            recoverIfNecessary(context);
            if(!MAGIC.equals(root.optString("magic")))
                throw new JSONException("Fichier de sauvegarde non reconnu.");
            // Reject coercion (e.g. "3" or 3.9) before any store replacement.
            Object rawVersion=root.opt("version");
            if(!(rawVersion instanceof Integer))
                throw new JSONException("Version de sauvegarde non valide.");
            int version=(Integer)rawVersion;
            if(version!=1 && version!=PREVIOUS_VERSION && version!=VERSION)
                throw new JSONException("Version de sauvegarde non prise en charge.");
            JSONObject values=root.getJSONObject("values");
            // A missing schema would initialize defaults over the imported acquisitions.
            if(!values.has("schema"))
                throw new JSONException("Schéma de progression absent de la sauvegarde.");
            JSONObject dashboard=version>=PREVIOUS_VERSION
                ?withCoverage(root.getJSONObject("dashboard")):legacyDashboard();
            JSONObject j10=version>=PREVIOUS_VERSION?root.getJSONObject("j10"):new JSONObject();
            JSONObject gates=version>=PREVIOUS_VERSION?root.getJSONObject("legacy_gates"):new JSONObject();
            // V1/V2 never contained free-memory progress: preserve the current local state.
            JSONObject freeMem=version==VERSION?root.getJSONObject("free_mem"):null;
            JSONObject voice=voiceOptions(root);
            JSONObject deferred=deferredWords(root);
            checkValues(values);checkValues(dashboard);
            checkValues(j10);checkValues(gates);
            validateProgression(values);
            if (values.has(HifzPrefs.JOKER_CALENDAR)) {
                try {
                    String raw = (String) typedUniversalValue(values, HifzPrefs.JOKER_CALENDAR,
                        "s", String.class, "");
                    JokerCalendar.decode(raw);
                } catch (RuntimeException invalid) {
                    throw new JSONException("Invalid Joker calendar");
                }
            }
            if(values.has(RecitationJournalStore.KEY)){
                try{
                    String raw=(String)typedUniversalValue(values,RecitationJournalStore.KEY,"s",String.class,"");
                    RecitationJournalStore.validate(raw,RecitationJournalStore.wordValidator(context));
                }catch(RuntimeException invalid){
                    throw new JSONException("Invalid recitation journal");
                }
            }
            validateDeferredWords(values,deferred);
            if(values.has(NativeFragilitySchedule.KEY)){
                try{NativeFragilitySchedule.decode((String)typedUniversalValue(values,NativeFragilitySchedule.KEY,"s",String.class,"[]"));}
                catch(RuntimeException invalid){throw new JSONException("Invalid native fragility schedule");}
            }
            if(values.has(VoiceFaultProfile.KEY)){
                int mask=(Integer)typedUniversalValue(values,VoiceFaultProfile.KEY,"i",Integer.class,VoiceFaultProfile.DEFAULT);
                if(mask<0||(mask&~VoiceFaultProfile.supportedMask())!=0)throw new JSONException("Invalid voice fault family mask");
            }
            try{
                java.util.Iterator<String> keys=values.keys();
                java.util.function.Predicate<RecitationJournal.Word> validator=null;
                while(keys.hasNext()){
                    String key=keys.next();
                    if(!key.startsWith(ActiveAidSession.PREFIX))continue;
                    if(validator==null)validator=RecitationJournalStore.wordValidator(context);
                    String raw=(String)typedUniversalValue(values,key,"s",String.class,"");
                    ActiveAidSession.validateStaged(key,raw,validator);
                }
            }catch(RuntimeException invalid){
                throw new JSONException("Invalid staged assistance evidence");
            }
            if(freeMem!=null){checkValues(freeMem);validateFreeMemory(freeMem);}
            validateReceipts(dashboard);
            validateActiveReview(values);
            int budget = (Integer) typedUniversalValue(values, HifzPrefs.UNIVERSAL_REVIEW_MINUTES, "i", Integer.class, 0);
            if (!ActiveReviewDurationPolicy.validProfileMinutes(budget))
                throw new JSONException("Invalid active review duration");
            if (values.has(HifzPrefs.UNIVERSAL_LEARNING) || values.has(HifzPrefs.UNIVERSAL_LEARNING_INDEX)
                    || values.has(HifzPrefs.UNIVERSAL_SETUP) || values.has(HifzPrefs.UNIVERSAL_DEEP)
                    || values.has(HifzPrefs.UNIVERSAL_MAINTENANCE)
                    || values.has(HifzPrefs.UNIVERSAL_LEARNING_LINES)
                    || values.has(HifzPrefs.UNIVERSAL_SABQI_REPS)
                    || values.has(HifzPrefs.UNIVERSAL_LEARNING_WEEKS)
                    || values.has(HifzPrefs.UNIVERSAL_ITQAN_HISTORY))
                validateUniversalProfile(values, GeometryRepository.get(context));
            synchronized(J10ReviewStore.LEGACY_STORE_LOCK) {
                SharedPreferences main=context.getSharedPreferences(PREFS_NAME,Context.MODE_PRIVATE);
                SharedPreferences ledger=context.getSharedPreferences(DASHBOARD_NAME,Context.MODE_PRIVATE);
                SharedPreferences legacy=context.getSharedPreferences(J10ReviewStore.NAME,Context.MODE_PRIVATE);
                SharedPreferences gate=context.getSharedPreferences(LEGACY_GATES,Context.MODE_PRIVATE);
                SharedPreferences journal=context.getSharedPreferences(JOURNAL_NAME,Context.MODE_PRIVATE);
                String beforeJson=snapshot(context).toString();
                String beforeHash=sha256(beforeJson);
                if(expectedRevision!=null && !beforeHash.equals(expectedRevision))throw new RestoreConflict();
                JSONObject entry=new JSONObject().put("before",beforeJson)
                    .put("sha256",beforeHash);
                if(!journal.edit().putString(JOURNAL_KEY,entry.toString()).commit())
                    throw new JSONException("Unable to prepare restore journal.");
                try {
                    replace(main,values);injectedProcessDeath("MAIN");
                    replace(ledger,dashboard);injectedProcessDeath("LEDGER");
                    replace(legacy,j10);injectedProcessDeath("J10");
                    replace(gate,gates);injectedProcessDeath("GATES");
                    if(freeMem!=null){
                        replace(context.getSharedPreferences(FREE_MEM_NAME,Context.MODE_PRIVATE),freeMem);
                        injectedProcessDeath("FREE_MEM");
                    }
                    restoreVoiceOptions(context,voice);
                    if(voice!=null)injectedProcessDeath("VOICE");
                    if(deferred!=null){
                        replace(VoiceQuickReview.deferredPreferences(context),deferred);
                        injectedProcessDeath("DEFERRED_WORDS");
                    }
                    if(!journal.edit().remove(JOURNAL_KEY).commit())
                        throw new JSONException("Unable to complete restore.");
                }catch(JSONException | RuntimeException failure) {
                    try{recoverIfNecessary(context);}
                    catch(RuntimeException recovery){failure.addSuppressed(recovery);}
                    if(failure instanceof JSONException)throw (JSONException)failure;
                    throw new JSONException("Restore aborted: "+failure.getMessage());
                }
                return values.length();
            }
        }
    }

    static void validateUniversalProfile(JSONObject values, GeometryRepository geometry) throws JSONException {
        try {
            if (!values.has(HifzPrefs.UNIVERSAL_LEARNING)) throw new JSONException("Parcours universel absent.");
            String raw = (String) typedUniversalValue(values, HifzPrefs.UNIVERSAL_LEARNING, "s", String.class, null);
            int index = (Integer) typedUniversalValue(values, HifzPrefs.UNIVERSAL_LEARNING_INDEX, "i", Integer.class, 0);
            int cursor = (Integer) typedUniversalValue(values, "sabqiLineCursor", "i", Integer.class, -1);
            boolean pending = (Boolean) typedUniversalValue(values, HifzPrefs.UNIVERSAL_SETUP, "b", Boolean.class, false);
            boolean deep = (Boolean) typedUniversalValue(values, HifzPrefs.UNIVERSAL_DEEP, "b", Boolean.class, false);
            boolean maintenance = (Boolean) typedUniversalValue(values, HifzPrefs.UNIVERSAL_MAINTENANCE, "b", Boolean.class, false);
            int reviewMinutes = (Integer) typedUniversalValue(values, HifzPrefs.UNIVERSAL_REVIEW_MINUTES, "i", Integer.class, 0);
            int lines = (Integer) typedUniversalValue(values, HifzPrefs.UNIVERSAL_LEARNING_LINES,
                "i", Integer.class, PreviewConfig.SABQI_LINES);
            int repetitions = (Integer) typedUniversalValue(values, HifzPrefs.UNIVERSAL_SABQI_REPS,
                "i", Integer.class, SabqiFortyFiveRecoveryPolicy.BASE);
            if (!SabqiFortyFiveRecoveryPolicy.validConfiguredBase(repetitions))
                throw new IllegalArgumentException("Invalid stored Sabqi repetitions");
            String weeks = (String) typedUniversalValue(values, HifzPrefs.UNIVERSAL_LEARNING_WEEKS,
                "s", String.class, "[]");
            var learningWeeks = WeeklyProgramPolicy.decodeDatedMasks(weeks, "days", 63, true);
            LocalDate today = HifzClock.today();
            int allowedDays = 6 - (deep ? 1 : 0) - (maintenance ? 1 : 0);
            int defaultDays = (Integer) typedUniversalValue(values, "learningDaysPerWeek", "i",
                Integer.class, com.quransafeguard.hifz.core.HifzSchedule.DEFAULT_LEARNING_DAYS_PER_WEEK);
            var effectiveWeek = learningWeeks.floorEntry(today);
            int activeDays = effectiveWeek == null ? defaultDays : Integer.bitCount(effectiveWeek.getValue());
            if (activeDays < 0 || activeDays > allowedDays)
                throw new IllegalArgumentException("Active learning calendar exceeds capacity");
            for (int mask : learningWeeks.tailMap(today, false).values()) {
                if (Integer.bitCount(mask) > allowedDays)
                    throw new IllegalArgumentException("Scheduled learning calendar exceeds capacity");
            }
            String disciplines = (String) typedUniversalValue(values, HifzPrefs.UNIVERSAL_ITQAN_HISTORY,
                "s", String.class, "[]");
            WeeklyProgramPolicy.decodeDatedMasks(disciplines, "disciplines", 3, false);
            var ranges = HifzPrefs.decodeRanges(raw);
            var span = UniversalLearningRoute.of(ranges, geometry).at(index);
            if (!ActiveReviewDurationPolicy.validProfileMinutes(reviewMinutes) || !HifzPrefs.validLearningVolume(lines)
                    || cursor < -1 || cursor > geometry.lineCount()
                    || span != null && cursor != -1 && (cursor < span.first || cursor > span.last)
                    || pending && (!ranges.isEmpty() || cursor != -1 || deep || maintenance))
                throw new IllegalArgumentException("Inconsistent learning checkpoint");
            String sabqi = (String) typedUniversalValue(values, HifzPrefs.SABQI_LESSON_SNAPSHOT,
                "s", String.class, "");
            if (!sabqi.isEmpty()) {
                JSONObject lesson = new JSONObject(sabqi);
                if (lesson.has("revealPending") && !(lesson.get("revealPending") instanceof Boolean))
                    throw new IllegalArgumentException("Invalid persisted Sabqi reveal");
                if (lesson.getInt("version") == SabqiFortyFiveRecoveryPolicy.CONFIGURED_VERSION)
                    validateConfiguredSabqi(values, lesson, span, cursor, geometry);
            }
            var acquired = HifzPrefs.decodeRanges((String) typedUniversalValue(values, "itqanRanges", "s", String.class, "[]"));
            var legacy = HifzPrefs.decodeRanges((String) typedUniversalValue(values, "legacyMurajaahPromotedRanges", "s", String.class, "[]"));
            var promoted = HifzPrefs.decodeRanges((String) typedUniversalValue(values, "promotedRanges", "s", String.class, "[]"));
            var outstanding = HifzPrefs.decodeRanges((String) typedUniversalValue(values, "unconsolidatedPromotedRanges", "s", String.class, "[]"));
            validateMaintenanceReviewRefs(values, geometry);
            int maintenanceSelection = (Integer) typedUniversalValue(values, JuzMaintenanceStore.SELECTION,
                "i", Integer.class, 0);
            if (maintenanceSelection < 0 || maintenanceSelection > JuzMaintenanceStore.MAX_SELECTION)
                throw new IllegalArgumentException("Invalid maintenance selection");
            int nextJuz = (Integer) typedUniversalValue(values, JuzMaintenanceStore.NEXT, "i", Integer.class, 1);
            if (nextJuz < 1 || nextJuz > 30) throw new IllegalArgumentException("Invalid next maintenance juz");
            String rawDraft = (String) typedUniversalValue(values, JuzMaintenanceStore.DRAFT, "s", String.class, null);
            if (rawDraft != null) {
                var draft = JuzMaintenanceStore.decodeDraft(rawDraft);
                if (!JuzMaintenanceStore.includesJuz(maintenanceSelection, draft.juz))
                    throw new IllegalArgumentException("Maintenance draft is outside its selection");
                acquired.addAll(legacy);
                acquired.addAll(HifzPrefs.consolidatedPromotedRanges(promoted, outstanding));
                JSONArray credited = new JSONArray((String) typedUniversalValue(values,
                    "v6AcquiredCreditLineIds", "s", String.class, "[]"));
                java.util.Set<String> lineIds = new java.util.LinkedHashSet<>();
                for (int i = 0; i < credited.length(); i++) lineIds.add(credited.getString(i));
                acquired.addAll(HifzPrefs.rangesFromVerses(geometry.allVersesFullyCredited(lineIds)));
                var corpus = com.quransafeguard.hifz.core.EligibleCorpus.Companion.of(acquired);
                var plan = JuzMaintenanceStore.plan(draft.juz, geometry, corpus);
                if (plan == null) throw new IllegalArgumentException("Maintenance juz is outside the acquired corpus");
                int available = draft.phase.correction() ? draft.revealed.size() : plan.pages.size();
                if (draft.index >= available || !plan.pages.containsAll(draft.revealed))
                    throw new IllegalArgumentException("Inconsistent maintenance checkpoint");
            }
        } catch (RuntimeException failure) {
            throw new JSONException("Parcours universel invalide dans la sauvegarde.");
        }
    }

    private static void validateMaintenanceReviewRefs(JSONObject values, GeometryRepository geometry) throws JSONException {
        for (Iterator<String> keys = values.keys(); keys.hasNext();) {
            String key = keys.next();
            if (key.startsWith(JuzMaintenanceStore.RECEIPT)) {
                LocalDate.parse(key.substring(JuzMaintenanceStore.RECEIPT.length()));
                typedUniversalValue(values,key,"s",String.class,null);
            }
            if (!key.startsWith(JuzMaintenanceStore.REVIEW_PENDING)) continue;
            String date = key.substring(JuzMaintenanceStore.REVIEW_PENDING.length());
            LocalDate.parse(date);
            String receipt = (String) typedUniversalValue(values,JuzMaintenanceStore.RECEIPT+date,"s",String.class,"");
            String unit = (String) typedUniversalValue(values,key,"s",String.class,"");
            if (receipt.trim().isEmpty() || geometry.linesForExactIds(
                    ConsolidationPhysicalUnitPolicy.decodeLineUnit(unit)).isEmpty())
                throw new IllegalArgumentException("Invalid weekly maintenance review evidence");
        }
    }

    private static void validateConfiguredSabqi(JSONObject values, JSONObject lesson,
            UniversalLearningRoute.Span span, int cursor, GeometryRepository geometry) throws JSONException {
        int base = lesson.getInt("base");
        int target = lesson.getInt("target");
        int reps = lesson.getInt("reps");
        int assisted = lesson.getInt("assisted");
        int passReveals = lesson.getInt("passReveals");
        int end = lesson.getInt("end");
        LocalDate.parse(lesson.getString("date"));
        if (span == null || cursor < span.first || lesson.getInt("start") != cursor
                || end < cursor || end > span.last || lesson.getString("sessionId").isEmpty()
                || !SabqiFortyFiveRecoveryPolicy.validConfiguredTarget(base,target)
                || reps < 0 || reps > target || assisted < 0 || assisted > reps
                || passReveals < 0 || passReveals > assisted || reps == target && passReveals != 0
                || reps != (Integer) typedUniversalValue(values, "sabqiRep", "i", Integer.class, 0)
                || assisted != (Integer) typedUniversalValue(values, "sabqiAssisted", "i", Integer.class, 0))
            throw new IllegalArgumentException("Invalid configured Sabqi checkpoint");
        var block = geometry.fiveLineBlock(cursor,end);
        if (block.endLineIndex != end || !lesson.getJSONArray("lines").toString().equals(new JSONArray(block.lineIds).toString()))
            throw new IllegalArgumentException("Invalid physical lines in configured Sabqi checkpoint");
    }

    private static Object typedUniversalValue(JSONObject values, String key, String tag,
            Class<?> type, Object fallback) throws JSONException {
        if (!values.has(key)) return fallback;
        JSONObject entry = values.getJSONObject(key);
        Object value = entry.get("v");
        if (!tag.equals(entry.getString("t")) || !type.isInstance(value))
            throw new JSONException("Type de donnée invalide pour le parcours universel.");
        return value;
    }

    private static void injectedProcessDeath(String store) {
        if(store.equals(failAfterStoreForTest))
            throw new AssertionError("Simulated process death after "+store);
    }

    private static void validateReceipts(JSONObject dashboard) throws JSONException {
        JSONObject watermark=dashboard.getJSONObject(COVERAGE_KEY);
        if(!"s".equals(watermark.getString("t")))
            throw new JSONException("Invalid attendance coverage type.");
        try{java.time.LocalDate.parse(watermark.getString("v"));}
        catch(RuntimeException invalid){throw new JSONException("Invalid attendance coverage date.");}
        if(!dashboard.has("completed_session_keys_v1"))return;
        JSONObject entry=dashboard.getJSONObject("completed_session_keys_v1");
        if(!"s".equals(entry.getString("t")))
            throw new JSONException("Invalid completion ledger type.");
        JSONArray keys=new JSONArray(entry.getString("v"));
        for(int i=0;i<keys.length();i++){
            String key=keys.getString(i);
            int separator=key.indexOf('|');
            if(separator<=0 || separator==key.length()-1)
                throw new JSONException("Invalid completion receipt.");
            try{java.time.LocalDate.parse(key.substring(0,separator));}
            catch(RuntimeException invalid){throw new JSONException("Invalid receipt date.");}
        }
    }

    /** Refuse malformed or impossible free-reading state before writing any store. */
    private static void validateFreeMemory(JSONObject state) throws JSONException {
        for(Iterator<String> keys=state.keys();keys.hasNext();){
            String key=keys.next();
            if(!("page".equals(key)||"count".equals(key)||"mask".equals(key)
                    ||"start".equals(key)||"end".equals(key)))
                throw new JSONException("Clé de mémorisation libre inconnue : "+key);
            JSONObject entry=state.getJSONObject(key);
            if("page".equals(key)||"count".equals(key)||"mask".equals(key)){
                if(!"i".equals(entry.getString("t")) || !(entry.get("v") instanceof Integer))
                    throw new JSONException("Type numérique invalide : "+key);
                int value=entry.getInt("v");
                if(("page".equals(key)&&(value<1||value>604))
                    ||("count".equals(key)&&(value<0||value>1000000))
                    ||("mask".equals(key)&&value!=0&&value!=25&&value!=50&&value!=75&&value!=100))
                    throw new JSONException("Valeur de mémorisation libre invalide : "+key);
            }else if(!"s".equals(entry.getString("t")))
                throw new JSONException("Type de passage invalide : "+key);
        }
    }

    private static JSONObject encoded(Map<String,?> all) throws JSONException {
        JSONObject out=new JSONObject();
        for(Map.Entry<String,?> e:new TreeMap<>(all).entrySet())out.put(e.getKey(),encode(e.getValue()));
        return out;
    }

    /** Validate the new journals BEFORE the restore transaction touches local progress. */
    static void validateActiveReview(JSONObject values) throws JSONException {
        try{
            Iterator<String> keys=values.keys();
            while(keys.hasNext()){
                String key=keys.next();
                boolean occurrence=key.startsWith(ActiveReviewCoverage.OCCURRENCE_KEY+"|");
                boolean coverage=key.startsWith(ActiveReviewCoverage.KEY+"|")||occurrence;
                boolean draft=key.startsWith(ActiveReviewSlots.DRAFT+"|");
                boolean correction=key.equals(ActiveReviewCorrectionStore.KEY_STATE)
                    ||key.startsWith(ActiveReviewCorrectionStore.KEY_STATE+"|");
                boolean queue=key.equals(ActiveReviewCorrectionStore.KEY_QUEUE);
                boolean revealed=key.equals(ActiveReviewCorrectionStore.KEY_REVEALED)
                    || key.startsWith(ActiveReviewCorrectionStore.KEY_REVEALED+"|");
                if(!coverage&&!correction&&!queue&&!draft&&!revealed)continue;
                JSONObject entry=values.getJSONObject(key);
                if(!"s".equals(entry.getString("t"))||!(entry.get("v") instanceof String))
                    throw new IllegalArgumentException("Invalid active-review journal type");
                String raw=entry.getString("v");
                if(draft){
                    String[] scope=key.substring(ActiveReviewSlots.DRAFT.length()+1).split("\\|",-1);
                    if(scope.length!=2)throw new IllegalArgumentException("Invalid draft scope");
                    java.time.LocalDate.parse(scope[0]);
                    ActiveReviewSlots.Slot.valueOf(scope[1]);
                    ActiveReviewSlots.decodeDraft(raw);
                }else if(revealed){
                    java.time.LocalDate date = null;
                    if (!key.equals(ActiveReviewCorrectionStore.KEY_REVEALED)) {
                        String[] scope = key.substring(ActiveReviewCorrectionStore.KEY_REVEALED.length()+1)
                            .split("\\|", -1);
                        if (scope.length != 2) throw new IllegalArgumentException("Invalid reveal scope");
                        date = java.time.LocalDate.parse(scope[0]);
                        ActiveReviewSlots.Slot.valueOf(scope[1]);
                    }
                    ActiveReviewCorrectionStore.validateRevealJournal(raw, date);
                }else if(queue){
                    ActiveReviewCorrectionStore.decodeQueue(raw);
                }else if(correction){
                    ActiveReviewCorrectionStore.State state=ActiveReviewCorrectionStore.decodeState(raw);
                    if(state==null)throw new IllegalArgumentException("Empty correction state");
                    if(state.correctionElapsedMs>900_000L)
                        throw new IllegalArgumentException("Correction exceeds maximum duration");
                    if(key.startsWith(ActiveReviewCorrectionStore.KEY_STATE+"|")
                            &&!key.endsWith("|manual")){
                        String suffix=key.substring(ActiveReviewCorrectionStore.KEY_STATE.length()+1);
                        String[] parts=suffix.split("\\|",-1);
                        if(parts.length!=2||!state.date.equals(parts[0]))
                            throw new IllegalArgumentException("Invalid correction scope");
                        ActiveReviewSlots.Slot.valueOf(parts[1]);
                        JSONObject proof = values.optJSONObject(ActiveReviewCoverage.KEY + "|" + suffix);
                        JSONObject precise = values.optJSONObject(ActiveReviewCoverage.OCCURRENCE_KEY + "|" + suffix);
                        String stored = ActiveReviewCoverage.resolveStoredProof(
                            proof == null ? null : proof.getString("v"),
                            precise == null ? null : precise.getString("v"));
                        if (stored != null)
                            ActiveReviewCoverage.restoreTraversal(stored, state.start, state.end);
                    }
                }else{
                    String prefix=occurrence ? ActiveReviewCoverage.OCCURRENCE_KEY : ActiveReviewCoverage.KEY;
                    String suffix=key.substring(prefix.length()+1);
                    JSONObject old = values.optJSONObject(ActiveReviewCoverage.KEY+"|"+suffix);
                    String selected = occurrence
                        ? ActiveReviewCoverage.resolveStoredProof(old == null ? null : old.getString("v"), raw)
                        : ActiveReviewCoverage.resolveStoredProof(raw, null);
                    ActiveReviewCoverage.decode(selected);
                    String[] parts=suffix.split("\\|",-1);
                    if(parts.length!=2)throw new IllegalArgumentException("Invalid coverage scope");
                    java.time.LocalDate.parse(parts[0]);
                    ActiveReviewSlots.Slot.valueOf(parts[1]);
                    JSONObject receipt=values.getJSONObject("activeReviewReceiptV1|"+suffix);
                    if(!"s".equals(receipt.getString("t"))||receipt.getString("v").isEmpty())
                        throw new IllegalArgumentException("Coverage without receipt");
                }
            }
        }catch(RuntimeException invalid){
            throw new JSONException("Journal de révision invalide ; restauration refusée.");
        }
    }

    private static void checkValues(JSONObject values) throws JSONException {
        if(values.has("schema")) {
            JSONObject schema=values.getJSONObject("schema");
            Object number=schema.get("v");
            // JSONObject.getInt coerces strings and fractions; SharedPreferences does not.
            if(!"i".equals(schema.getString("t")) || !(number instanceof Integer)
                    || (Integer)number<1 || (Integer)number>PreviewConfig.SCHEMA_VERSION)
                throw new JSONException("Schéma de progression invalide ou non pris en charge.");
        }
        Iterator<String> keys=values.keys();
        while(keys.hasNext()){
            String key=keys.next();
            if(key.isEmpty())throw new JSONException("Clé de sauvegarde vide.");
            JSONObject entry=values.getJSONObject(key);
            String type=entry.getString("t");
            Object value=entry.get("v");
            boolean valid;
            switch(type){
                case "b": valid=value instanceof Boolean; break;
                case "i": valid=value instanceof Integer; break;
                // A serialized long within int range is parsed as an Integer by Android.
                case "l": valid=value instanceof Integer || value instanceof Long; break;
                case "f": valid=value instanceof Number && Float.isFinite(((Number)value).floatValue()); break;
                case "s": valid=value instanceof String; break;
                case "set": valid=value instanceof JSONArray && isStringSet((JSONArray)value); break;
                default: valid=false; break;
            }
            if(!valid)throw new JSONException("Valeur de sauvegarde invalide : "+key);
        }
    }

    private static void validateProgression(JSONObject values) throws JSONException {
        int schema = values.getJSONObject("schema").getInt("v");
        try {
            LocalDate.parse(requireProgressString(values, "programStartDate"));
            for (String key : new String[]{"itqanCursor", "murajaahCursor"}) {
                GeometryRepository.parseVerse(requireProgressString(values, key));
            }
            // Schema 1 migrations fill these fields when absent.
            if (schema >= 2) {
                for (String key : new String[]{"sabqiStart", "sabqiEnd", "itqanRotationStart"}) {
                    GeometryRepository.parseVerse(requireProgressString(values, key));
                }
            }
        } catch (RuntimeException invalid) {
            throw new JSONException("Date ou position coranique invalide dans la sauvegarde.");
        }
        if (schema < 6) return;
        for (String key : new String[]{"v6LearnedLineIds", "v6StabilizedLineIds", "v6AcquiredCreditLineIds"}) {
            JSONArray ids = new JSONArray(requireProgressString(values, key));
            if (!isStringSet(ids))
                throw new JSONException("Liste de progression invalide : " + key);
        }
    }

    private static String requireProgressString(JSONObject values, String key) throws JSONException {
        JSONObject entry = values.getJSONObject(key);
        if (!"s".equals(entry.getString("t")))
            throw new JSONException("Type de progression invalide : " + key);
        return entry.getString("v");
    }

    private static boolean isStringSet(JSONArray array) {
        Set<String> seen=new LinkedHashSet<>();
        for(int i=0;i<array.length();i++){
            Object value=array.opt(i);
            if(!(value instanceof String) || !seen.add((String)value))return false;
        }
        return true;
    }

    private static void replace(SharedPreferences store, JSONObject values) throws JSONException {
        SharedPreferences.Editor editor=store.edit().clear();
        Iterator<String> keys=values.keys();
        while(keys.hasNext()){
            String key=keys.next();
            apply(editor,key,values.getJSONObject(key));
        }
        if(!editor.commit())throw new JSONException("Échec de l'écriture de la sauvegarde.");
    }

    private static JSONObject encode(Object value) throws JSONException {
        JSONObject entry = new JSONObject();
        if (value instanceof Boolean) {
            entry.put("t", "b").put("v", value);
        } else if (value instanceof Integer) {
            entry.put("t", "i").put("v", value);
        } else if (value instanceof Long) {
            entry.put("t", "l").put("v", value);
        } else if (value instanceof Float) {
            entry.put("t", "f").put("v", (double)(Float)value);
        } else if (value instanceof String) {
            entry.put("t", "s").put("v", value);
        } else if (value instanceof Set) {
            JSONArray array = new JSONArray();
            Set<String> sorted = new TreeSet<>();
            for (Object item : (Set<?>)value) sorted.add((String)item);
            for (String item : sorted) array.put(item);
            entry.put("t", "set").put("v", array);
        } else {
            throw new JSONException("Type de préférence non pris en charge : "+value.getClass());
        }
        return entry;
    }

    private static void apply(SharedPreferences.Editor editor,String key,JSONObject entry) throws JSONException {
        switch(entry.getString("t")){
            case "b": editor.putBoolean(key,entry.getBoolean("v"));break;
            case "i": editor.putInt(key,entry.getInt("v"));break;
            case "l": editor.putLong(key,entry.getLong("v"));break;
            case "f": editor.putFloat(key,(float)entry.getDouble("v"));break;
            case "s": editor.putString(key,entry.getString("v"));break;
            case "set": {
                JSONArray array=entry.getJSONArray("v");
                LinkedHashSet<String> items=new LinkedHashSet<>();
                for(int i=0;i<array.length();i++)items.add(array.getString(i));
                editor.putStringSet(key,items);
                break;
            }
            default:throw new JSONException("Type de sauvegarde inconnu.");
        }
    }
}
