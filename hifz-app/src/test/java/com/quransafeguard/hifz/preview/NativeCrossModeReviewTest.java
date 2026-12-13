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
        assertTrue(r.contains("if(review&&(BuildConfig.AL_HEEKMA_ENABLED||!reports.isEmpty()))"));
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
