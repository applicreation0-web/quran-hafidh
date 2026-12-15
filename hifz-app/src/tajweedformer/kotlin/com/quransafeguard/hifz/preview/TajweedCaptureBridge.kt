package com.quransafeguard.hifz.preview

import android.app.Activity
import ai.quranlab.tajweedformer.TajweedClient
import ai.quranlab.tajweedformer.TajweedError
import ai.quranlab.tajweedformer.TajweedModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.json.JSONObject

/**
 * SDK transport only. Android's existing recorder owns the microphone.
 * All callbacks are serialized on Main; the recorder sends one frame at
 * a time and waits for its acknowledgement before sending the next one.
 * This bridge remains qualification-only until final scoring is connected.
 */
internal class TajweedCaptureBridge(
    private val activity: Activity,
    private val callbacks: VoiceInference.Callbacks
) : VoiceInference {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var model: TajweedModel? = null
    private var take: TajweedPcmSession? = null
    private var collector: Job? = null
    private var generation = -1
    private var closed = false

    override fun initialize() {
        scope.launch {
            try {
                val opened = withContext(Dispatchers.IO) {
                    val client = ClientHolder.get(activity)
                    client.sharing.setOn(false)
                    client.model()
                }
                if (closed) opened.close()
                else { model = opened; callbacks.ready() }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { fail(e) }
        }
    }

    override fun start(id: Int, passage: JSONObject) {
        if (closed || take != null || generation != -1) return
        generation = id
        scope.launch {
            try {
                val current = requireNotNull(model)
                val verses = passage.getJSONArray("v4ReferenceVerses")
                val expected = (0 until verses.length()).map { i ->
                    val v = verses.getJSONObject(i)
                    TajweedReferenceAnchors.Verse(v.getInt("surah"), v.getInt("ayah"), v.getInt("words"))
                }
                val anchors = withContext(Dispatchers.IO) { TajweedReferenceAnchors.load(current, expected) }
                val session = TajweedPcmSession.open(current, 16000)
                take = session
                callbacks.started(id)
                collector = scope.launch {
                    try {
                        session.chunks.collect { chunk ->
                            if (!closed && generation == id)
                                callbacks.event(id, session.observationEvent(chunk.decoded, anchors).toString())
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { fail(e) }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { fail(e) }
        }
    }

    override fun frame(id: Int, pcm: ByteArray) {
        if (closed || id != generation) return
        scope.launch {
            try {
                requireNotNull(take).pushPcm16(pcm)
                if (!closed && id == generation) callbacks.frameDone(id)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { fail(e) }
        }
    }

    override fun resume(id: Int) {
        // The existing recorder pauses its input, not the SDK take.
        if (!closed && id == generation && take != null) callbacks.resumed(id)
    }

    override fun end(id: Int) {
        if (closed || id != generation) return
        scope.launch {
            try {
                requireNotNull(take).finish()
                collector?.join()
                take = null
                generation = -1
                // Do not turn missing final evaluation into a zero-fault report.
                if (!closed) callbacks.failed("V4_REPORT_NOT_READY")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { fail(e) }
        }
    }

    private fun fail(e: Exception) {
        if (closed) return
        val code = (e as? TajweedError)?.code
            ?.takeIf { it.matches(Regex("[A-Za-z0-9_]{1,60}")) } ?: "TRANSPORT"
        callbacks.failed("V4_" + code)
    }

    override fun close() {
        if (closed) return
        closed = true
        take?.cancel()
        take = null
        scope.cancel()
        model?.close()
        model = null
    }

    private object ClientHolder {
        private var client: TajweedClient? = null
        @Synchronized fun get(activity: Activity): TajweedClient =
            client ?: TajweedClient(activity.applicationContext, BuildConfig.QURANLAB_KEY).also { client = it }
    }
}
