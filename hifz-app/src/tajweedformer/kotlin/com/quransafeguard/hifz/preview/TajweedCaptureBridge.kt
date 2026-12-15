package com.quransafeguard.hifz.preview

import android.app.Activity
import ai.quranlab.tajweedformer.TajweedClient
import ai.quranlab.tajweedformer.TajweedError
import ai.quranlab.tajweedformer.TajweedModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.json.JSONObject

/**
 * Android's existing recorder owns the microphone.
 * All callbacks are serialized on Main; the recorder sends one frame at
 * a time and waits for its acknowledgement before sending the next one.
 */
internal class TajweedCaptureBridge(
    private val activity: Activity,
    private val callbacks: VoiceInference.Callbacks
) : VoiceInference {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var model: TajweedModel? = null
    private var take: TajweedPcmSession? = null
    private var collector: Job? = null
    private var anchors = emptyList<TajweedReferenceAnchors.Anchor>()
    private var generation = -1
    private var closed = false

    override fun initialize() {
        scope.launch {
            try {
                val opened = withContext(Dispatchers.IO) {
                    val client = ClientHolder.get(activity)
                    sharingOff(client)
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
                val client = ClientHolder.get(activity)
                val loadedAnchors = withContext(Dispatchers.IO) {
                    sharingOff(client)
                    TajweedReferenceAnchors.load(current, expected)
                }
                anchors = loadedAnchors
                val refreshAfter = dueRefresh(client)
                if (refreshAfter != null && ClientHolder.newRenewalNotice(refreshAfter))
                    callbacks.renewalDue(id)
                val session = TajweedPcmSession.open(current, 16000)
                take = session
                callbacks.started(id)
                collector = scope.launch {
                    try {
                        session.chunks.collect { chunk ->
                            if (!closed && generation == id)
                                callbacks.event(id, session.observationEvent(chunk.decoded, loadedAnchors).toString())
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
                val session = requireNotNull(take)
                val finalHeads = session.finish()
                collector?.join()
                if (closed || generation != id) return@launch
                // The SDK returns an authoritative final snapshot even if a chunk
                // notification was dropped while draining.
                callbacks.event(id, session.observationEvent(finalHeads.decoded(), anchors).toString())
                take = null
                collector = null
                anchors = emptyList()
                generation = -1
                // A drained take can retain its observations even when no
                // calibrated analysis is applicable to its reference.
                if (!closed) callbacks.finishedWithoutEvaluation(id)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { fail(e) }
        }
    }

    private suspend fun dueRefresh(client: TajweedClient): Long? {
        val diagnosis = try { client.diagnose() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { return null }
        val lease = diagnosis.protectedModel ?: return null
        val refreshAfter = (lease["refreshAfter"] as? Number)?.toLong()?.takeIf { it > 0 } ?: return null
        if (lease["lease"] == "grace") return refreshAfter
        return refreshAfter.takeIf {
            lease["lease"] == "valid" && diagnosis.connection == "none"
                && java.time.Instant.now().epochSecond >= refreshAfter
        }
    }

    private fun sharingOff(client: TajweedClient) {
        client.sharing.setOn(false)
        check(!client.sharing.isOn) { "Audio sharing remains enabled" }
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
        private var noticedRefresh: Long? = null
        @Synchronized fun newRenewalNotice(refreshAfter: Long): Boolean {
            if (noticedRefresh == refreshAfter) return false
            noticedRefresh = refreshAfter
            return true
        }
        @Synchronized fun get(activity: Activity): TajweedClient =
            client ?: TajweedClient(activity.applicationContext, BuildConfig.QURANLAB_KEY).also { client = it }
    }
}
