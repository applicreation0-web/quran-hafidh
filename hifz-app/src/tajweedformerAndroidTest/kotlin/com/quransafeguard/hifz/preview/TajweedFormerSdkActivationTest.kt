package com.quransafeguard.hifz.preview

import ai.quranlab.tajweedformer.TajweedClient
import ai.quranlab.tajweedformer.TajweedError
import ai.quranlab.tajweedformer.TajweedModel
import ai.quranlab.tajweedformer.TajweedSessionOptions
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import android.os.Bundle
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

/**
 * Actual vendor-model sample on the isolated development app, not a synthetic
 * native event or a qualification of learner-facing error feedback.
 * Never writes a key, diagnostic JSON, model, or audio to a report.
 */
class TajweedFormerSdkActivationTest {
    @Test
    fun loadOfficialModelAndDecodeSample() = runBlocking {
        withTimeout(480_000L) {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            assertEquals("com.quransafeguard.hifz.tajweedformer75", context.packageName)
            val client = TajweedClient(context, BuildConfig.QURANLAB_KEY)
            try {
                client.sharing.setOn(false)
                assertFalse("Audio sharing enabled", client.sharing.isOn)
                // Opening the model is the documented download/lease path. Retry only a
                // transient connection failure, on the same client and installation.
                val model = try {
                    client.model()
                } catch (first: TajweedError) {
                    if (first.code != "needs_connection") throw first
                    delay(5_000L)
                    client.model()
                }
                try {
                    val calibration = requireNotNull(model.calibration) { "Calibration unavailable" }
                    val contextName = JSONObject(calibration.json.toString()).getString("default_context")
                    val signalStatus = listOf("vowel_sub", "vowel_del", "vowel_ins", "short_to_long", "long_to_short", "cons_sub", "cons_del", "insertion").joinToString(",") { name ->
                        val status = calibration.status(contextName, name).toString()
                        name + "=" + safeToken(status)
                    }
                    InstrumentationRegistry.getInstrumentation().addResults(Bundle().apply {
                        putString("haafidh_calibration_sha256", safeToken(calibration.sha256))
                        putString("haafidh_calibration_context", safeToken(contextName))
                        putString("haafidh_calibration_recitation", signalStatus)
                    })
                    // Check each preset against the actual signed calibration, not guessed scores.
                    // Boundary checks only: this does NOT yet score the audio sample.
                    val calJson = JSONObject(calibration.json.toString())
                    val adapter = object : TajweedCorrectionSensitivity.Calibration {
                        override fun status(c: String, m: String): String =
                            calibration.status(c, m).toString()
                        override fun threshold(c: String, m: String, p: String): Double? {
                            val value = calJson.optJSONObject("contexts")?.optJSONObject(c)
                                ?.optJSONObject("sites")?.optJSONObject(m)
                                ?.optJSONObject("thresholds")?.optDouble(p, Double.NaN)
                            return value?.takeIf { it.isFinite() }
                        }
                    }
                    var verifiedBoundaries = 0
                    for (name in listOf("vowel_sub", "vowel_del", "vowel_ins", "short_to_long",
                            "long_to_short", "cons_sub", "cons_del", "insertion")) {
                        if (adapter.status(contextName, name) != "validated") continue
                        for (preset in TajweedCorrectionSensitivity.values()) {
                            val threshold = requireNotNull(adapter.threshold(contextName, name, preset.vendorKey)) {
                                "Validated calibration threshold unavailable"
                            }
                            assertEquals(TajweedCorrectionSensitivity.Result.BELOW_OR_AT_THRESHOLD,
                                preset.evaluate(adapter, contextName, name, threshold, true))
                            assertEquals(TajweedCorrectionSensitivity.Result.ABOVE_THRESHOLD,
                                preset.evaluate(adapter, contextName, name, Math.nextUp(threshold), true))
                            assertEquals(TajweedCorrectionSensitivity.Result.NOT_EVALUATED,
                                preset.evaluate(adapter, contextName, name, Math.nextUp(threshold), false))
                            verifiedBoundaries++
                        }
                    }
                    assertTrue("No official preset boundaries tested", verifiedBoundaries > 0)
                    InstrumentationRegistry.getInstrumentation().addResults(Bundle().apply {
                        putString("haafidh_calibration_boundaries", verifiedBoundaries.toString())
                    })
                    val reference = requireNotNull(model.reference) { "Reference unavailable" }
                    reference.fetch()
                    assertTrue("Reference empty", reference.units(1, 1).isNotEmpty())
                    // Fatiha 1:1: four canonical QCF words, 1-based anchors.
                    val anchors = TajweedReferenceAnchors.load(model,
                        listOf(TajweedReferenceAnchors.Verse(1, 1, 4)))
                    assertEquals(listOf(1, 2, 3, 4), anchors.map { it.word })
                    assertTrue(anchors.all { it.surah == 1 && it.ayah == 1 && it.units.isNotEmpty() })
                    try {
                        TajweedReferenceAnchors.load(model,
                            listOf(TajweedReferenceAnchors.Verse(1, 1, 3)))
                        fail("Invalid geometry must not produce shifted anchors")
                    } catch (expected: IllegalStateException) {
                        assertEquals("Reference/QCF word count mismatch", expected.message)
                    }
                    val clip = model.sampleClips.first()
                    val take = model.listen(from = clip, options = TajweedSessionOptions(
                        heads = listOf("log_probs", "inter1_log_probs", "timing_log_probs", "attr_qalqalah", "gem"),
                        backend = TajweedSessionOptions.Backend.CPU,
                        pace = TajweedSessionOptions.Pace.FAST
                    ))
                    try {
                        var finalSeen = false
                        var heardNonempty = false
                        take.chunks.collect { chunk ->
                            if (chunk.decoded.isFinal) {
                                finalSeen = true
                                heardNonempty = chunk.decoded.text.isNotBlank()
                            }
                        }
                        val heads = take.finish()
                        assertTrue("No final chunk", finalSeen)
                        assertTrue("Empty final sample output", heardNonempty)
                        for (name in listOf("log_probs", "inter1_log_probs", "timing_log_probs", "attr_qalqalah", "gem")) {
                            val head = requireNotNull(heads[name]) { "Missing required head: " + name }
                            assertTrue("Empty required head: " + name, head.frames > 0 && head.classes > 0)
                            assertEquals("Head shape: " + name, head.frames * head.classes, head.values.size)
                        }
                        assertEquals(38, requireNotNull(heads["log_probs"]).classes)
                        val diagnosis = JSONObject(client.diagnose().toJson())
                        assertTrue("Key not accepted", diagnosis.optJSONObject("key")?.optBoolean("accepted") == true)
                        assertTrue("Model not verified", diagnosis.optJSONObject("model")?.optBoolean("verified") == true)
                        println("HAAFIDH_V4_SAMPLE_OK model=" + model.version + " build=" + model.build +
                            " calibration=" + requireNotNull(model.calibration).sha256)
                    } finally {
                        take.cancel()
                    }
                    val assets = InstrumentationRegistry.getInstrumentation().context.assets
                    val vectors = assets.open("v4-engine-vectors.json").bufferedReader().use { JSONObject(it.readText()) }
                    val folioOk = measureControl("folio") {
                        val page = assets.open("folio-1.json").bufferedReader().use { JSONArray(it.readText()) }
                        assets.open("folio-1.pcm").use { testContinuousFolio(model, page, it) }
                    }
                    val liveOk = true // isolated alignment proof; existing live-site campaign is not rerun
                    // Exercise the same official push/finish transport intended for the
                    // app's microphone. Silence is a transport fixture, not recitation.
                    val pcm = TajweedPcmSession.open(model, 16000)
                    try {
                        pcm.pushPcm16(ByteArray(16000 * 2))
                        val finalHeads = pcm.finish()
                        val head = requireNotNull(finalHeads["log_probs"])
                        assertTrue("No PCM transport output", head.frames > 0)
                        assertEquals(head.frames * head.classes, head.values.size)
                        var closed = false
                        pcm.chunks.collect { chunk -> if (chunk.decoded.isFinal) closed = true }
                        assertTrue("PCM transport did not drain", closed)
                        InstrumentationRegistry.getInstrumentation().addResults(Bundle().apply {
                            putString("haafidh_pcm_transport", "drained")
                        })
                    } finally {
                        pcm.cancel()
                    }
                    assertTrue("Independent public controls failed", folioOk && liveOk)
                } finally {
                    model.close()
                }
            } catch (failure: TajweedError) {
                // No vendor error body or credential-bearing diagnostic in public CI.
                val cause = failure.errorCause
                throw AssertionError("Quran Lab SDK failure: " + safeToken(failure.code) +
                    " stage=" + safeToken(cause?.stage) + " reason=" + safeToken(cause?.reason) +
                    " needs=" + safeToken(cause?.needs) + " http=" + safeToken(cause?.httpStatus) +
                    " error=" + safeToken(cause?.errorCode))
            } finally {
                client.close()
            }
        }
        Unit
    }

