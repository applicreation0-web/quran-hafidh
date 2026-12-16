package com.quransafeguard.hifz.preview;

import java.nio.file.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Source guards only: instrumented render and physical reception are still required. */
public final class HeekmaFinalReviewContractTest {
    private String read(String relative)throws Exception{
        Path p=Paths.get("src/main/"+relative);
        if(!Files.exists(p))p=Paths.get("hifz-app").resolve(p);
        return Files.readString(p);
    }
    private String java(String name)throws Exception{
        return read("java/com/quransafeguard/hifz/preview/"+name+".java");
    }
    @Test public void nativeOverlayUsesOpeningFolioOriginForAllCoordinates()throws Exception{
        String reader=read("assets/hifzreader/reader.js");
        assertTrue(reader.contains("return [box[0]+vb.x,box[1]+vb.y,box[2]+vb.x,box[3]+vb.y]"));
        String q=java("VoiceQuickReview");
        String nativeJs=q.substring(q.indexOf("static String heekmaMarkerScript("));
        assertTrue(nativeJs.contains("b:wordBoxInSvgSpace(r.b,svg)"));
        assertTrue(nativeJs.indexOf("b:wordBoxInSvgSpace(r.b,svg)")<nativeJs.indexOf("var words=new Map()"));
        assertTrue(nativeJs.contains("x:vb.x,y:vb.y,width:vb.width,height:vb.height"));
        // Confirmed faults retain the existing fills; only neutral verification may use a dashed outline.
        assertTrue(nativeJs.contains("data-voice-style"));
        // Updated CDC: omission stays paper, memory takes priority; no mixed paint stacking.
        assertTrue(nativeJs.contains("var style=omission?'omission':memory?'memory':confirmed.length?'phonetic':'uncertain'"));
        assertTrue(nativeJs.contains("if(style==='uncertain'&&rs.every(function(r){return r.neutral;}))style='neutral'"));
        assertTrue(nativeJs.contains("if(style==='neutral')make('rect'"));
        assertTrue(nativeJs.contains("rows.filter(function(r){return !r.neutral;})"));
        assertTrue(nativeJs.contains("var confirmed=rs.filter(function(r){return !r.uncertain;})"));
        assertTrue(nativeJs.contains("style==='phonetic'||style==='uncertain'"));
        assertTrue(nativeJs.contains("rectMinus([b],neighbors)"));
        assertTrue(nativeJs.contains("fill:'var(--sheet)'"));
        assertTrue(nativeJs.contains("var h=10,mid="));
        assertFalse(nativeJs.contains("phonetic?(memory?'mixed':'phonetic')"));
        assertTrue(nativeJs.contains("patternUnits:'userSpaceOnUse'"));
        assertTrue(nativeJs.contains("style==='uncertain'?'dots':'hatch'"));
        assertTrue(nativeJs.contains("stroke:'none'"));
        assertFalse(nativeJs.contains("fill:'none',stroke:'#222'"));
        assertTrue(nativeJs.contains("heekma-audio-exclusion"));
        assertTrue(q.contains("e.category==Category.NATIVE_VOWEL||e.category==Category.NATIVE_TAJWEED"));
    }
    @Test public void explicitStopOffersFinalReviewAndPreviewCannotBeAcknowledged()throws Exception{
        String session=java("HifzSessionActivity");
        String stop=session.substring(session.indexOf("private void finishQuickVoice()"),session.indexOf("@Override public void onVoiceMarkerTap"));
        assertTrue(stop.contains("reviewAfterExplicitVoiceStop=!BuildConfig.PHONETIC_ENABLED;"));
        String q=java("VoiceQuickReview");
        assertTrue(q.contains("R.string.voice_hikma_interim_page"));
        assertTrue(stop.contains("if(nativeActivePageReview()){finalizeVoicePage(false);return;}"));
        assertTrue(q.contains("ack.setEnabled(VoicePageReviewPolicy.canAcknowledge(finalized,reread!=null,captureBusy,"));
        assertTrue(q.contains("activePageReview,failedNativeRetries.contains(selected.id)"));
    }
    @Test public void husaryHeadphonesRemainConsistentInNativeCorrection()throws Exception{
        assertTrue(java("VoiceQuickReview").contains("listenButton=Ui.iconButton(activity,R.drawable.ic_ui_audio"));
        String audio=java("HifzAudioDialog");
        assertTrue(audio.contains("correctionControl?VoiceQuickReview.pauseIcon():R.drawable.ic_ui_pause"));
        assertTrue(audio.contains("playing ? pauseIcon : R.drawable.ic_ui_audio"));
        assertTrue(java("VoiceQuickReview").contains("VoiceCorrectionLevel.nativeDashboard()?R.drawable.ic_ui_voice_pause:R.drawable.ic_ui_pause"));
    }
}
