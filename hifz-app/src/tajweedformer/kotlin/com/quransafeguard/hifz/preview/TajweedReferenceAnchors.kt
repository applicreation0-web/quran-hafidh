package com.quransafeguard.hifz.preview

import ai.quranlab.tajweedformer.TajweedModel
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reference lookup only. No acoustic recognition, alignment, correction
 * or confidence rules. Caller supplies the exact current folio's verse
 * word counts from the existing frozen QCF geometry.
 */
internal object TajweedReferenceAnchors {
    data class Verse(val surah: Int, val ayah: Int, val geometryWordCount: Int)
    data class Anchor(val surah: Int, val ayah: Int, val word: Int, val units: IntArray)

    /** Existing Mushaf coordinates only; this list is not a correction report. */
    fun observedAnchors(anchors: List<Anchor>, observed: List<IntArray>): List<Anchor> {
        val visible = TajweedExactWordLocation.visible(anchors.map { it.units }, observed)
        return anchors.filterIndexed { index, _ -> visible.get(index) }
    }

    /** Display-only event consumed by ActiveVoiceController. No report fields. */
    fun observedEvent(anchors: List<Anchor>, observed: List<IntArray>): JSONObject {
        val words = JSONArray()
        observedAnchors(anchors, observed).forEach { at ->
            words.put(JSONObject().put("surah", at.surah).put("ayah", at.ayah).put("word", at.word))
        }
        return JSONObject().put("type", "v4_observed").put("words", words)
    }

    suspend fun load(model: TajweedModel, verses: List<Verse>): List<Anchor> {
        require(verses.isNotEmpty())
        require(verses.distinctBy { it.surah to it.ayah }.size == verses.size)
        val reference = requireNotNull(model.reference) { "Official reference unavailable" }
        reference.fetch()
        val result = ArrayList<Anchor>()
        for (verse in verses) {
            require(verse.geometryWordCount > 0)
            val units = reference.units(verse.surah, verse.ayah)
            // Word bars in the reference are authoritative. Do not infer word
            // boundaries from acoustic output or shift later anchors on mismatch.
            val words = TajweedSettledWords.completed(units, units.size, true, model.tokens.wordBar)
            check(words.size == verse.geometryWordCount) { "Reference/QCF word count mismatch" }
            words.forEachIndexed { index, word ->
                result.add(Anchor(verse.surah, verse.ayah, index + 1, word.copyOf()))
            }
        }
        return result
    }
}