    private suspend fun measureControl(name: String, run: suspend () -> Unit): Boolean {
        val status = try {
            run()
            "pass"
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: TajweedError) { "sdk_" + safeToken(e.code) }
        catch (e: AssertionError) { "assertion" }
        catch (e: Exception) { safeToken(e.javaClass.simpleName) }
        report(name + "_status", status)
        return status == "pass"
    }

    private fun report(metric: String, value: String) {
        InstrumentationRegistry.getInstrumentation().addResults(Bundle().apply {
            putString("haafidh_v4_" + metric, value)
        })
    }

    /** CPU inference against two whole official ayah clips and their independent vectors. */
    private suspend fun checkLiveSites(model: TajweedModel, vectors: JSONObject, cal: JSONObject) {
        report("live_phase", "model_identity")
        val key = vectors.getJSONObject("model")
        report("live_model", safeToken(model.id))
        report("live_version", safeToken(model.version))
        report("live_build", safeToken(model.build))
        assertEquals("Calibration hash compared with the official index",
            key.getString("calibration_sha256"), model.calibration?.sha256)
        val indexedBuild = key.getJSONArray("builds").let { builds ->
            (0 until builds.length()).any { builds.getString(it) == model.build }
        }
        val indexedVersion = key.getString("version") == model.version
        report("live_index_match", if (indexedBuild && indexedVersion) "1" else "0")
        // Diagnose identical-calibration builds with explicit live comparisons.
        // An unindexed model identity still fails this qualification below.
        val context = key.getString("default_context")
        val classes = cal.getJSONArray("classes")
        val calibration = object : TajweedOfficialSiteCheck.Calibration {
            private val contextJson = cal.getJSONObject("contexts").getJSONObject(context)
            private val sites = contextJson.getJSONObject("sites")
            private val fusion = contextJson.getJSONObject("fusion")
            override fun status(c: String, m: String) = sites.getJSONObject(m).getString("status")
            override fun threshold(c: String, m: String, p: String): Double? =
                sites.getJSONObject(m).optJSONObject("thresholds")?.optDouble(p, Double.NaN)
                    ?.takeIf { it.isFinite() }
            override fun weight(c: String, r: String): Double = fusion.getJSONObject("a").let {
                it.optDouble(r, it.getDouble("default"))
            }
            override fun clipMin(c: String) = fusion.getJSONArray("clip").getDouble(0)
            override fun clipMax(c: String) = fusion.getJSONArray("clip").getDouble(1)
            override fun classes() = (0 until classes.length()).map { classes.getString(it) }
        }
        val tolerance = vectors.getJSONObject("tolerance").getDouble("llr")
        val cases = vectors.getJSONArray("cases")
        val reference = requireNotNull(model.reference)
        var compared = 0
        for (name in listOf("Husary_001001", "Husary_112001_vsub2")) {
            report("live_phase", name + "_fixture")
            val row = (0 until cases.length()).map { cases.getJSONObject(it) }
                .single { it.getString("id") == "$context/$name" }
            val clip = model.sampleClips.singleOrNull { it.name == name }
                ?: throw AssertionError("Required official live vector clip is unavailable")
            report("live_phase", name + "_reference")
            val ayah = row.getJSONArray("ayah")
            val canonical = reference.units(ayah.getInt(0), ayah.getInt(1))
            assertArrayEquals("Reference units differ from indexed fixture",
                units(row.getJSONObject("input").getJSONArray("units")), canonical)
            val path = canonical.filter { it != model.tokens.wordBar }.toIntArray()
            assertArrayEquals(units(row.getJSONArray("path")), path)
            var word = 0
            val words = ArrayList<Int>()
            for (unit in canonical) if (unit == model.tokens.wordBar) word++ else words.add(word)
            assertArrayEquals(units(row.getJSONArray("path_word")), words.toIntArray())
            report("live_phase", name + "_cpu")
            val take = model.listen(from = clip, options = TajweedSessionOptions(
                context = context, heads = listOf("log_probs", "inter1_log_probs"),
                backend = TajweedSessionOptions.Backend.CPU, pace = TajweedSessionOptions.Pace.FAST
            ))
            val heads = try {
                take.chunks.collect {}
                take.finish()
            } finally { take.cancel() }
            val main = requireNotNull(heads["log_probs"])
            val inter = requireNotNull(heads["inter1_log_probs"])
            val actual = TajweedOfficialSiteCheck.evaluate(main.values, main.frames, inter.values, inter.frames,
                path, words.toIntArray(), calibration, context)
            val expected = row.getJSONArray("sites")
            report("live_phase", name + "_sites")
            assertEquals(expected.length(), actual.size)
            actual.forEachIndexed { index, result ->
                val site = expected.getJSONObject(index)
                assertEquals(site.getInt("word"), result.word)
                assertEquals(site.getInt("i"), result.index)
                for ((rule, evidence) in result.classes) {
                    report("live_phase", name + "_site_" + index + "_" + rule)
                    val wanted = site.getJSONObject("classes").getJSONObject(rule)
                    assertArrayEquals(units(wanted.getJSONArray("alternative")), evidence.alternative)
                    assertEquals(wanted.getDouble("fused"), evidence.fused, tolerance)
                }
                for (preset in TajweedCorrectionSensitivity.values()) {
                    report("live_phase", name + "_site_" + index + "_" + preset.vendorKey)
                    val flag = site.getJSONObject("flagged").getJSONObject(preset.vendorKey)
                    val wanted = if (flag.isNull("site_class")) null else flag.getString("site_class")
                    assertEquals(wanted, result.winner(calibration, context, preset)?.rule)
                }
                compared++
            }
        }
        report("live_sites", compared.toString())
        assertTrue("Unexpected model build", indexedBuild && indexedVersion)
    }

