import java.util.Properties
import java.nio.file.Files
import java.security.KeyStore
import java.security.MessageDigest
plugins {
    id("com.android.application")
}

// Separate intermediates prevent private/public incremental asset contamination.
val v4PrivateTest = providers.environmentVariable("HAAFIDH_V4_PRIVATE_TEST").orNull == "1"
val private114 = v4PrivateTest || System.getenv("AYAH_THEMES_PRIVATE_114") == "1"
// Only the user-approved 1.17.5 isolated BOOX test build uses this opt-in.
val boox1175Preview = private114 && System.getenv("HAAFIDH_1175_PRIVATE_DEBUG") == "1"
// Explicit opt-in: private corpus belongs in an official in-place RELEASE only on a
// trusted offline assembler; ordinary debug previews always keep their suffix.
val privateReleaseUpgrade = private114 && System.getenv("HIFZ_PRIVATE_RELEASE_UPGRADE") == "1"
// STAGING BRANCH ONLY: compile an UNSIGNED public-asset skeleton on CI.
// Private assets are never uploaded. A separate LOCAL v2 signing step
// inserts the nine audited private assets and uses historical GitHub signer.
if (v4PrivateTest) layout.buildDirectory.set(file("build-private-v4-test"))
else if (private114) layout.buildDirectory.set(file("build-private114"))
val translationReviewDirectory = providers.environmentVariable("HAAFIDH_TRANSLATION_REVIEW_DIR").orNull?.let { file(it) }
val translationReviewStage = System.getenv("HAAFIDH_TRANSLATION_REVIEW_STAGE") == "1"
val translationReview = translationReviewDirectory != null || translationReviewStage
if (translationReviewStage) {
    check(private114 && !privateReleaseUpgrade && translationReviewDirectory == null
        && System.getenv("HIFZ_KEYSTORE_PATH").isNullOrBlank()
        && !file("src/private114/assets").exists()) {
        "Editorial staging is limited to a code-only test build"
    }
}
val translationReviewHashes = mapOf(
    "CHIADMI_REVIEW_SHA256" to providers.environmentVariable("HAAFIDH_CHIADMI_REVIEW_SHA256").orElse("").get(),
    "LOO_NGAABU_REVIEW_SHA256" to providers.environmentVariable("HAAFIDH_WOLOF_REVIEW_SHA256").orElse("").get()
)
if (translationReview) {
    check(translationReviewHashes.values.all { it.matches(Regex("[a-f0-9]{64}")) }) {
        "Editorial review requires two SHA-256 values"
    }
}
if (translationReviewDirectory != null) {
    check(private114 && !privateReleaseUpgrade && System.getenv("HIFZ_KEYSTORE_PATH").isNullOrBlank()
            && !System.getenv("GITHUB_ACTIONS").equals("true", ignoreCase = true)) {
        "Editorial review is limited to the isolated private preview"
    }
    val files = mapOf(
        "reading_review/fr.chiadmi.sqlite" to "CHIADMI_REVIEW_SHA256",
        "reading_review/wo.loo_ngaabu.sqlite" to "LOO_NGAABU_REVIEW_SHA256"
    )
    val staged = translationReviewDirectory.walkTopDown().filter { it.isFile }.associateBy {
        it.relativeTo(translationReviewDirectory).invariantSeparatorsPath
    }
    check(staged.keys == files.keys) { "Unexpected editorial review asset inventory" }
    files.forEach { (path, hash) ->
        val asset = staged.getValue(path)
        check(!Files.isSymbolicLink(asset.toPath()) && asset.length() in 1L..(64L * 1024 * 1024)) {
            "Invalid editorial review asset"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(asset.readBytes())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        check(digest == translationReviewHashes.getValue(hash)) {
            "Editorial review asset fingerprint mismatch"
        }
    }
}


val generatedHifzAssetsDir = layout.buildDirectory.dir("generated/hifzAssets").get().asFile
val generatedHifzTafsirDir = layout.buildDirectory.dir("generated/hifzTafsir").get().asFile
val hifzTafsirSourceDir = rootProject.file("app/src/plus/assets/tafsir")
val generatedSemanticAssetsDir = layout.buildDirectory.dir("generated/semanticAssets").get().asFile
// New coordinate-only asset; generated side-by-side until API compatibility is proven.
val generatedQuranicCueAssetsDir = layout.buildDirectory.dir("generated/quranicCueAssets").get().asFile
val quranicCueOutput = generatedQuranicCueAssetsDir.resolve("quranic/quranic_cues_v1.json")
// Frozen audited semantic corpus (V2.1 boundaries + V2.3 integrity overlay) behind the Al-Munīr
// amorces; SemanticPassageRepository re-checks both SHA-256 values at runtime and fails closed.
val semanticV21SourceDir = file("src/main/semantic-source/v2_1")
val semanticV21Output = generatedSemanticAssetsDir.resolve("semantic/semantic_passages_v2_1.json")
val semanticV23TitleSourceDir = file("src/main/semantic-source/v2_3_titles")
val semanticV23TitleOutput = generatedSemanticAssetsDir.resolve("semantic/semantic_titles_v2_3.json")
// Exact Quran-word boxes (quran-ws/quran-svg-elements v1.1.2) used only by the Quiz prompt.
val quranWordGeometrySourceDir = file("src/main/word-source/quran-ws-v1.1.2")
val hasReleaseSigning = !System.getenv("HIFZ_KEYSTORE_PATH").isNullOrBlank()
val privateReleaseAssets = rootProject.file("scripts/haafidh_210_private_assets.sha256").readLines().associate { line ->
    val (sha, path) = line.split("  ", limit = 2)
    path to sha
}
// Only the CP-08P staging workflow opts into the separate personal phone-pilot ID.
val cp08BaqaraPilot = System.getenv("CP08_BAQARAH_PILOT") == "1"

val prepareHifzTafsirRelease by tasks.registering(Exec::class) {
    inputs.dir(hifzTafsirSourceDir)
    inputs.file(rootProject.file("scripts/prepare_hifz_tafsir_release.py"))
    outputs.dir(generatedHifzTafsirDir)
    commandLine(
        "python3",
        rootProject.file("scripts/prepare_hifz_tafsir_release.py").absolutePath,
        hifzTafsirSourceDir.absolutePath,
        generatedHifzTafsirDir.absolutePath
    )
}

val prepareSemanticV21 by tasks.registering(Exec::class) {
    inputs.dir(semanticV21SourceDir)
    inputs.file(rootProject.file("scripts/materialize_semantic_v2_1.py"))
    outputs.file(semanticV21Output)
    commandLine(
        "python3",
        rootProject.file("scripts/materialize_semantic_v2_1.py").absolutePath,
        semanticV21SourceDir.absolutePath,
        semanticV21Output.absolutePath
    )
}

val prepareSemanticV23Titles by tasks.registering(Exec::class) {
    dependsOn(prepareSemanticV21)
    inputs.file(semanticV21Output)
    inputs.dir(semanticV23TitleSourceDir)
    inputs.file(rootProject.file("scripts/materialize_semantic_v2_3_titles.py"))
    outputs.file(semanticV23TitleOutput)
    commandLine(
        "python3",
        rootProject.file("scripts/materialize_semantic_v2_3_titles.py").absolutePath,
        semanticV21Output.absolutePath,
        semanticV23TitleSourceDir.absolutePath,
        semanticV23TitleOutput.absolutePath
    )
}

val verifyQuranWordGeometry by tasks.registering(Exec::class) {
    inputs.dir(quranWordGeometrySourceDir)
    inputs.file(rootProject.file("scripts/verify_quran_word_boxes.py"))
    commandLine(
        "python3",
        rootProject.file("scripts/verify_quran_word_boxes.py").absolutePath,
        quranWordGeometrySourceDir.absolutePath
    )
}

val prepareQuranicCueCoordinates by tasks.registering(Exec::class) {
    dependsOn(prepareSemanticV21, verifyQuranWordGeometry)
    inputs.file(semanticV21Output)
    inputs.dir(quranWordGeometrySourceDir)
    inputs.file(rootProject.file("scripts/extract_quranic_cues_v1.py"))
    outputs.file(quranicCueOutput)
    commandLine(
        "python3",
        rootProject.file("scripts/extract_quranic_cues_v1.py").absolutePath,
        semanticV21Output.absolutePath,
        quranWordGeometrySourceDir.absolutePath,
        quranicCueOutput.absolutePath
    )
}

val prepareHifzAssets by tasks.registering(Sync::class) {
    dependsOn(prepareHifzTafsirRelease, prepareSemanticV21, prepareSemanticV23Titles,
              prepareQuranicCueCoordinates, verifyQuranWordGeometry)
    into(generatedHifzAssetsDir)
    from(rootProject.file("app/src/main/assets/mushaf")) { into("mushaf") }
    from(rootProject.file("app/src/main/assets/reader109/geometry.json")) { into("reader109") }
    from(rootProject.file("app/src/main/assets/reader109/waqf.json")) { into("reader109") }
    from(quranWordGeometrySourceDir) { into("reader109/word-boxes") }
    from(generatedHifzTafsirDir) { into("tafsir") }
    from(generatedSemanticAssetsDir)
    // Staged but NOT consumed by Hifz engines until the facade passes parity tests.
    from(generatedQuranicCueAssetsDir)
}

val verifyHifzProductBoundary by tasks.registering {
    doLast {
        val manifest = file("src/main/AndroidManifest.xml").readText()
        check(!manifest.contains("AccessibilityService", ignoreCase = true)) { "Quran Hifz must not package an Accessibility service." }
        check(!manifest.contains("<queries>")) { "Quran Hifz must not query or enumerate external applications." }
        check(!manifest.contains("QUERY_ALL_PACKAGES")) { "Quran Hifz must never request broad package visibility." }
        check(!manifest.contains("BIND_ACCESSIBILITY_SERVICE")) { "Quran Hifz must never request Safeguard blocking privileges." }

        // The standard Quran Hifz edition is offline. The shared source and offline stub
        // cannot reference network APIs. Existing network-enabled Carryover uses its own
        // explicitly selected source set for user-initiated public word-reference downloads.
        check(!manifest.contains("android.permission.INTERNET")) { "Quran Hifz must stay offline: no INTERNET permission." }
        val sourceFiles = fileTree("src/main") { include("**/*.java", "**/*.kt", "**/*.xml") }.files +
            fileTree("src/offlineWordAudio") { include("**/*.java", "**/*.kt", "**/*.xml") }.files
        val networkMarkers = listOf(
            "com.google.mlkit", "RemoteModelManager", "DigitalInkRecognition",
            "java.net.HttpURLConnection", "java.net.URLConnection", "okhttp", "Retrofit", "WebSocket"
        )
        val filesWithNetworkMarkers = sourceFiles.filter { f -> networkMarkers.any { f.readText().contains(it) } }
        check(filesWithNetworkMarkers.isEmpty()) {
            "No network-capable code may exist in an offline app: found in ${filesWithNetworkMarkers.map { it.name }}"
        }

        val sourceText = sourceFiles.joinToString("\n") { it.readText() }
        listOf("QuranAccessibilityService","ProtectedApps","GuardPrefs.protectedPackages","UsageCyclePolicy","UnlockBudgetIntegrity").forEach { forbidden ->
            check(!sourceText.contains(forbidden)) { "Safeguard-only symbol leaked into Quran Hifz: $forbidden" }
        }
    }
}

val verifyHifzCosmeticContract by tasks.registering {
    doLast {
        val audio = file("src/main/java/com/quransafeguard/hifz/preview/HifzAudioDialog.java").readText()
        val session = file("src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java").readText()
        val study = file("src/main/java/com/quransafeguard/hifz/preview/StudyReaderActivity.java").readText()
        val settings = file("src/main/java/com/quransafeguard/hifz/preview/SettingsActivity.java").readText()
        val main = file("src/main/java/com/quransafeguard/hifz/preview/MainActivity.java").readText()
        val ui = file("src/main/java/com/quransafeguard/hifz/preview/Ui.java").readText()

        check(!audio.contains("android.app.Dialog") && !audio.contains("new Dialog(")) {
            "BOOX audio must be inline, never a modal Dialog."
        }
        check(audio.contains("attachInline") && audio.contains("detachInline")) {
            "Audio controller must expose explicit inline attach/detach lifecycle."
        }
        // 2026-12-08 user-approved Reading simplification: reuse the same compact,
        // offline inline player, never a second engine or a modal audio surface.
        check(session.contains("audioHost")
                && session.contains("audioPlayer.attachInline(audioHost")
                && study.contains("readingAudioHost")
                && study.contains("new HifzAudioDialog(this,mushaf,verses)")
                && study.contains("readingAudio.attachInline(readingAudioHost)")
                && study.contains("new HifzAudioGate(this).installed()")
                && !study.contains("new MediaPlayer(")
                && audio.contains("suspendPlayback()")) {
            "Structured Hifz and Lecture must reuse the local inline player and preserve playback through pause."
        }
        check(ui.contains("iconButton") && ui.contains("settingRow")) {
            "Compact icon hit-targets and settings rows are required by the BOOX cosmetic contract."
        }
        check(settings.contains("Ui.settingRow")) {
            "Settings must be predominantly row-based instead of button-card based."
        }
        check(!main.contains("Ui.panel(todayAction)")) {
            "Home Today launcher must stay lightweight rather than render as a dashboard card."
        }
        check(study.contains("readerActions") && study.contains("pageRail")) {
            "Reader actions and page slider must be separate compact surfaces."
        }
        check(study.contains("title.setSingleLine(true)")
                && study.contains("tafsirTextControl")
                && study.contains("PopupMenu")
                && study.contains("showTafsirEditionMenu")
                && study.contains("available.size() <= 1")
                && !study.contains("tafsirEditionButton")) {
            "Tafsir source selection must stay compact, hide unavailable authors, and use one dropdown only when needed."
        }
    }
}

val verifyHifzConvergenceRules by tasks.registering {
    doLast {
        val config = file("src/main/java/com/quransafeguard/hifz/preview/PreviewConfig.java").readText()
        val core = rootProject.file("hifz-core/src/main/kotlin/com/quransafeguard/hifz/core/HifzCore.kt").readText()
        val session = file("src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java").readText()
        val settings = file("src/main/java/com/quransafeguard/hifz/preview/SettingsActivity.java").readText()
        val main = file("src/main/java/com/quransafeguard/hifz/preview/MainActivity.java").readText()
        val study = file("src/main/java/com/quransafeguard/hifz/preview/StudyReaderActivity.java").readText()
        val reader = file("src/main/assets/hifzreader/reader.js").readText()
        val prefs = file("src/main/java/com/quransafeguard/hifz/preview/HifzPrefs.java").readText()
        val audioPack = file("src/main/java/com/quransafeguard/hifz/preview/HifzAudioPack.java").readText()
        val audio = file("src/main/java/com/quransafeguard/hifz/preview/HifzAudioDialog.java").readText()
        val mushaf = file("src/main/java/com/quransafeguard/hifz/preview/MushafView.java").readText()
        val eink = file("src/main/java/com/quransafeguard/hifz/preview/EinkController.java").readText()
        val manifest = file("src/main/AndroidManifest.xml").readText()

        check(core.contains("EVENING_REVIEW_MINUTES = 30")
                && core.contains("CONSOLIDATION_MINUTES = 30")
                && core.contains("ANCHORING_ENVELOPE_MINUTES = 60")
                && core.contains("MAINTENANCE_MINUTES = 45")
                && core.contains("ACTIVE_REVIEW_MINUTES = 15")) {
            "Fixed timed sessions must be defined by HifzSchedule, not duplicate PreviewConfig constants."
        }
        check(session.contains("MURAJAAH_ACTIVE") && session.contains("renderMurajaahActive")) {
            "The daily masked-recall Révision active must run before the passive Entretien."
        }
        check(config.contains("ITQAN_VISIBLE_REPS_WORKING = 15"))
        check(config.contains("ITQAN_100_REPS_WORKING = 10"))
        check(config.contains("ITQAN_TOTAL_REPS = 40")) { "Full promoted-page Ancrage must keep the ×40 protocol." }
        check(config.contains("ITQAN_LIGHT_VISIBLE_REPS = 20")
                && config.contains("ITQAN_LIGHT_25_REPS = 0")
                && config.contains("ITQAN_LIGHT_50_REPS = 5")
                && config.contains("ITQAN_LIGHT_75_REPS = 5")
                && config.contains("ITQAN_LIGHT_100_REPS = 5")
                && config.contains("ITQAN_LIGHT_TOTAL_REPS = 35")) {
            "Reconstruction Ancrage must stay on 35 repetitions: 20 visible + 5/5/5 masked."
        }
        check(config.contains("EINK_AUDIO_CHANGES_BEFORE_FULL_CLEAN_WORKING = 6")) { "Audio needs its own anti-ghosting cleanup cadence." }
        check(config.contains("fractionatedBlockSizes")
                && config.contains("fractionatedBlockStart")
                && config.contains("fractionatedBlockLength")) {
            "Le découpage de l'Ancrage fractionné doit rester une fonction pure et testable."
        }
        check(session.contains("Stabilisation") && !session.contains("Ancrage fractionné")) {
            "Le libellé visible du mode structuré doit rester Stabilisation."
        }
        check(!session.contains("Consolidation fractionnée")) {
            "Consolidation désigne RECENT_SABQI_REVIEW et ne doit pas nommer la Stabilisation."
        }
        check(settings.contains("R.string.programme_feedback_rotation_difficult")
                && listOf("values", "values-en", "values-wo").all { locale ->
                    file("src/main/res/$locale/programme_feedback_strings.xml").readText()
                        .contains("name=\"programme_feedback_rotation_difficult\"")
                }) {
            "Le réglage durable du protocole fractionné doit rester accessible dans les Paramètres."
        }

        check(!session.contains("Faite avec aide")) { "Old ambiguous assisted button must not return." }
        check(!session.contains("Stable sans aide")) { "A fault-free Consolidation must not directly promote a block." }
        check(!session.contains("markFirstRecentStable")) { "Consolidation actions must target the displayed block." }
        check(!session.contains("reconcileStablePromotions")) { "Review quality must not directly promote to Ancrage." }
        check(session.contains("validateConsolidationFinalReview") && session.contains("validateLearningFinalReview")) {
            "Recent work must only reach Acquis through the weekly snowball's Sunday ×5 final review."
        }
        check(!session.contains("À renforcer")) {
            "The canonical schema6 flow must not expose the obsolete reinforcement action."
        }
        val readerLocales = listOf("values", "values-en", "values-wo")
        check(session.contains("R.drawable.ic_ui_reveal")
                && session.contains("R.string.itqan_reader_reveal")
                && readerLocales.all { locale ->
                    file("src/main/res/$locale/universal_strings.xml").readText()
                        .contains("name=\"itqan_reader_reveal\"")
                }) {
            "The explicit reveal action must retain its icon and localized label in FR, EN and WO."
        }
        check(session.contains("R.string.session_feedback_ready_confirm") && session.contains("validateSabqi")
                && session.contains("validateItqan") && readerLocales.all { locale ->
                    file("src/main/res/$locale/session_feedback_strings.xml").readText()
                        .contains("name=\"session_feedback_ready_confirm\"")
                }) {
            "Leçon neuve and Ancrage completion must require explicit persisted validation."
        }
        // Explicit exception approved for the finite Fragilités queue only.
        val correctionStart = session.indexOf("private void renderActiveCorrection()")
        val correctionEnd = session.indexOf("private boolean isCurrentCorrectionRender", correctionStart)
        check(correctionStart >= 0 && correctionEnd > correctionStart)
        val ordinarySession = session.substring(0, correctionStart) + session.substring(correctionEnd)
        check(!ordinarySession.contains("Page suivante") && !ordinarySession.contains("Page précédente")
            && !ordinarySession.contains("R.string.fragility_next") && !ordinarySession.contains("R.string.fragility_previous")) {
            "Ordinary Hifz sessions must retain swipe/hardware page turns."
        }
        val fragilityReader = session.substring(correctionStart, correctionEnd)
        check(fragilityReader.contains("R.string.fragility_next") && fragilityReader.contains("R.string.fragility_previous")
            && fragilityReader.contains("navigateFragility(generation,1)")
            && fragilityReader.contains("navigateFragility(generation,-1)")) {
            "Only the correction queue may offer explicit previous/next actions."
        }
        check(!session.contains("heading = Ui.bookText")) {
            "Structured Hifz modes must not waste Mushaf height on a separate mode title."
        }
        check(session.contains("LinearLayout controlBar = Ui.row(this)")) {
            "Session actions and offline audio must share one compact bottom control row."
        }
        check(session.contains("R.drawable.ic_ui_audio,getString(R.string.free_mem_audio),v->openAudio()")
                && session.contains("gate.installed()")
                && readerLocales.all { locale ->
                    file("src/main/res/$locale/universal_strings.xml").readText()
                        .contains("name=\"free_mem_audio\"")
                }) {
            "Audio control must stay visible and route to Settings until the local pack is installed."
        }

        check(settings.contains("getString(R.string.settings_add_range),getString(R.string.settings_new_range),v->chooseStabilizationRange(null,-1)")
                && settings.contains("chooseVerse(getString(R.string.settings_rotation_picker),prefs.itqanRotationStart(),this::setRotationStart)")
                && readerLocales.all { locale ->
                    val labels = file("src/main/res/$locale/settings_strings.xml").readText()
                    listOf("settings_add_range", "settings_new_range", "settings_rotation_picker").all { key ->
                        labels.contains("name=\"$key\"")
                    }
                }) {
            "The localized corpus add and rotation controls must retain their original callbacks in all three languages."
        }
        check(settings.contains("FLAG_GRANT_PERSISTABLE_URI_PERMISSION")) { "Audio picker should retain read permission for a long import." }
        check(prefs.contains("itqanRanges") && prefs.contains("promotedRanges"))
        check(main.contains("todayAction = todayLine()")
                && main.contains("line.setOnClickListener(v -> openToday())")
                && main.contains("if(sessions.isEmpty()){")
                && main.contains("showTodayWindow(sessions);")
                && main.contains("R.string.today_show_sessions")
                && !main.contains("if(sessions.size()<=1){ openMode(mode,scheduled); return; }")
                && !main.contains("\"Séance\", v -> openToday")) {
            "The approved BOOX Today hero must remain the single scheduled-session entry point."
        }
        val pathIcons = listOf("apprentissage", "stabilisation", "renforcement", "consolidation",
            "revision_active", "fragilities")
        val navigationIcons = listOf("parcours", "lecture", "atlas", "progression")
        check((pathIcons + navigationIcons).all { icon ->
            main.contains("R.drawable.ic_haafidh_" + icon)
                && file("src/main/res/drawable/ic_haafidh_" + icon + ".xml").isFile
        }) {
            "BOOX destinations must reference their contractual vector independently of the visible label."
        }
        val launcher = file("src/main/res/mipmap-anydpi-v26/ic_haafidh_launcher.xml").readText()
        val launcherForeground = file("src/main/res/drawable/ic_haafidh_launcher_foreground.xml").readText()
        check(manifest.contains("android:icon=\"@mipmap/ic_haafidh_launcher\"")
                && manifest.contains("android:roundIcon=\"@mipmap/ic_haafidh_launcher\"")
                && launcher.contains("@drawable/ic_haafidh_launcher_foreground")
                && launcherForeground.contains("@drawable/ic_quran_hifz_header")
                && file("src/main/res/drawable/ic_quran_hifz_header.xml").exists()
                && main.contains("appEmblem.setImageResource(R.drawable.ic_quran_hifz_header)")) {
            "Quran Hifz launcher and Home must share the clean Mushaf/rehal vector identity."
        }

        check(reader.contains("randomOrderKeys") && reader.contains("randomSegmentsForCells")
                && reader.contains("totalWidth*fraction") && reader.contains("Math.min(cellWidth,remaining)")
                && reader.contains("markerLayer(svg,polys,lines)")
                && reader.contains("layer.appendChild(markerLayer(svg,polys,lines))")
                && reader.contains("seededRandom") && reader.contains("maskEntropy")
                && !reader.contains("line.words") && !reader.contains("function hiddenBandForLine")) {
            "Mask must randomize existing source-ink groups, preserve cumulative percentages, and keep verse markers above masks."
        }
        check(reader.contains("setAudioVerse") && reader.contains("setEink(value)") && reader.contains("clearReveal") && reader.contains("revealSelection"))
        check(!reader.contains("window.scrollBy") && !reader.contains("--reveal-pad")) { "Tafsir reveal must never scroll or pre-shift the whole reader." }
        check(audio.contains("prepareAsync()")) { "Audio prepare must not block the UI thread." }
        check(audio.indexOf("player.start()") < audio.indexOf("mushaf.setAudioVerse(verse)")) {
            "Audio highlight must switch only after playback starts."
        }
        check(mushaf.contains("eink.audio(this, prefs)")) { "Audio highlight must use the dedicated BOOX refresh path." }
        check(eink.contains("REGAL") && eink.contains("GU") && eink.contains("GC")) { "BOOX partial/full refresh preference missing." }

        check(settings.contains("HifzAudioPack.PACK_FILE_NAME")
                && settings.contains("getString(R.string.settings_choose_audio),v->selectAudioZip()")
                && readerLocales.all { locale ->
                    file("src/main/res/$locale/settings_strings.xml").readText().contains("name=\"settings_choose_audio\"")
                }
                && audioPack.contains("Quran-Hifz-Husary-Muallim.zip") && audioPack.contains("Téléchargements/QuranHifz/")) {
            "The durable local audio import path must remain explicit."
        }
        check(audioPack.contains("VERIFIED_MARKER") && audioPack.contains("sha256.txt")) {
            "Local audio packs must be structurally and cryptographically verified before activation."
        }
        check(audioPack.contains("MIN_IMPORT_FREE_BYTES") && audioPack.contains("MAX_TOTAL_EXTRACTED_BYTES")
                && audioPack.contains("recoverInterruptedActivation") && audioPack.contains("activateVerifiedPack")) {
            "Audio import must guard storage, bound extraction, and recover interrupted activation."
        }
    }
}

val phoneticRepo = providers.environmentVariable("HAAFIDH_PHONETIC_REPO").orNull
val phoneticEnabled = !phoneticRepo.isNullOrBlank()
val heekmaEnabled = !providers.environmentVariable("HAAFIDH_HEEKMA_REPO").orNull.isNullOrBlank()
val voiceAssets = providers.environmentVariable("HAAFIDH_VOICE_ASSETS").orNull
// The public SDK probe and the personal test build are intentionally distinct.
val v4SdkProbe = providers.environmentVariable("HAAFIDH_V4_SDK_PROBE").orNull == "1"
val v4OfflineStaging = System.getenv("HAAFIDH_V4_OFFLINE_STAGING") == "1"
val v4Enabled = v4SdkProbe || v4PrivateTest || v4OfflineStaging
val carryoverEnabled = !providers.environmentVariable("HAAFIDH_CARRYOVER_REPO").orNull.isNullOrBlank()
val quranHiveAssets = layout.buildDirectory.dir("generated/quranHiveAssets")
val prepareQuranHiveWordIndex by tasks.registering(Exec::class) {
    val generator = rootProject.file("scripts/generate_quranhive_index.py")
    val stager = rootProject.file("scripts/prepare_quranhive_index.py")
    val geometry = file("src/main/word-source/quran-ws-v1.1.2")
    inputs.files(generator,stager)
    inputs.dir(geometry)
    outputs.dir(quranHiveAssets)
    workingDir(rootProject.projectDir)
    commandLine("python3",stager,"--geometry",geometry,
        "--input-cache",layout.buildDirectory.dir("quranHivePinnedInputs").get().asFile,
        "--output",quranHiveAssets.get().dir("quranhive").asFile)
}
check(!carryoverEnabled || v4Enabled) {
    "Carryover transport requires either the SDK qualification or the personal V4 test variant."
}
check(!v4PrivateTest || carryoverEnabled) {
    "The personal Code 75 test requires the staged Quran Tarteel carryover AAR."
}
val v4LocalProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
val v4Key = if (v4Enabled && !v4OfflineStaging) (providers.environmentVariable("QURANLAB_KEY").orNull
    ?: v4LocalProperties.getProperty("QURANLAB_KEY", "")) else ""
if (v4SdkProbe) {
    check(!heekmaEnabled && !phoneticEnabled && voiceAssets == null && !private114 && !translationReview && !privateReleaseUpgrade) { "V4 SDK qualification must be isolated." }
}
if (v4OfflineStaging) {
    check(System.getenv("GITHUB_ACTIONS") == "true"
        && System.getenv("HIFZ_UNSIGNED_PRIVATE_STAGING") == "1"
        && privateReleaseUpgrade && carryoverEnabled && !hasReleaseSigning
        && !v4PrivateTest && !v4SdkProbe && !heekmaEnabled && !phoneticEnabled
        && voiceAssets == null && !translationReview && !file("src/private114/assets").exists()
        && System.getenv("QURANLAB_KEY").isNullOrBlank()
        && v4LocalProperties.getProperty("QURANLAB_KEY").isNullOrBlank()) {
        "Code 75 staging requires unsigned CI, without private assets or a Quran Lab key."
    }
}
if (v4Enabled && !v4OfflineStaging) {
    check(v4Key.matches(Regex("qlk_v1_[A-Za-z0-9_-]+"))) { "QURANLAB_KEY missing or invalid; provide git-ignored configuration." }
}
val v4PrivateAudioRoot = if (v4PrivateTest) {
    check(!v4SdkProbe && !privateReleaseUpgrade && !hasReleaseSigning && !translationReview
        && !boox1175Preview && !cp08BaqaraPilot && !heekmaEnabled && !phoneticEnabled && voiceAssets == null) {
        "Code 75 private test requires exclusive V4, its test identity and no release signer."
    }
    check(!System.getenv("GITHUB_ACTIONS").equals("true", ignoreCase = true)
        && !System.getenv("CI").equals("true", ignoreCase = true)) {
        "Code 75 private assets must be assembled in the personal workspace."
    }
    val root = file(providers.environmentVariable("HAAFIDH_V4_PRIVATE_AUDIO_ROOT").orNull
        ?: error("Missing private Husary assets root."))
    check(root.resolve("audio/husary-muallim/source.json").isFile) { "Missing embedded Husary source manifest." }
    root
} else null
check(!heekmaEnabled || (!phoneticEnabled && voiceAssets == null)) {
    "An Al-Heekma test must contain one voice engine."
}

android {
    namespace = "com.quransafeguard.hifz.preview"
    compileSdk = 37

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        applicationId = "com.quransafeguard.hifz"
        minSdk = 26
        targetSdk = 36
        versionCode = if (v4PrivateTest || v4OfflineStaging) 76 else 74
        versionName = "2.1.0"
        manifestPlaceholders["haafidhAppName"] = "Quran Haafidh"
        manifestPlaceholders["haafidhPhoneticEnabled"] = phoneticEnabled.toString()
        buildConfigField("boolean", "AL_HEEKMA_ENABLED", heekmaEnabled.toString())
        buildConfigField("boolean", "TAJWEEDFORMER_ENABLED", v4Enabled.toString())
        buildConfigField("boolean", "TAJWEEDFORMER_CARRYOVER", carryoverEnabled.toString())
        buildConfigField("boolean", "CARRYOVER_PCM_FIXTURE", (carryoverEnabled && v4SdkProbe).toString())
        if (v4Enabled) {
            buildConfigField("String", "QURANLAB_KEY", "\"$v4Key\"")
            buildConfigField("boolean", "QURANLAB_OFFLINE_INJECTION", v4OfflineStaging.toString())
        }
        manifestPlaceholders["haafidhTestLabel"] = if (heekmaEnabled)
            "Quran Haafidh · Al-Heekma Parité TEST" else "Quran Haafidh - Ibn Kathir TEST"
        buildConfigField("boolean", "PHONETIC_ENABLED", phoneticEnabled.toString())
        if (boox1175Preview) versionName = "1.17.15"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "CHIADMI_PACK_SHA256", "\"${privateReleaseAssets.getValue("reading_packs/fr.chiadmi.sqlite")}\"")
        buildConfigField("String", "LOO_NGAABU_PACK_SHA256", "\"${privateReleaseAssets.getValue("reading_packs/wo.loo_ngaabu.sqlite")}\"")
    }

    sourceSets.getByName("main").assets.srcDir(generatedHifzAssetsDir)
    if (phoneticEnabled) {
        val phoneticAssets = file(requireNotNull(System.getenv("HAAFIDH_PHONETIC_ASSETS")))
        check(phoneticAssets.resolve("phonetic/model.onnx").isFile)
        sourceSets.getByName("main").assets.srcDir(phoneticAssets)
        sourceSets.getByName("main").java.srcDir("src/phonetic/java")
        val phoneticHost = file(requireNotNull(System.getenv("HAAFIDH_PHONETIC_HOST")))
        check(phoneticHost.resolve("com/quransafeguard/phonetic/SealedPageWav.java").isFile)
        sourceSets.getByName("main").java.srcDir(phoneticHost)
        val phoneticTransportAssets = phoneticHost.parentFile.resolve("android-assets")
        val phoneticTransportRoot = phoneticTransportAssets.resolve("flutter_assets/packages/quran_library/assets/quran_lab")
        check(phoneticTransportRoot.resolve("ordered_quran_phonemes.json.gz.gz").isFile)
        check(phoneticTransportRoot.resolve("unit_word_map.json.gz.gz").isFile)
        sourceSets.getByName("main").assets.srcDir(phoneticTransportAssets)
        sourceSets.getByName("androidTest").java.srcDir("src/phoneticTest/java")
        sourceSets.getByName("androidTest").assets.srcDir(requireNotNull(System.getenv("HAAFIDH_PHONETIC_TEST_ASSETS")))
    }
    if (heekmaEnabled) {
        val assets = file(requireNotNull(System.getenv("HAAFIDH_HEEKMA_ASSETS")))
        check(assets.resolve("alheekma/model.onnx").isFile)
        sourceSets.getByName("main").assets.srcDir(assets)
        sourceSets.getByName("main").java.srcDir("src/heekma/java")
        sourceSets.getByName("androidTest").java.srcDir("src/heekmaAndroidTest/java")
        sourceSets.getByName("main").assets.srcDir(requireNotNull(System.getenv("HAAFIDH_HEEKMA_TRANSPORT")))
    }
    if (!carryoverEnabled) {
        sourceSets.getByName("main").java.srcDir("src/offlineWordAudio/java")
    }
    if (carryoverEnabled) {
        sourceSets.getByName("main").assets.srcDir(quranHiveAssets.get().asFile)
        sourceSets.getByName("main").java.srcDir("src/carryover/java")
        sourceSets.getByName("debug").manifest.srcFile("src/carryover/AndroidManifest.xml")
        if (v4OfflineStaging) {
            sourceSets.getByName("release").manifest.srcFile("src/carryover/AndroidManifest.xml")
        }
        sourceSets.getByName("androidTest").java.srcDir("src/carryoverAndroidTest/java")
        providers.environmentVariable("HAAFIDH_CARRYOVER_TEST_ASSETS").orNull?.let {
            sourceSets.getByName("androidTest").assets.srcDir(file(it))
        }
    }
    if (v4Enabled) {
        sourceSets.getByName("main").kotlin.srcDir("src/tajweedformer/kotlin")
        sourceSets.getByName("androidTest").kotlin.srcDir("src/tajweedformerAndroidTest/kotlin")
    }
    // An isolated, verified runtime is staged by voice-runtime/prepare-assets.py and Vite.
    // Ordinary code-only tests still run without model bytes; never download on device.
    val learnerTestAssets = providers.environmentVariable("HAAFIDH_TILAWA_TEST_ASSETS").orNull
    if (learnerTestAssets != null) sourceSets.getByName("androidTest").assets.srcDir(file(learnerTestAssets))
    if (voiceAssets != null) {
        val staged = file(voiceAssets)
        check(staged.resolve("voice/index.html").isFile) { "Missing staged offline Tilawa runtime" }
        sourceSets.getByName("main").assets.srcDir(staged)
    }
    if (voiceAssets != null || heekmaEnabled) {
        if (learnerTestAssets != null) {
            val fixtureRoot = file(learnerTestAssets)
            val embeddedAssets = fixtureRoot.resolveSibling(fixtureRoot.name + "-embedded")
            val audioRoot = embeddedAssets.resolve("audio/husary-muallim")
            val manifest = audioRoot.resolve("sha256.txt")
            check(manifest.isFile && audioRoot.resolve("source.json").isFile) { "Missing embedded Hussary preview" }
            fun previewHash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            check(previewHash(manifest.readBytes()) == "7375c2905e54df79aa694a00aa412bfe444e0d248d1be5ce3f2a014b0feb53d5") {
                "Embedded Hussary manifest mismatch"
            }
            val entries = manifest.readLines().filter { it.isNotBlank() }.associate {
                val (digest, name) = it.split("  ", limit = 2)
                name to digest
            }
            check(entries.size == 152)
            entries.forEach { (name, digest) ->
                check(name.matches(Regex("[0-9]{6}\\.mp3")))
                val mp3 = audioRoot.resolve(name)
                check(mp3.isFile && previewHash(mp3.readBytes()) == digest) { "Embedded audio mismatch: $name" }
            }
            // Never stage the preview corpus into a production release.
            sourceSets.getByName("debug").assets.srcDir(embeddedAssets)
        }
    }
    if (v4PrivateAudioRoot != null) sourceSets.getByName("debug").assets.srcDir(v4PrivateAudioRoot)
    if (translationReviewDirectory != null) sourceSets.getByName("debug").assets.srcDir(translationReviewDirectory)
    if (private114) {
        // Isolated debug stays unchanged for parallel BOOX tests.
        sourceSets.getByName("debug").assets.srcDir("src/private114/assets")
        if (!carryoverEnabled) sourceSets.getByName("debug").manifest.srcFile("src/private114/AndroidManifest.xml")
        // An official upgrade must be a RELEASE, keeping defaultConfig.applicationId
        // without a suffix. Private assets are staged OFFLINE before packaging.
        // Do not overlay the private debug manifest/launcher label on release.
        if (privateReleaseUpgrade) sourceSets.getByName("release").assets.srcDir("src/private114/assets")
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("HIFZ_KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("HIFZ_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("HIFZ_KEY_ALIAS")
                keyPassword = System.getenv("HIFZ_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            translationReviewHashes.forEach { (name, hash) ->
                buildConfigField("String", name, "\"${if (translationReview) hash else ""}\"")
            }
            buildConfigField("boolean", "CORRESPONDENCES_CATALOGUE", "true")
            // Non-production editorial preview; never changes a signed private upgrade.
            buildConfigField("boolean", "CORRESPONDENCES_EDITORIAL_PREVIEW",
                (System.getenv("HAAFIDH_CORRESPONDENCES_PILOT") == "1").toString())
            buildConfigField("boolean", "AYAH_THEMES_FINAL_PRIVATE", private114.toString())
            // Private BOOX preview: display user-approved wording without granting source/rights certification.
            buildConfigField("boolean", "ATLAS_PRIVATE_EDITORIAL_PREVIEW", private114.toString())
            isDebuggable = false
            // Isolated personal test install; never overwrites the official 1.17.1 package.
            applicationIdSuffix = if (private114) ".ayahthemes114private" else if (cp08BaqaraPilot) ".mawdudibaqara" else ".ibnkathirtest"
            if (heekmaEnabled) applicationIdSuffix = ".alheekmaparity"
            if (v4Enabled && !v4OfflineStaging) {
                applicationIdSuffix = ".tajweedformer75"
                val label = if (v4PrivateTest) "Quran Haafidh · Test 76" else "Haafidh · SDK qualification (not delivery)"
                manifestPlaceholders["haafidhAppName"] = label
                manifestPlaceholders["haafidhTestLabel"] = label
            }
            if (boox1175Preview) applicationIdSuffix = ".boox1175debug"
            if (translationReview) {
                applicationIdSuffix = ".translationreview"
                manifestPlaceholders["haafidhAppName"] = "Quran Haafidh · Revue FR-WO"
            }
            versionNameSuffix = if (v4PrivateTest) "-test76" else if (v4SdkProbe) "-V4-SDK-QUALIFICATION" else if (heekmaEnabled) "-AlHeekma-PARITY-TEST" else if (boox1175Preview) "-BOOX-HOME-PRIVATE-DEBUG" else if (private114) "-AyahThemes114-PRIVATE" else if (cp08BaqaraPilot) "-Mawdudi-Baqara-PILOT" else "-IbnKathir-DEBUG"
        }
        getByName("release") {
            if (v4OfflineStaging) manifestPlaceholders["haafidhTestLabel"] = "Quran Haafidh · Test 76"
            translationReviewHashes.keys.forEach { buildConfigField("String", it, "\"\"") }
            buildConfigField("boolean", "CORRESPONDENCES_CATALOGUE", "true")
            buildConfigField("boolean", "CORRESPONDENCES_EDITORIAL_PREVIEW", "false")
            // Private Atlas content is enabled only by an explicit local build flag.
            // The official package identity and launcher label remain unchanged.
            buildConfigField("boolean", "AYAH_THEMES_FINAL_PRIVATE", privateReleaseUpgrade.toString())
            buildConfigField("boolean", "ATLAS_PRIVATE_EDITORIAL_PREVIEW", privateReleaseUpgrade.toString())
            isMinifyEnabled = false
            isDebuggable = false
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
    }
}

