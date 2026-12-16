package com.quransafeguard.hifz.preview

import ai.quranlab.tajweedformer.TajweedClient
import ai.quranlab.tajweedformer.TajweedModel
import ai.quranlab.tajweedformer.TajweedDecoded
import ai.quranlab.tajweedformer.TajweedSessionOptions
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Isolated public-audio replay for upstream Heekma's pure Dart tracker.
 * No learner recording, no production callback changes, no verdicts. */
class TajweedFormerSdkActivationTest {
    @Test
    fun exportPublicTokenObservations() = runBlocking {
        withTimeout(900_000L) {
            val inst = InstrumentationRegistry.getInstrumentation()
            val client = TajweedClient(inst.targetContext, BuildConfig.QURANLAB_KEY)
            try {
                client.sharing.setOn(false)
                assertFalse(client.sharing.isOn)
                val model = client.model()
                try {
                    val assets = inst.context.assets
                    val page = assets.open("folio-1.json").bufferedReader().use { JSONArray(it.readText()) }
                    val verses = (0 until page.length()).map { i ->
                        val v = page.getJSONObject(i)
                        TajweedReferenceAnchors.Verse(v.getInt("surah"), v.getInt("ayah"), v.getInt("words"))
                    }
                    val anchors = TajweedReferenceAnchors.load(model, verses)
                    assertEquals(29, anchors.size)
                    val data = assets.open("folio-1.pcm").use { it.readBytes() }
                    val snapshots = JSONArray()
                    val pcm = TajweedPcmSession.open(model, 16000)
                    val final = try {
                        coroutineScope {
                            val collector = async {
                                pcm.chunks.collect { chunk ->
                                    snapshots.put(tokens(model, chunk.decoded, false))
                                }
                            }
                            var offset = 0
                            while (offset < data.size) {
                                val end = minOf(data.size, offset + 2560)
                                pcm.pushPcm16(data.copyOfRange(offset, end))
                                offset = end
                            }
                            val heads = pcm.finish()
                            collector.await()
                            heads.decoded()
                        }
                    } finally { pcm.cancel() }
                    val finalTokens = tokens(model, final, true)
                    assertTrue(finalTokens.length() > 0)
                    snapshots.put(finalTokens)
                    val cases = JSONArray().put(JSONObject()
                        .put("name", "fatiha_public_continuous")
                        .put("anchors", anchorJson(anchors))
                        .put("snapshots", snapshots)
                        .put("final", finalTokens))
                    for (name in listOf("baqara_94_95", "baqara_282", "nissa_1_2")) {
                        val rows = assets.open("$name.json").bufferedReader().use { JSONArray(it.readText()) }
                        val target = (0 until rows.length()).map { i ->
                            val v = rows.getJSONObject(i)
                            TajweedReferenceAnchors.Verse(v.getInt("surah"), v.getInt("ayah"), v.getInt("words"))
                        }
                        val ref = TajweedReferenceAnchors.load(model, target)
                        val audio = assets.open("$name.pcm").use { it.readBytes() }
                        assertTrue(audio.isNotEmpty() && audio.size % 2 == 0)
                        val observations = JSONArray()
                        val session = TajweedPcmSession.open(model, 16000)
                        val end = try {
                            coroutineScope {
                                val collector = async {
                                    session.chunks.collect { chunk ->
                                        observations.put(tokens(model, chunk.decoded, false))
                                    }
                                }
                                var offset = 0
                                while (offset < audio.size) {
                                    val next = minOf(audio.size, offset + 2560)
                                    session.pushPcm16(audio.copyOfRange(offset, next))
                                    offset = next
                                }
                                val heads = session.finish()
                                collector.await()
                                heads.decoded()
                            }
                        } finally { session.cancel() }
                        val last = tokens(model, end, true)
                        assertTrue("Empty observations: $name", last.length() > 0)
                        observations.put(last)
                        cases.put(JSONObject().put("name", name)
                            .put("origin", if (target.size == 1) "real_single_ayah_audio" else "joined_real_ayah_audio")
                            .put("audio_ms", audio.size / 32)
                            .put("anchors", anchorJson(ref))
                            .put("snapshots", observations).put("final", last))
                    }
                    // Independent official wrong-vowel audio, not a manipulated token fixture.
                    val clip = model.sampleClips.singleOrNull { it.name == "Husary_112001_vsub2" }
                    if (clip != null) {
                        val other = TajweedReferenceAnchors.load(model,
                            listOf(TajweedReferenceAnchors.Verse(112, 1, 4)))
                        val take = model.listen(from = clip, options = TajweedSessionOptions(
                            heads = listOf("log_probs"), backend = TajweedSessionOptions.Backend.CPU,
                            pace = TajweedSessionOptions.Pace.FAST))
                        val observed = JSONArray()
                        val end = try {
                            take.chunks.collect { chunk -> observed.put(tokens(model, chunk.decoded, false)) }
                            take.finish().decoded()
                        } finally { take.cancel() }
                        val all = tokens(model, end, true)
                        observed.put(all)
                        cases.put(JSONObject().put("name", "official_wrong_vowel_112001")
                            .put("anchors", anchorJson(other)).put("snapshots", observed).put("final", all))
                    }
                    val output = JSONObject().put("model", model.version).put("build", model.build)
                        .put("calibration", model.calibration?.sha256 ?: "unavailable").put("cases", cases)
                    inst.targetContext.filesDir.resolve("heekma-portability.json").writeText(output.toString())
                } finally { model.close() }
            } finally { client.close() }
        }
        Unit
    }

    private fun anchorJson(anchors: List<TajweedReferenceAnchors.Anchor>) = JSONArray().apply {
        anchors.forEach { a -> put(JSONObject().put("surah", a.surah).put("ayah", a.ayah)
            .put("word", a.word).put("units", JSONArray(a.units.toList()))) }
    }

    private fun tokens(model: TajweedModel, decoded: TajweedDecoded, final: Boolean): JSONArray {
        val count = if (final || decoded.isFinal) decoded.tokens.size else decoded.settled.coerceIn(0, decoded.tokens.size)
        return JSONArray(decoded.tokens.take(count).map { it.id }.filter { it != 0 && it != model.tokens.wordBar })
    }
}