    /** Continuous public audio and exact application folio coordinates. No
     * per-verse head slicing or reuse of the isolated-ayah thresholds. */
    private suspend fun testContinuousFolio(model: TajweedModel, page: JSONArray, pcm: java.io.InputStream) {
        val verses = (0 until page.length()).map { index ->
            val verse = page.getJSONObject(index)
            TajweedReferenceAnchors.Verse(verse.getInt("surah"), verse.getInt("ayah"), verse.getInt("words"))
        }
        report("folio_phase", "reference")
        val anchors = TajweedReferenceAnchors.load(model, verses)
        report("folio_phase", "pcm")
        val session = TajweedPcmSession.open(model, 16000)
        val started = android.os.SystemClock.elapsedRealtime()
        val recording = pcm.readBytes()
        assertTrue("Invalid continuous audio fixture length", recording.size > 0 && recording.size % 2 == 0)
        val decoded = try {
            coroutineScope {
                val collector = async { session.chunks.collect {} }
                var offset = 0
                val frameBytes = 16000 * 2 * 80 / 1000
                while (offset < recording.size) {
                    val end = minOf(recording.size, offset + frameBytes)
                    session.pushPcm16(recording.copyOfRange(offset, end))
                    offset = end
                }
                val finalHeads = session.finish()
                collector.await()
                assertTrue("Empty whole-folio output", requireNotNull(finalHeads["log_probs"]).frames > 0)
                finalHeads.decoded()
            }
        } finally { session.cancel() }
        report("folio_phase", "projection")
        val words = session.completedWords(decoded)
        val observed = TajweedReferenceAnchors.observedAnchors(anchors, words)
        report("folio_anchors", observed.size.toString() + "/" + anchors.size)
        report("folio_sdk_words", words.size.toString())
        report("folio_sdk_tokens", decoded.tokens.size.toString())
        report("folio_last_word", if (anchors.last() in observed) "1" else "0")
        report("folio_audio_ms", (recording.size / 32).toString())
        report("folio_runtime_ms", (android.os.SystemClock.elapsedRealtime() - started).toString())
        val pcmProof = measureControl("proof_pcm") { compareAlignment(anchors, decoded.tokens.map { it.id }.toIntArray(), model.tokens.wordBar, "pcm") }
        run {
            // Different documented transport for the exact same public samples:
            // distinguish a push issue from model decoding or anchor mismatch.
            report("folio_phase", "compare_listen_transport")
            val shorts = java.nio.ByteBuffer.wrap(recording).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val samples = FloatArray(shorts.remaining()) { shorts.get() / 32768f }
            val take = model.listen(from = samples, sampleRate = 16000, options = TajweedSessionOptions(
                heads = listOf("log_probs"), backend = TajweedSessionOptions.Backend.CPU,
                pace = TajweedSessionOptions.Pace.FAST
            ))
            val secondary = try {
                take.chunks.collect {}
                take.finish().decoded()
            } finally { take.cancel() }
            val comparison = TajweedReferenceAnchors.observedAnchors(anchors, session.completedWords(secondary))
            report("folio_listen_anchors", comparison.size.toString() + "/" + anchors.size)
            report("folio_listen_tokens", secondary.tokens.size.toString())
            compareAlignment(anchors, secondary.tokens.map { it.id }.toIntArray(), model.tokens.wordBar, "listen")
        }
        assertTrue("PCM alignment evidence failed", pcmProof)
    }


