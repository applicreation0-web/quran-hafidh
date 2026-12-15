package com.quransafeguard.hifz.preview;
import java.nio.file.*;
import org.junit.Test;
import static org.junit.Assert.*;
/** Cross-mode source guards; runtime checks remain required. */
public final class NativeCrossModeReviewTest {
    private String source(String file)throws Exception{
        Path p=Paths.get("src/main/java/com/quransafeguard/hifz/preview/"+file+".java");
        if(!Files.exists(p))p=Paths.get("hifz-app").resolve(p);
        return Files.readString(p);
    }
    @Test public void explicitStopOpensNativeReportInReadingAndActiveReviewEvenWithoutIssues()throws Exception{
        String h=source("HifzSessionActivity"),r=source("StudyReaderActivity");
        assertTrue(h.contains("reviewAfterExplicitVoiceStop=!BuildConfig.PHONETIC_ENABLED;"));
        assertTrue(h.contains("if(BuildConfig.AL_HEEKMA_ENABLED||!VoiceQuickReview.pending(HifzSessionActivity.this,voiceReports).isEmpty())"));
        assertTrue(r.contains("readingStopForReview=review||!BuildConfig.PHONETIC_ENABLED;"));
        // The masked reader now finalizes the folio explicitly; zero defects
        // must not suppress a final native report in either entry path.
        assertTrue(r.contains("if(nativeReadingPageReview()){finalizeReadingPage(false);return;}"));
        assertTrue(r.contains("readingStopForReview=true;"));
        assertTrue(r.contains("readingVoice.finishPage(requestedPageEnd);"));
        assertTrue(r.contains("if((review||nativeReadingPageReview())&&(BuildConfig.AL_HEEKMA_ENABLED||!reports.isEmpty()))"));
        assertTrue(r.contains("&& (BuildConfig.AL_HEEKMA_ENABLED||") ||
            r.contains("&&(BuildConfig.AL_HEEKMA_ENABLED||!VoiceQuickReview.pending(StudyReaderActivity.this,reports).isEmpty()))openReadingQuickReview(preferred);"));
        assertTrue(r.contains("readingPageUnassessed=!readingVoice.nativeMatched()"));
    }
    @Test public void zeroReportsDependOnEvaluatedNativeMetadataAndNotAudio()throws Exception{
        String h=source("HifzSessionActivity"),r=source("StudyReaderActivity"),q=source("VoiceQuickReview"),store=source("VoiceTakeStore");
        assertTrue(h.contains("latestFinalizedNativeReview(voiceSessionId())"));
        assertTrue(r.contains("latestFinalizedNativeReview(session)"));
        assertTrue(q.contains("!new VoiceTakeStore(activity).hasEvaluatedNativeReview(session)"));
        assertTrue(q.contains("R.string.voice_no_final_report"));
        assertTrue(store.contains("t.finalized&&hasNativeSession(directory(t.id))"));
    }
}
