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
    @Test public void contextualReviewKeepsTheCurrentReaderAndIndexInsideThePanel()throws Exception{
        String review=source("VoiceQuickReview");
        assertTrue(review.contains("pageView=reader;"));
        assertTrue(review.contains("MushafView previousPage=contextualHost==null?pageView:null;"));
        assertTrue(review.contains("painted=pageView!=null&&pageView.isPaintedFolio(page)?page:-1;"));
        assertTrue(review.contains("pageView.showCorrectionFullPreparedPage(page,GeometryRepository.get(activity).lineIdsOnPage(page));"));
        assertTrue(review.contains("livePage.setVisibility(View.INVISIBLE)"));
        assertTrue(review.contains("cleanup(this::releaseProjection)"));
        assertTrue(review.contains("painted!=selected.word.page"));
        assertTrue(review.contains("detailScroll.setVisibility(View.INVISIBLE)"));
        assertTrue(review.contains("detailHost.addView(panel,new FrameLayout.LayoutParams(-1,detailScroll.getHeight()))"));
        assertFalse(review.contains("detailScroll.setVisibility(View.GONE)"));
        assertTrue(source("StudyReaderActivity").contains("side?sideTafsir:bottomCorrection,mushaf,readingMic,side"));
        assertTrue(source("HifzSessionActivity").contains("side?sideVoiceCorrection:bottomVoiceCorrection,mushaf,voiceMicButton,side"));
    }
    @Test public void officialScopeAndFinalReviewGateTheMainMicrophone()throws Exception{
        String reading=source("StudyReaderActivity"), active=source("HifzSessionActivity");
        assertTrue(reading.contains("private void toggleReadingVoice(){\n        if(BuildConfig.AL_HEEKMA_ENABLED&&!freeActiveMask)return;"));
        assertTrue(active.contains("private void toggleVoiceMicrophone(){\n        if(!MURAJAAH_ACTIVE.equals(mode))return;"));
        assertTrue(active.contains("if(BuildConfig.AL_HEEKMA_ENABLED)return false;\n        return SABQI.equals(mode)"));
        String review=source("VoiceQuickReview");
        assertTrue(review.contains("sessionMicrophone.setEnabled(mainCaptureBusy.getAsBoolean())"));
        assertTrue(review.contains("if(!open()||!ack.isEnabled()||selected==null"));
    }
    @Test public void maskedReaderUsesPageScopedNativeReviewAndBlocksNavigation()throws Exception{
        String reading=source("StudyReaderActivity"),active=source("HifzSessionActivity");
        assertTrue(reading.contains("if(nativeReadingPageReview()&&!allowReadingPageTurn())return;"));
        assertTrue(reading.contains("readingVoice.finishPage(requestedPageEnd)"));
        assertTrue(reading.contains("if(readingPageHasCorrections()){"));
        assertTrue(reading.contains("readingQuickReview.setActivePageReview(nativeReadingPageReview())"));
        assertTrue(reading.contains("ActiveVoicePassage.createPageAt(geometry,WordGeometryRepository.shared(this),route,index,folio)"));
        assertTrue(reading.contains("if(nativeReadingPageReview())return;"));
        assertTrue(reading.contains("readingVoiceSession=readingSession(folio)+"));
        assertTrue(reading.contains("VoicePageReviewPolicy.pageUnassessed("));
        assertTrue(active.contains("VoicePageReviewPolicy.pageUnassessed("));
    }
    @Test public void lineMarkersUsePhysicalBandsAndDoNotOpenGlobalIndex()throws Exception{
        String s=source("VoiceQuickReview");
        String js=s.substring(s.indexOf("static String heekmaMarkerScript("));
        assertTrue(js.contains("key=band?'line:'+String(band.id)"));
        assertTrue(js.contains("send(a.rows[(idx+1)%a.rows.length].id)"));
        assertTrue(js.contains("document.body.dataset.voiceRail=page%2===1?'right':'left'"));
        assertTrue(js.contains("b.dataset.mixed=String(mixed)"));
        assertTrue(js.contains("mixed?'1px solid #222':'0'"));
        assertTrue(js.contains("b.dataset.selected=String(selected)"));
        assertTrue(s.contains("DisplayLayout.sideConsultation(width,height)&&width-sidePanelWidthDp(width)>=350"));
        assertFalse(js.contains("__heekma_index__"));
        assertTrue(js.contains("updateSideMarks();updateCenterMark();updatePageBadge();"));
        assertFalse(js.contains("if(x===undefined)return;"));
    }
    @Test public void omissionsUseSheetAndMixedSignalsUseOnePriorityWithoutFilteringEvents()throws Exception{
        String s=source("VoiceQuickReview");
        assertTrue(s.contains(".put(\"omission\",e.category==Category.OMITTED_WORD||e.category==Category.SKIPPED_PASSAGE)"));
        assertTrue(s.contains("var style=omission?'omission':memory?'memory':confirmed.length?'phonetic':'uncertain'"));
        assertTrue(s.contains("if(style==='uncertain'&&rs.every(function(r){return r.neutral;}))style='neutral'"));
        assertTrue(s.contains("fill:'var(--sheet)'"));
        assertTrue(s.contains("var h=10,mid="));
        assertTrue(s.contains("selected?'.18':'.14'"));
        assertTrue(s.contains("rectMinus([b],neighbors)"));
        assertTrue(s.contains("send(a.rows[(idx+1)%a.rows.length].id)"));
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