androidComponents {
    beforeVariants(selector().withBuildType("debug")) { variant ->
        if (v4OfflineStaging) variant.enable = false
    }
    beforeVariants(selector().withBuildType("release")) { variant ->
        if ((v4Enabled && !v4OfflineStaging) || (heekmaEnabled && !privateReleaseUpgrade)) variant.enable = false
    }
}

// A private official upgrade must contain the exact rights-scoped offline corpus.
// Refuse packaging when using the public CI checkout or the wrong signing setup.
val verifyPrivateReleaseInputs by tasks.registering {
    doLast {
        check(!hasReleaseSigning || privateReleaseUpgrade) {
            "NO-GO: signed Haafidh release requires explicit private upgrade mode"
        }
        if (!privateReleaseUpgrade) return@doLast
        val assetRoot = file("src/private114/assets")
        val stagedAssets = assetRoot.walkTopDown().onEnter { directory ->
            check(!Files.isSymbolicLink(directory.toPath())) {
                "NO-GO: symbolic link in private assets"
            }
            true
        }.filter { asset ->
            check(!Files.isSymbolicLink(asset.toPath())) {
                "NO-GO: symbolic link in private assets"
            }
            asset.isFile
        }.map { it.relativeTo(assetRoot).invariantSeparatorsPath }.toSet()
        // Evaluate at execution time, not the potentially cached Gradle
        // configuration time: this opt-in exists only on the staging branch.
        if (System.getenv("HIFZ_UNSIGNED_PRIVATE_STAGING") == "1") {
            check(privateReleaseUpgrade) { "NO-GO: stage must compile true private BuildConfig" }
            check(System.getenv("GITHUB_ACTIONS") == "true") {
                "NO-GO: unsigned staging is allowed only in GitHub CI"
            }
            check(!hasReleaseSigning) { "NO-GO: staging must NEVER have a signing key" }
            check(stagedAssets.isEmpty()) {
                "NO-GO: private resources must NEVER enter the public staging build"
            }
            println("UNSIGNED STAGING ONLY: real package/BuildConfig, 0 private assets, no signer")
            return@doLast
        }
        check(!System.getenv("GITHUB_ACTIONS").equals("true", ignoreCase = true)
                && !System.getenv("CI").equals("true", ignoreCase = true)) {
            "NO-GO: assemble and sign the private candidate outside CI"
        }
        check(hasReleaseSigning) { "NO-GO: official upgrade requires the official release signing keystore (never the private debug key)." }
        val atlasTranslationsHash = System.getenv("HAAFIDH_ATLAS_TRANSLATIONS_SHA256")
        check(atlasTranslationsHash != null && atlasTranslationsHash.matches(Regex("[a-f0-9]{64}"))) {
            "NO-GO: reviewed Atlas translations need their approved SHA-256"
        }
        val atlasTranslations = "atlas/atlas_localized_titles_v1.json"
        check(atlasTranslationsHash == "4e8a63731dcb0dab5a548ee03964d61703ad478d4a8a9608eb0514db4ec5aab4") {
            "NO-GO: Atlas must match the historically signed code 64 reference"
        }
        check(stagedAssets == privateReleaseAssets.keys + atlasTranslations) {
            "NO-GO: private release assets must match the Atlas and translation allowlist"
        }
        val atlasDigest = MessageDigest.getInstance("SHA-256")
            .digest(assetRoot.resolve(atlasTranslations).readBytes()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        check(atlasDigest == atlasTranslationsHash) {
            "NO-GO: Atlas translations checksum mismatch"
        }
        val storePath = file(System.getenv("HIFZ_KEYSTORE_PATH"))
        val storePassword = System.getenv("HIFZ_KEYSTORE_PASSWORD") ?: error("NO-GO: missing release keystore password")
        val alias = System.getenv("HIFZ_KEY_ALIAS") ?: error("NO-GO: missing release signing alias")
        check(storePath.isFile) { "NO-GO: missing release keystore file" }
        val certificate = KeyStore.getInstance(storePath, storePassword.toCharArray())
            .getCertificate(alias) ?: error("NO-GO: release keystore alias unavailable")
        val certSha256 = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        // Fingerprint from the actual signed official 1.17.1 GitHub Actions run #37824956514.
        check(certSha256 == "66adc4f0dcf70d716a8050fd4b0195266307576aa2f9bd54c9cbf2851a330e14") {
            "NO-GO: signing certificate differs from official Quran Haafidh 1.17.1"
        }
        privateReleaseAssets.forEach { (relative, expected) ->
            val asset = file("src/private114/assets/$relative")
            check(asset.isFile) { "NO-GO: missing private release asset: $relative" }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(asset.readBytes()).joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
            check(digest == expected) { "NO-GO: private release asset checksum mismatch: $relative" }
        }
        println("PASS: all private Atlas and translation assets match audited SHA-256; official release keystore path configured")
    }
}
if (v4PrivateAudioRoot != null) {
    val verifyV4PrivateTestInputs by tasks.registering(Exec::class) {
        workingDir(rootProject.projectDir)
        commandLine("python3", rootProject.file("scripts/verify_code75_private_test.py"),
            file("src/private114/assets"), v4PrivateAudioRoot)
    }
    tasks.matching { it.name == "mergeDebugAssets" || it.name == "packageDebug" }.configureEach {
        dependsOn(verifyV4PrivateTestInputs)
    }
}
tasks.matching { it.name == "packageRelease" }.configureEach {
    dependsOn(verifyPrivateReleaseInputs)
}

tasks.named("preBuild").configure {
    if (carryoverEnabled) dependsOn(prepareQuranHiveWordIndex)
    dependsOn(prepareHifzAssets)
    dependsOn(verifyHifzProductBoundary)
    dependsOn(verifyHifzCosmeticContract)
    dependsOn(verifyHifzConvergenceRules)
}

dependencies {
    implementation(project(":hifz-core"))
    if (v4Enabled) implementation("ai.quranlab:tajweedformer:4.1.2")
    if (carryoverEnabled) implementation("com.quransafeguard.haafidh_code75_carryover:flutter_release:1.0")
    if (heekmaEnabled) implementation("com.quransafeguard.haafidh_alheekma:flutter_release:1.0")
    if (phoneticEnabled) implementation("com.quransafeguard.haafidh_zipformer:flutter_release:1.0")
    implementation("org.brotli:dec:0.1.2")
    implementation("androidx.activity:activity:1.10.1")
    testImplementation("junit:junit:4.13.2")
    // JVM tests load the real KFQC geometry and V6 JSON state; android.jar's org.json is a stub.
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("junit:junit:4.13.2")
}

// C4: keep source-text contracts, but execute/count them separately from behavioral JVM tests.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    if (name == "testDebugUnitTest") {
        exclude("**/*SourceContractTest.class")
        exclude("**/OfficialReleaseContractTest.class")
    }
}

