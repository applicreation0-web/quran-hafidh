package com.quransafeguard.hifz.preview

import ai.quranlab.tajweedformer.TajweedModel
import ai.quranlab.tajweedformer.TajweedSession
import ai.quranlab.tajweedformer.TajweedSessionOptions
import ai.quranlab.tajweedformer.TajweedHeads
import ai.quranlab.tajweedformer.TajweedDecoded

/**
 * Thin transport for the one official V4 engine. The Android caller owns
 * microphone capture, lifecycle and the single ordered input stream.
 * No recording storage, second microphone, expected-text injection,
 * silence-triggered page completion or correction threshold.
 *
 * The caller must serialize push/finish and cancel on failure or destruction.
 * Chunks are the SDK's own observations; final heads are returned unchanged.
 */
internal class TajweedPcmSession private constructor(private val session: TajweedSession, private val wordBar: Int) {
    val chunks get() = session.chunks
    val events get() = session.events

    // Only observed completed words. Canonical Quran location is a separate
    // responsibility, and no correctness or fault verdict is implied.
    fun completedWords(decoded: TajweedDecoded): List<IntArray> =
        TajweedSettledWords.completed(decoded.tokens.map { it.id }.toIntArray(),
            decoded.settled, decoded.isFinal, wordBar)

    fun observationEvent(decoded: TajweedDecoded, anchors: List<TajweedReferenceAnchors.Anchor>) =
        TajweedReferenceAnchors.observedEvent(anchors, completedWords(decoded))

    suspend fun pushPcm16(bytes: ByteArray) {
        require(bytes.size % 2 == 0) { "Incomplete PCM16 sample" }
        if (bytes.isEmpty()) return
        val samples = FloatArray(bytes.size / 2) { i ->
            val lo = bytes[i * 2].toInt() and 0xff
            val hi = bytes[i * 2 + 1].toInt()
            ((hi shl 8) or lo).toFloat() / 32768f
        }
        try {
            session.push(samples)
        } finally {
            samples.fill(0f)
        }
    }

    suspend fun finish(): TajweedHeads = session.finish()
    fun cancel() = session.cancel()

    companion object {
        suspend fun open(model: TajweedModel, sampleRate: Int): TajweedPcmSession {
            require(sampleRate > 0) { "Invalid microphone rate" }
            return TajweedPcmSession(model.session(TajweedSessionOptions(
                sampleRate = sampleRate,
                heads = listOf("log_probs", "inter1_log_probs", "timing_log_probs", "attr_qalqalah", "gem"),
                // No endOnSilenceMs: a breath is not the end of a Mushaf page.
            )), model.tokens.wordBar)
        }
    }
}
