package com.quransafeguard.hifz.preview

import ai.quranlab.tajweedformer.TajweedClient
import ai.quranlab.tajweedformer.TajweedError
import ai.quranlab.tajweedformer.TajweedSessionOptions
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import android.os.Bundle
import org.json.JSONObject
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

    private fun safeToken(value: Any?): String = value?.toString()?.takeIf {
        it.matches(Regex("[A-Za-z0-9_-]{1,80}"))
    } ?: "unavailable"
}