if (!v4OfflineStaging) {
    val sourceContractTest = tasks.register<org.gradle.api.tasks.testing.Test>("sourceContractTest") {
        group = "verification"
        description = "Runs source-level anti-regression contracts separately from behavioral JVM tests."
        dependsOn("compileDebugUnitTestJavaWithJavac")
        include("**/*SourceContractTest.class")
        include("**/OfficialReleaseContractTest.class")
    }

    afterEvaluate {
        val behavioral = tasks.named<org.gradle.api.tasks.testing.Test>("testDebugUnitTest").get()
        sourceContractTest.configure {
            testClassesDirs = behavioral.testClassesDirs
            classpath = behavioral.classpath
        }
    }
}

// CI process-death harness: connectedDebugAndroidTest normally uninstalls both packages.
// Reinstall only on GitHub Actions so a second instrumentation process can cross
// a real `adb shell am force-stop` boundary after the bulk Android suite.
tasks.matching { it.name == "connectedDebugAndroidTest" }.configureEach {
    doLast {
        if (System.getenv("GITHUB_ACTIONS") == "true") {
            val appApk = fileTree(layout.buildDirectory.dir("outputs/apk/debug")) {
                include("**/*.apk")
            }.files.firstOrNull { !it.name.contains("androidTest", ignoreCase = true) }
                ?: error("Debug APK missing after connectedDebugAndroidTest")
            val testApk = fileTree(layout.buildDirectory.dir("outputs/apk/androidTest/debug")) {
                include("**/*.apk")
            }.files.firstOrNull()
                ?: error("AndroidTest APK missing after connectedDebugAndroidTest")

            fun adbInstall(apk: java.io.File) {
                val process = ProcessBuilder("adb", "install", "-r", apk.absolutePath)
                    .inheritIO()
                    .start()
                check(process.waitFor() == 0) { "adb install failed for " + apk.name }
            }
            adbInstall(appApk)
            adbInstall(testApk)
        }
    }
}
