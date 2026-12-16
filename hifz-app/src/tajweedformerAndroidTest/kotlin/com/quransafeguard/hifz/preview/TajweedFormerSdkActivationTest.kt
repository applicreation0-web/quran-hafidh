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
        withTimeout(1200_000L) {
            val inst = InstrumentationRegistry.getInstrumentation()
            val client = TajweedClient(inst.targetContext, BuildConfig.QURANLAB_KEY)
            try {
                client.sharing.setOn(false)
                assertFalse(client.sharing.isOn)
                val model = client.model()
                try {
                    val assets = inst.context.assets
                    val manifest = assets.open("geometry-cases.json").bufferedReader().use { JSONArray(it.readText()) }
                    val cases = JSONArray()
                    for (i in 0 until manifest.length()) {
                        val item = manifest.getJSONObject(i)
                        val name = item.getString("name")
                        val rows = item.getJSONArray("verses")
                        val target = (0 until rows.length()).map { j ->
                            val v = rows.getJSONObject(j)
                            TajweedReferenceAnchors.Verse(v.getInt("surah"), v.getInt("ayah"), v.getInt("words"))
                        }
                        val ref = TajweedReferenceAnchors.load(model, target)
                        assertEquals(target.sumOf { it.geometryWordCount }, ref.size)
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
                        observations.put(last)
                        cases.put(JSONObject().put("name", name)
                            .put("origin", item.getString("origin"))
                            .put("geometry", rows)
                            .put("audio_ms", audio.size / 32)
                            .put("anchors", anchorJson(ref))
                            .put("snapshots", observations).put("final", last))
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
