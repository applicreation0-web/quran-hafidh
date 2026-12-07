package com.quransafeguard.hifz.preview;

import java.nio.file.*;
import org.junit.Test;
import static org.junit.Assert.*;
public final class VoicePauseAndOutlineContractTest{
    private String source(String name)throws Exception{
        Path p=Paths.get("src/main/java/com/quransafeguard/hifz/preview/"+name);
        if(!Files.exists(p))p=Paths.get("hifz-app").resolve(p);
        return Files.readString(p);
    }
    @Test public void intermediateReportOnlyAfterRealCapturePauseAndDrain()throws Exception{
        String runtime=source("OfflineTilawa.java"),session=source("HifzSessionActivity.java"),controller=source("ActiveVoiceController.java");
        assertTrue(runtime.contains("if(record!=null){releaseRecord(record);record=null;}"));
        assertTrue(runtime.contains("while(capturing&&pauseRequested)captureGate.wait();"));
        assertTrue(runtime.contains("else if(capturePaused&&pauseRequested)"));
        assertTrue(session.contains("voiceController.pauseForReview(ready)"));
        assertTrue(session.contains("voiceController.resumeAfterReview()"));
        String interim=controller.substring(controller.indexOf("List<Event> interimReports()"),controller.indexOf("void start(ActiveVoicePassage"));
        assertFalse(interim.contains("journal.append"));
        assertTrue(controller.contains("if(coverage.contains(r.word))reports.add(r)"));
    }
    @Test public void outlinesUseExactUnmirroredGeometryAndNoFilledOverlay()throws Exception{
        String outline=source("VoiceWordOutline.java");
        assertTrue(outline.contains("b.surah==word.surah&&b.ayah==word.ayah&&b.word==word.index"));
        assertTrue(outline.contains("v.width!==345||v.height!==550"));
        assertTrue(outline.contains("r.setAttribute('x',b[0])"));
        assertTrue(outline.contains("r.setAttribute('fill','none')"));
        assertTrue(outline.contains("stroke-dasharray"));
        assertFalse(outline.contains("scale(-1"));
        assertTrue(source("StudyReaderActivity.java").contains("if(voiceInspectionWord!=null&&!freeActiveMask)"));
    }
}
