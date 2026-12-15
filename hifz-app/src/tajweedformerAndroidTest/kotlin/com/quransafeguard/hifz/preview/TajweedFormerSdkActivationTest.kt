package com.quransafeguard.hifz.preview

import ai.quranlab.tajweedformer.TajweedClient
import ai.quranlab.tajweedformer.TajweedError
import ai.quranlab.tajweedformer.TajweedSessionOptions
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
                client.prefetch()
                val model = client.model()
                try {
                    assertNotNull("Calibration unavailable", model.calibration)
                    val reference = requireNotNull(model.reference) { "Reference unavailable" }
                    reference.fetch()
                    assertTrue("Reference empty", reference.units(1, 1).isNotEmpty())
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
                } finally {
                    model.close()
                }
            } catch (failure: TajweedError) {
                // No vendor error body or credential-bearing diagnostic in public CI.
                throw AssertionError("Quran Lab SDK failure: " + failure.code)
            } finally {
                client.close()
            }
        }
        Unit
    }
}