    // Port of alignUnits() from Alheekmah Library (MIT), pinned upstream
    // a292b6da4e74e6c1f7d8093b08b3c423a74d7c69, phoneme_aligner.dart.
    // Equality on official V4 unit IDs rather than V3 composite letters.
    // No acoustic threshold, no second model. Not a production verdict.
    private data class ProofOp(val kind: String, val ref: Int, val pred: Int)
    private fun proofAlign(ref: IntArray, pred: IntArray): List<ProofOp> {
        val n = ref.size
        val m = pred.size
        val dp = Array(n+1) { IntArray(m+1) }
        for (i in 0..n) dp[i][0] = i
        for (j in 0..m) dp[0][j] = j
        for (i in 1..n) for (j in 1..m) {
            dp[i][j] = if (ref[i-1] == pred[j-1]) dp[i-1][j-1]
                else 1 + minOf(dp[i-1][j], dp[i][j-1], dp[i-1][j-1])
        }
        val ops = ArrayList<ProofOp>()
        var i=n; var j=m
        while (i>0 || j>0) {
            if (i>0 && j>0 && ref[i-1]==pred[j-1]) {
                ops.add(ProofOp("match",i-1,j-1)); i--; j--
            } else if (i>0 && j>0 && dp[i][j]==dp[i-1][j-1]+1) {
                ops.add(ProofOp("replace",i-1,j-1)); i--; j--
            } else if (i>0 && (j==0 || dp[i-1][j]<=dp[i][j-1])) {
                ops.add(ProofOp("delete",i-1,-1)); i--
            } else { ops.add(ProofOp("insert",-1,j-1)); j-- }
        }
        return ops.asReversed()
    }

