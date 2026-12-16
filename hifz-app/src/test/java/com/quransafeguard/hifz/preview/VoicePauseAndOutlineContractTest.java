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
        assertTrue(runtime.contains("if(record!=null){releaseEffects(effects);releaseRecord(record);record=null;}"));
        assertTrue(runtime.contains("if(BuildConfig.AL_HEEKMA_ENABLED)throw new IllegalStateException(\"Official session owns capture\")"));
        assertTrue(runtime.contains("nativePauseInFlight=true;armBridgeTimeout();inference.pause(generation)"));
        assertTrue(runtime.contains("clearBridgeTimeout();nativePauseInFlight=false;capturePaused=true"));
        assertTrue(runtime.contains("||nativePauseInFlight))fail("));
        assertTrue(runtime.contains("while(capturing&&pauseRequested)captureGate.wait();"));
        assertTrue(runtime.contains("else if(capturePaused&&pauseRequested)"));
        assertTrue(session.contains("voiceController.pauseForReview(ready)"));
        assertTrue(session.contains("voiceController.resumeAfterReview()"));
        String interim=controller.substring(controller.indexOf("List<Event> interimReports()"),controller.indexOf("void start(ActiveVoicePassage"));
        assertFalse(interim.contains("journal.append"));
        // A real checker signal can survive as uncertain on an observed page;
        // do not demand the obsolete exact-word-only filter.
        assertTrue(interim.contains("if(!paused())return Collections.emptyList()"));
        assertTrue(interim.contains("adapter.reviewableForTake(e,coverage)"));
        assertTrue(interim.contains("if(accepted!=null)reports.add(accepted)"));
        assertFalse(interim.contains("takeStore.finalized"));
        String adapter=source("TilawaEvidenceAdapter.java");
        assertTrue(adapter.contains("if(coverage.contains(report.word))return report"));
        assertTrue(adapter.contains("if(!coverage.hasEvidence()||!coverage.observedPages().contains(report.word.page))return null"));
        assertTrue(adapter.contains("report.category,true,report.assisted"));
    }
    @Test public void manualAndLifecyclePauseBothPersistOnlyDrainedCheckpoint()throws Exception{
        String controller=source("ActiveVoiceController.java");
        String manual=controller.substring(controller.indexOf("boolean pauseForReview("),
            controller.indexOf("void resumeAfterReview()"));
        assertTrue(manual.contains("return runtime.pauseForReview(()->{"));
        // A previously drained pause may reuse its already persisted checkpoint.
        assertTrue(manual.contains("if(paused()){runtime.holdPaused();ready.run();return true;}"));
        String fresh=manual.substring(manual.indexOf("return runtime.pauseForReview(()->{"));
        assertTrue(fresh.indexOf("saveDrainedPauseCheckpoint();")>=0);
        assertTrue(fresh.indexOf("saveDrainedPauseCheckpoint();")<fresh.indexOf("pauseSettled=true;"));
        assertTrue(fresh.indexOf("pauseSettled=true;")<fresh.indexOf("ready.run();"));
        assertTrue(manual.contains("if(!runtime.paused())return;"));
        assertTrue(manual.contains("takeStore.savePauseCheckpoint(takeId"));
        assertFalse(manual.contains("takeStore.finalized"));
        assertFalse(manual.contains("journal.append"));
        String lifecycle=controller.substring(controller.indexOf("boolean suspendForLifecycle("),
            controller.indexOf("boolean resumeLifecycle("));
        assertTrue(lifecycle.contains("saveDrainedPauseCheckpoint();"));
        String review=source("VoiceReviewDialog.java");
        assertTrue(review.contains("setNeutralButton(R.string.voice_replay_take,null)"));
        assertTrue(review.contains("int nextGeneration=++playbackGeneration;"));
        assertTrue(review.contains("playSegment(segments,0,nextGeneration)"));
    }
    @Test public void microphoneReleaseAloneNeverAllowsInterimReportOrResume()throws Exception{
        String controller=source("ActiveVoiceController.java");
        String runtime=source("OfflineTilawa.java");
        assertTrue(controller.contains("boolean paused(){return pauseSettled&&runtime.paused();}"));
        String manual=controller.substring(controller.indexOf("boolean pauseForReview("),
            controller.indexOf("private void saveDrainedPauseCheckpoint()"));
        assertTrue(manual.indexOf("return runtime.pauseForReview(()->{")<manual.indexOf("pauseSettled=true;"));
        assertTrue(manual.indexOf("saveDrainedPauseCheckpoint();")<manual.indexOf("pauseSettled=true;"));
        assertTrue(manual.indexOf("pauseSettled=true;")<manual.lastIndexOf("ready.run();"));
        String lifecycle=controller.substring(controller.indexOf("boolean suspendForLifecycle("),
            controller.indexOf("boolean resumeLifecycle("));
        assertTrue(lifecycle.contains("if(paused()){"));
        assertTrue(lifecycle.indexOf("if(runtime.pauseForReview(()->{")<lifecycle.indexOf("pauseSettled=true;"));
        assertTrue(controller.contains("if(!paused()||!runtime.resumeAfterReview())return;"));
        assertTrue(lifecycle.contains("runtime.holdPaused();"));
        String restart=runtime.substring(runtime.indexOf("boolean resumeAfterReview()"),runtime.indexOf("private void releaseResume()"));
        assertTrue(restart.contains("!pauseDrained"));
        assertTrue(restart.contains("inference.resume(generation)"));
        String ack=runtime.substring(runtime.indexOf("void resumed(int id)"),runtime.indexOf("void frameDone("));
        assertTrue(ack.contains("!current(id)||epoch!=webEpoch||!resumeInFlight"));
        assertTrue(ack.contains("if(release)releaseResume()"));
        String pump=runtime.substring(runtime.indexOf("private void pump()"),runtime.indexOf("void stop()"));
        assertTrue(pump.contains("if(inFlight||resumeInFlight)return;"));
        assertTrue(pump.indexOf("if(inFlight||resumeInFlight)return;")<pump.indexOf("frames.poll()"));
        assertTrue(pump.indexOf("frames.poll()")<pump.indexOf("else if(capturePaused&&pauseRequested)"));
    }
    @Test public void shortInterimReviewOpensActualSignalPageEvenAfterManualBrowse(){
        RecitationJournal.Event signal=RecitationJournal.Event.voice("short-test","session","ACTIVE_REVIEW",
            java.time.Instant.EPOCH,new RecitationJournal.Word(18,2,110,1),
            RecitationJournal.Category.OMITTED_WORD,true,false);
        java.util.List<RecitationJournal.Event> reports=java.util.Collections.singletonList(signal);
        java.util.Set<Integer> pages=new java.util.TreeSet<>(java.util.Arrays.asList(17,18));
        assertEquals(18,VoiceReviewDialog.initialInterimPage(reports,pages,18));
        assertEquals(18,VoiceReviewDialog.initialInterimPage(reports,pages,17));
        assertEquals(18,VoiceReviewDialog.initialInterimPage(reports,pages,19));
        assertEquals(18,VoiceReviewDialog.initialInterimPage(java.util.Collections.emptyList(),pages,19));
        assertEquals(17,VoiceReviewDialog.initialInterimPage(java.util.Collections.emptyList(),pages,17));
        assertEquals(17,VoiceReviewDialog.initialInterimPage(reports,java.util.Collections.singleton(17),19));
        assertEquals(19,VoiceReviewDialog.initialInterimPage(java.util.Collections.emptyList(),
            java.util.Collections.emptySet(),19));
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
    @Test public void stopAfterCaptureEndedDrainsInsteadOfDiscardingTheTake()throws Exception{
        String runtime=source("OfflineTilawa.java");
        String stop=runtime.substring(runtime.indexOf("void stop()"),runtime.indexOf("void cancel()"));
        assertTrue(stop.contains("if(!recordStarted){cancel();return;}"));
        assertFalse(stop.contains("if(!inFlight&&frames.isEmpty()){cancel();return;}"));
        assertTrue(stop.contains("main.post(pump)"));
        assertTrue(runtime.contains("recordStarted=true;capturing=true;recordEnded=false;"));
    }
    @Test public void staleWebViewCallbacksCannotStartOrCancelANewCapture()throws Exception{
        String runtime=source("OfflineTilawa.java");
        assertTrue(runtime.contains("final int epoch=++webEpoch"));
        assertTrue(runtime.contains("new Bridge(epoch)"));
        // Warmup must remain within the same WebView epoch guard, and must
        // never launch capture while idle.
        assertTrue(runtime.contains("if(!closed&&epoch==webEpoch){ready=true;if(active)launch();else if(web!=null)web.evaluateJavascript(\"window.voiceWarmup()\",null);}"));
        assertTrue(runtime.contains("if(!closed&&epoch==webEpoch){if(active)fail(code);else{"));
        assertTrue(runtime.contains("Prewarm failure: "));
        assertTrue(runtime.contains("if(active&&web!=null)web.evaluateJavascript"));
        assertTrue(runtime.contains("return active&&!closed&&id==generation;"));
        assertTrue(runtime.contains("if(!active||closed||endSent||!recordStarted)return;"));
        assertTrue(runtime.contains("if((web==null&&inference==null)||!engineStarted)return;"));
        assertTrue(runtime.contains("VoiceInference.open(activity,new Bridge(++webEpoch))"));
        assertTrue(runtime.contains("if(inference!=null){inference.close();inference=null;}"));
        assertTrue(runtime.contains("generation++;webEpoch++;"));
    }
    @Test public void stalledBridgeCannotLeaveCaptureOrEndPendingIndefinitely()throws Exception{
        String runtime=source("OfflineTilawa.java");
        assertTrue(runtime.contains("inFlight=true;armBridgeTimeout();"));
        assertTrue(runtime.contains("endSent=true;armBridgeTimeout();"));
        assertTrue(runtime.contains("if(current(id)&&inFlight){clearBridgeTimeout()"));
        assertTrue(runtime.contains("if(current(id)&&endSent){"));
        assertTrue(runtime.contains("clearBridgeTimeout();active=false"));
        assertTrue(runtime.contains("frames.clear();main.removeCallbacks(pump);clearBridgeTimeout();"));
        assertTrue(runtime.contains("onRenderProcessGone"));
        assertTrue(runtime.contains("if(epoch==webEpoch&&v==web){if(active)fail(\"WEB_RENDERER\");else cancel();}"));
    }
    private boolean sessionLifecycleUsesDeferredResume()throws Exception{
        return source("HifzSessionActivity.java").contains("voiceController.requestLifecycleResume(()->{");
    }
    @Test public void ordinaryReadingVoiceRemainsOptionalAndIndependentOfProgression()throws Exception{
        String reading=source("StudyReaderActivity.java"),controller=source("ActiveVoiceController.java");
        assertTrue(reading.contains("!mapPreview&&voiceInspectionWord==null&&tilawaCorrection==null&&OfflineTilawa.assetsAvailable(this)"));
        assertTrue(reading.contains("||mapPreview||voiceInspectionWord!=null||tilawaCorrection!=null){readingVoiceError();return;}"));
        assertTrue(reading.contains("ActiveVoicePassage.completeVerses(geometry,geometry.lineIdsOnPage(folio))"));
        assertTrue(reading.contains("readingVoice.start(passage,visible,readingVoiceSession,\"READING\",saved==null?null:saved.beforeResume(route,index))"));
        assertTrue(reading.contains("if(!freeActiveMask||!freeActiveMaskPageReady)visible.addAll(passage.scope.wordsOnPage(folio))"));
        assertFalse(reading.contains("visible.addAll(passage.scope.words())"));
        assertTrue(reading.contains("ActiveVoicePassage.readingRoute(geometry,folio)"));
        // Manual paging must close the contextual panel before stopping capture; auto-follow must not.
        String paging=reading.substring(reading.indexOf("private void setPage(int requested)"),reading.indexOf("private String currentReadingReportSession()"));
        int gate=paging.indexOf("if(nativeReadingPageReview()&&!allowReadingPageTurn())return;");
        int manual=paging.indexOf("if(!readingAutoFollow){");
        int close=paging.indexOf("if(BuildConfig.AL_HEEKMA_ENABLED&&readingQuickReview!=null)readingQuickReview.close();",manual);
        int stop=paging.indexOf("stopReadingVoice();readingVoicePage=-1;",close);
        assertTrue(gate>=0&&manual>gate&&close>manual&&stop>close);
        assertTrue(paging.contains("readingVoiceSession=null;readingReviewedFolio=-1;"));
        assertTrue(reading.contains("if(BuildConfig.AL_HEEKMA_ENABLED&&!freeActiveMask)return;"));
        assertTrue(source("HifzSessionActivity.java").contains("if(BuildConfig.AL_HEEKMA_ENABLED)return false;"));
        assertTrue(reading.contains("mushaf.setVoiceWordBoxes(page,boxes)"));
        // Approved lifecycle change: suspend and drain, instead of ending every take.
        assertTrue(reading.contains("readingVoice.suspendForLifecycle(this::showReadingVoiceSuspended)"));
        assertTrue(reading.contains("isFinishing()||!readingVoice.suspendForLifecycle"));
        assertTrue(reading.contains("readingVoice.requestLifecycleResume(()->{"));
        assertTrue(sessionLifecycleUsesDeferredResume());
        assertTrue(controller.contains("!lifecycleSettled||!paused()"));
        assertTrue(controller.contains("takeStore.savePauseCheckpoint(takeId"));
        assertFalse(reading.contains("readingResumed=false;stopReadingVoice();"));
        assertTrue(reading.contains("if(readingVoice!=null)readingVoice.close();"));
        assertTrue(controller.contains("start(passage,preVisible,sessionId,\"ACTIVE_REVIEW\")"));
        String voice=reading.substring(reading.indexOf("private String readingSession("),reading.indexOf("    /** With the Tafsir open"));
        assertFalse(voice.contains("setActiveMurajaahCursor"));
        assertFalse(voice.contains("completeMurajaah"));
        assertFalse(voice.contains("setElapsedFor"));
    }
    @Test public void structuredVoiceHasExactPageScopeAndNeverCompletesPedagogicalWork()throws Exception{
        String session=source("HifzSessionActivity.java"),view=source("MushafView.java");
        String modes=session.substring(session.indexOf("private boolean structuredVoiceMode()"),
            session.indexOf("private String voiceSessionId()"));
        for(String mode:new String[]{"SABQI.equals(mode)","ITQAN.equals(mode)","LEARNING_CONSOLIDATION.equals(mode)",
                "RECENT_SABQI_REVIEW.equals(mode)","POST_FINAL_RECALL.equals(mode)"})
            assertTrue(mode,modes.contains(mode));
        assertFalse(modes.contains("MURAJAAH.equals(mode)"));
        assertTrue(session.contains("owned.retainAll(geometry.lineIdsOnPage(folio))"));
        assertTrue(session.contains("route.retainAll(currentSelection)"));
        assertTrue(session.contains("voiceController.start(passage,hints,voiceSessionId(),mode,saved==null?null:saved.beforeResume(route,index))"));
        assertTrue(session.contains("if(!settleStructuredVoice())return false;"));
        assertTrue(session.contains("structuredVoicePage!=currentPage"));
        assertTrue(view.contains("if(page!=requestedPage||!pageShown)return;"));
        String block=session.substring(session.indexOf("private void startStructuredVoice("),
            session.indexOf("private void toggleVoiceMicrophone()"));
        assertFalse(block.contains("recordSabqiRepetition"));
        assertFalse(block.contains("recordItqanRep"));
        assertFalse(block.contains("completeMurajaah"));
        assertFalse(block.contains("setElapsedFor"));
        java.nio.file.Path js=java.nio.file.Paths.get("src/main/assets/hifzreader/reader.js");
        if(!java.nio.file.Files.exists(js))js=java.nio.file.Paths.get("hifz-app").resolve(js);
        String reader=java.nio.file.Files.readString(js);
        assertTrue(reader.contains("let voiceWordBoxes=[];"));
        assertTrue(reader.contains("setVoiceWordBoxes(boxes)"));
        assertTrue(reader.contains("voiceWordBoxes.forEach"));
    }
    @Test public void multiPageFollowWaitsForPaintAndDoesNotOverrideManualBrowse()throws Exception{
        String session=source("HifzSessionActivity.java"),controller=source("ActiveVoiceController.java");
        String follow=session.substring(session.indexOf("private void followActiveVoicePage()"),
            session.indexOf("private void toggleVoiceMicrophone()"));
        assertTrue(follow.contains("voiceDisplayedPage!=currentPage"));
        assertTrue(follow.contains("voiceManualBrowse"));
        assertTrue(follow.contains("if(voiceController.lastReachedPage()>currentPage)goPage(1)"));
        assertTrue(session.contains("if(currentPage==page)followActiveVoicePage();"));
        assertTrue(session.contains("voiceController.notePaintedPage(mushaf,page)"));
        assertTrue(controller.contains("int reached=coverage.lastReachedPage()"));
        assertTrue(controller.contains("hints.removeIf(w->w.page!=page||coverage.contains(w))"));
    }
    @Test public void incompleteVoiceSegmentRemainsPendingAndDoesNotRestartMicrophone()throws Exception{
        String session=source("HifzSessionActivity.java"),passage=source("ActiveVoicePassage.java");
        assertTrue(passage.contains("final int firstRouteIndex,lastRouteIndex;"));
        assertTrue(session.contains("voiceNextSegment=route.get(passage.firstRouteIndex);"));
        assertTrue(session.contains("if(last>=0&&murajaahPlan!=null&&!voiceManualBrowse)"));
        assertTrue(session.contains("voiceNextSegment=last+1<murajaahPlan.traversalVerses.size()"));
        assertTrue(source("ActiveVoiceController.java").contains("if(coverage.complete())lastCompletedSegmentIndex=passage.lastRouteIndex;"));
        String permission=session.substring(session.indexOf("public void onRequestPermissionsResult"),session.indexOf("private void toggleAnnotationMode"));
        assertFalse(permission.contains("voiceController.start("));
    }
    @Test public void automaticPhoneticOnlyAfterExactClosedPageAndNeverInLiveTracker()throws Exception{
        String controller=source("ActiveVoiceController.java"),session=source("HifzSessionActivity.java"),review=source("VoiceReviewDialog.java");
        String event=controller.substring(controller.indexOf("void onEvent("),controller.indexOf("void onFinished("));
        assertFalse(event.contains("PhoneticReview"));
        assertFalse(event.contains("stop()"));
        assertTrue(controller.contains("lastCompletedSegmentIndex>=0&&coverage!=null&&coverage.complete()?takeId:null"));
        assertTrue(session.contains("take.equals(voiceController.completedTakeId())"));
        assertTrue(session.contains("voiceController!=null&&!voiceController.busy()"));
        assertTrue(review.contains("scope.coversWholePage(page,canonical)"));
        assertTrue(review.contains("takes.sealedPhoneticSegments(takeId)"));
        assertTrue(review.contains("!activity.hasWindowFocus()"));
    }
    @Test public void closedCurrentTakeHasDirectPhoneticReviewWithoutWaitingForLearningCredit()throws Exception{
        String review=source("VoiceReviewDialog.java");
        assertTrue(review.contains("VoiceTakeStore.Take latest=recordings.isEmpty()?null:recordings.get(0)"));
        assertTrue(review.contains("takes.phoneticReference(latest.id)!=null?latest.id:null"));
        assertTrue(review.contains("if(i==ordered.size())openPhoneticReview(phoneticTake)"));
        assertTrue(review.contains("else if(labels.length==0&&phoneticTake!=null)"));
        assertTrue(review.contains("takes.phoneticReference(takeId)==null"));
        String interim=review.substring(review.indexOf("void showInterim("),review.indexOf("private void details("));
        assertFalse(interim.contains("openPhoneticReview"));
    }
    @Test public void recordingsRemainAccessibleAndPartialTakesDoNotBecomeComplete()throws Exception{
        String store=source("VoiceTakeStore.java"),review=source("VoiceReviewDialog.java");
        assertTrue(store.contains("session==null||t.session.equals(session)"));
        assertTrue(store.contains("if(metadataOnly)delete(t.id);"));
        assertTrue(store.contains("!child.getName().equals(\"take.json\")"));
        assertTrue(review.contains("takes.forSession(reportId==null?null:sessionId)"));
        assertTrue(review.contains("if(takes.hasAnyRecording())"));
        assertTrue(review.contains("if(reportId==null||t.reports.contains(reportId)||reportId.startsWith(\"phonetic:\"+t.id+\":\"))rows.add(t)"));
        assertTrue(review.contains("boolean evaluated=!recordings.isEmpty()"));
        assertTrue(review.contains("if(!t.evaluated||!t.complete||t.observedPages.isEmpty())evaluated=false"));
        assertTrue(review.contains("sessionId==null?Collections.emptyList():takes.forSession(sessionId)"));
        assertTrue(source("VoicePcmSegments.java").contains("VoiceTakeStore.requireFreeSpace(directory.getUsableSpace())"));
        VoiceTakeStore.requireFreeSpace(17L*1024*1024);
        try{VoiceTakeStore.requireFreeSpace(1);fail("Low storage not guarded");}
        catch(java.io.IOException expected){}
    }
    @Test public void recreationAndCheckerDrainCannotRaceAnotherCaptureOrDeleteItsTake()throws Exception{
        String runtime=source("OfflineTilawa.java"),store=source("VoiceTakeStore.java"),controller=source("ActiveVoiceController.java");
        assertTrue(runtime.contains("MIC_WORKER.compareAndSet(false,true)"));
        assertTrue(runtime.contains("takeStore.reserveFinalization(take);"));
        assertTrue(runtime.contains("takeStore.ended(take);\n            recordEnded=true;\n            MIC_WORKER.set(false);"));
        assertTrue(runtime.contains("finally{takeStore.releaseFinalization(completedTake);}"));
        String cancel=runtime.substring(runtime.indexOf("void cancel()"),runtime.indexOf("private void fail("));
        assertTrue(cancel.contains("if(takeId!=null){takeStore.releaseFinalization(takeId);"));
        assertTrue(cancel.contains("if(BuildConfig.AL_HEEKMA_ENABLED)takeStore.ended(takeId);"));
        assertTrue(store.contains("LIVE.contains(id)||FINALIZING.contains(id)"));
        assertTrue(store.contains("if(protectedTake(id))return false;"));
        assertTrue(store.contains("if(protectedTake(id))throw new IOException("));
        assertTrue(controller.indexOf("takeStore.finalized(takeId")<controller.indexOf("takeStore.releaseFinalization(takeId)"));
        assertTrue(controller.indexOf("takeStore.releaseFinalization(takeId)")<controller.indexOf("host.reportAvailable(reports)"));
    }
}
