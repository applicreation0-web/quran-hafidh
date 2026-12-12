package com.quransafeguard.hifz.preview;

import java.nio.file.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Source contract; physical viewport and navigation still require reception. */
public final class HeekmaReviewNavigationTest {
    private String source(String name)throws Exception{
        Path p=Paths.get("src/main/java/com/quransafeguard/hifz/preview/"+name+".java");
        if(!Files.exists(p))p=Paths.get("hifz-app").resolve(p);
        return Files.readString(p);
    }
    @Test public void reviewRestoresOnlyPendingSelectionFromSameSession()throws Exception{
        String s=source("VoiceQuickReview");
        assertTrue(s.contains("Objects.equals(sessionId,rememberedSession)"));
        assertTrue(s.contains("rows.removeIf(e->!sessionId.equals(e.session))"));
        assertTrue(s.contains("rememberedId=selected==null?null:selected.id"));
        assertTrue(s.contains("selected==null||rows.size()>1"));
    }
    @Test public void lineMarkersUsePhysicalBandsAndDoNotOpenGlobalIndex()throws Exception{
        String s=source("VoiceQuickReview");
        String js=s.substring(s.indexOf("static String heekmaMarkerScript("));
        assertTrue(js.contains("key=band?'line:'+String(band.id)"));
        assertTrue(js.contains("send(a.rows[0].id)"));
        assertFalse(js.contains("__heekma_index__"));
        assertTrue(js.contains("'sidemarks','centermark'"));
    }
    @Test public void unlocatedSignalsRemainSeparateAndEnrichmentDoesNotChangeIdentity()throws Exception{
        String s=source("VoiceQuickReview");
        assertTrue(s.contains("unlocatedDetail.setOnClickListener(v->showUnlocatedDetails())"));
        String selected=s.substring(s.indexOf("private void showNativeDetails()"),s.indexOf("private void showUnlocatedDetails()"));
        assertFalse(selected.contains("unlocated."));
        String n=source("NativeRecitation");
        assertTrue(n.contains("keys.remove(\"referenceEvidence\")"));
        assertTrue(n.contains("keys.remove(\"expectedUnit\")"));
    }
}