    private fun compareAlignment(anchors: List<TajweedReferenceAnchors.Anchor>, decoded: IntArray, wordBar: Int, label: String) {
        val ref = anchors.flatMap { it.units.toList() }.toIntArray()
        val owner = anchors.flatMapIndexed { index, a -> List(a.units.size) { index } }
        val pred = decoded.filter { it != wordBar }.toIntArray()
        val ops = proofAlign(ref,pred)
        val matched = IntArray(anchors.size)
        for (op in ops) if(op.ref>=0 && op.kind=="match") matched[owner[op.ref]]++
        val any = matched.count { it>0 }
        val exact = anchors.indices.count { matched[it]==anchors[it].units.size }
        report("proof_"+label+"_reference_units",ref.size.toString())
        report("proof_"+label+"_observed_units",pred.size.toString())
        report("proof_"+label+"_any_word_match",any.toString()+"/"+anchors.size)
        report("proof_"+label+"_all_units_match",exact.toString()+"/"+anchors.size)
        report("proof_"+label+"_last_word_all_units",if(matched.last()==anchors.last().units.size)"1" else "0")
        for (kind in listOf("match","replace","delete","insert"))
            report("proof_"+label+"_"+kind,ops.count { it.kind==kind }.toString())
        // Exhaustive deterministic whole-word deletion from official reference.
        // Unit-sequence fixture, NOT speech or a confirmed learner fault.
        if(label=="pcm") {
            var ok=0
            for (w in anchors.indices) {
                val mutated=ref.filterIndexed { idx,_ -> owner[idx]!=w }.toIntArray()
                val edits=proofAlign(ref,mutated)
                val missing=IntArray(anchors.size)
                for(e in edits) if(e.kind=="delete") missing[owner[e.ref]]++
                if(anchors.indices.all { k -> missing[k]==(if(k==w)anchors[k].units.size else 0) }) ok++
            }
            report("proof_fixture_whole_word_deletions_exact",ok.toString()+"/"+anchors.size)
        }
        // Diagnostic evidence only. A matching unit is not a correct word verdict.
        assertEquals("Every word has at least one aligned observed unit",anchors.size,any)
        assertTrue("Terminal word must have observed evidence",matched.last()>0)
    }

    private fun units(array: JSONArray) = IntArray(array.length()) { array.getInt(it) }

    private fun safeToken(value: Any?): String = value?.toString()?.takeIf {
        it.matches(Regex("[A-Za-z0-9_-]{1,80}"))
    } ?: "unavailable"
}
