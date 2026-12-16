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
                    val failures = JSONArray()
                    val referenceAudit = JSONObject()
                    val resultFile = inst.targetContext.filesDir.resolve("heekma-portability.json")
                    val basmalaUnits = JSONArray()
                    fun checkpoint() {
                        resultFile.writeText(JSONObject().put("model", model.version).put("build", model.build)
                            .put("calibration", model.calibration?.sha256 ?: "unavailable")
                            .put("cases", cases).put("failures", failures).put("referenceAudit",referenceAudit).put("basmalaUnits",basmalaUnits).toString())
                    }
                    val reference = requireNotNull(model.reference)
                    reference.fetch()
                    reference.units(1,1).filter { it!=model.tokens.wordBar && it!=0 }.forEach { basmalaUnits.put(it) }
                    val qcf = assets.open("all-qcf-counts.json").bufferedReader().use { JSONObject(it.readText()) }
                    val groupCounts = assets.open("qcf-r011-opening-groups.json").bufferedReader().use { JSONObject(it.readText()).getJSONObject("groups") }
                    fun anchorsFor(v: TajweedReferenceAnchors.Verse): List<TajweedReferenceAnchors.Anchor> {
                        val units = reference.units(v.surah,v.ayah)
                        val groups = TajweedSettledWords.completed(units,units.size,true,model.tokens.wordBar)
                        val key = "${v.surah}:${v.ayah}"
                        // Quran Lab's pinned Tanzil/KFGQPC texts differ here:
                        // 15:7 Tanzil "لَّوْ مَا", KFGQPC "لَّوۡمَا".
                        // Map the two spoken groups to one written coordinate.
                        val opening = if(key=="15:7") 2 else groupCounts.optInt(key,1)
                        check(groups.size==v.geometryWordCount+opening-1) {
                            "Reference/QCF mismatch ${v.surah}_${v.ayah}_qcf_${v.geometryWordCount}_sdk_${groups.size}_opening_${opening}"
                        }
                        val written = if(opening==1) groups else
                            listOf(groups.take(opening).flatMap{it.toList()}.toIntArray())+groups.drop(opening)
                        check(written.size==v.geometryWordCount)
                        check(written.flatMap{it.toList()}==units.filter{it!=model.tokens.wordBar})
                        return written.mapIndexed { w,u -> TajweedReferenceAnchors.Anchor(v.surah,v.ayah,w+1,u.copyOf()) }
                    }
                    val issues=JSONArray()
                    var checked=0; var writtenWords=0; var expanded=0; var orthographicMerged=0
                    val keys=qcf.keys()
                    while(keys.hasNext()) {
                        val key=keys.next()
                        val parts=key.split(":")
                        val v=TajweedReferenceAnchors.Verse(parts[0].toInt(),parts[1].toInt(),qcf.getInt(key))
                        try {
                            val anchored=anchorsFor(v)
                            checked++
                            writtenWords+=anchored.size
                            if(groupCounts.optInt(key,1)>1) expanded++
                            if(key=="15:7") orthographicMerged++
                        } catch(failure:IllegalStateException) {
                            issues.put(failure.message ?: key)
                        }
                    }
                    referenceAudit.put("checked",checked).put("words",writtenWords)
                        .put("r011_expanded",expanded).put("orthographic_merged",orthographicMerged).put("issues",issues)
                    checkpoint()
                    for (i in 0 until manifest.length()) {
                        val item = manifest.getJSONObject(i)
                        val name = item.getString("name")
                        val rows = item.getJSONArray("verses")
                        val target = (0 until rows.length()).map { j ->
                            val v = rows.getJSONObject(j)
                            TajweedReferenceAnchors.Verse(v.getInt("surah"), v.getInt("ayah"), v.getInt("words"))
                        }
                        var phase = "reference"
                        try {
                        // Check each verse independently. A coordinate mismatch is
                        // never repaired by guessing or shifting following words.
                        val ref = target.flatMap { v ->
                            phase = "reference_${v.surah}_${v.ayah}"
                            anchorsFor(v)
                        }
                        phase = "audio"
                        assertEquals(target.sumOf { it.geometryWordCount }, ref.size)
                        val audio = assets.open("$name.pcm").use { it.readBytes() }
                        assertTrue(audio.isNotEmpty() && audio.size % 2 == 0)
                        val observations = JSONArray()
                        phase = "inference"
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
                        phase = "final"
                        val last = tokens(model, end, true)
                        check(last.length() > 0) { "Empty final tokens" }
                        observations.put(last)
                        cases.put(JSONObject().put("name", name)
                            .put("origin", item.getString("origin"))
                            .put("geometry", rows)
                            .put("audio_ms", audio.size / 32)
                            .put("anchors", anchorJson(ref))
                            .put("snapshots", observations).put("final", last))
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (failure: Exception) {
                            failures.put(JSONObject().put("case",name).put("phase",phase)
                                .put("type",failure.javaClass.simpleName))
                        } catch (failure: AssertionError) {
                            failures.put(JSONObject().put("case",name).put("phase",phase)
                                .put("type","AssertionError"))
                        }
                        checkpoint()
                    }
                    check(cases.length()+failures.length()==manifest.length())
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
