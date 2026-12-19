package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.widget.FrameLayout;
import java.time.Instant;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Optional active-review recognition. It has no access to credit/cursor APIs.
 * Page movement is a display callback only. Signal review is never compulsory.
 */
final class ActiveVoiceController implements OfflineTilawa.Listener {
    interface Host {
        void recordingChanged(boolean recording);
        default void captureStarted() {}
        default void lifecyclePaused() {}
        default void nativePageBoundary() {}
        default void previewChanged(List<Event> reports) {}
        void displayChanged(int nextPage);
        void reportAvailable(List<Event> reports);
        default void evaluationUnavailable() {}
        void failure();
    }
    private final OfflineTilawa runtime;
    private final Activity activity;
    private boolean ownsKeepScreenOn;
    private final RecitationJournalStore journal;
    private final VoiceTakeStore takeStore;
    private String takeId, captureSession, captureMode;
    private final Host host;
    private ActiveVoicePassage passage;
    private NativeRecitation nativeRecitation;
    private CarryoverReview carryoverReview;
    // Internal Android bench only. Do not retain audio or word data in timing.
    long fixtureTailObservedMs, fixtureVerdictDeliveredMs, fixtureJournalReadyMs;
    private VoiceTrackerProjection tracker;
    private VoiceObservationWindow coverage;
    private int lastCompletedSegmentIndex=-1;
    private TilawaEvidenceAdapter adapter;
    private final Map<String,JSONObject> checker=new LinkedHashMap<>();
    private boolean tracking;
    // Native final coverage remains renderable after the microphone stops.
    // It is scoped to this controller's take, not a Hifz acquisition or a new recording.
    private boolean retainedNativeDisplay;
    private boolean boundaryDelivered;
    private boolean requestedPageEnd;
    private final android.os.Handler previewHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean previewPending;
    private String previewSignature="";
    private List<Event> visiblePreview=Collections.emptyList();
    private final Runnable previewDelivery=()->deliverPreview();
    private void deliverPreview(){
        previewPending=false;
        if(!tracking||adapter==null||coverage==null)return;
        try{
            List<Event> reports=previewReports();
            StringBuilder signature=new StringBuilder();
            for(Event e:reports)signature.append(e.id).append(':').append(e.verdict).append(';');
            String encoded=signature.toString();
            if(!encoded.equals(previewSignature)){
                previewSignature=encoded;visiblePreview=reports;
                host.previewChanged(reports);host.displayChanged(0);
            }
        }catch(Exception ignored){/* provisional UI never breaks capture */}
    }
    private void queuePreview(){
        if(BuildConfig.PHONETIC_ENABLED||previewPending||!tracking)return;
        previewPending=true;previewHandler.postDelayed(previewDelivery,350L);
    }
    private void clearPreview(){
        previewHandler.removeCallbacks(previewDelivery);previewPending=false;visiblePreview=Collections.emptyList();
        if(nativeRecitation!=null||!previewSignature.isEmpty()){previewSignature="";host.previewChanged(Collections.emptyList());}
    }
    private boolean lifecycleSuspended,lifecycleSettled,pauseSettled;
    private Runnable deferredLifecycleResume;
    private int lastFollowPage;
    private Word recoveryAnchor;
    private VoicePauseCheckpoint restoredDisplay;
    private Word restoredAnchor;
    private boolean screenReceiverRegistered;
    private final Runnable stopFromNotification=this::stop;
    private final android.os.Handler screenHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable checkScreenReturn;

    private final BroadcastReceiver screenReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction())&&runtime.captureRequested()){
                screenHandler.removeCallbacks(checkScreenReturn);
                suspendForLifecycle(host::lifecyclePaused);
            }else if(Intent.ACTION_SCREEN_ON.equals(intent.getAction())
                    &&RecitationForegroundService.isForeground(stopFromNotification)){
                screenHandler.postDelayed(checkScreenReturn,1000L);
            }
        }
    };

    ActiveVoiceController(Activity activity,FrameLayout viewHost,Host host){
        this.host=host;
        this.activity=activity;
        journal=new RecitationJournalStore(activity);
        takeStore=new VoiceTakeStore(activity);
        runtime=new OfflineTilawa(activity,viewHost,this);
        checkScreenReturn=()->{
            if(!activity.hasWindowFocus()&&runtime.captureRequested())
                suspendForLifecycle(host::lifecyclePaused);
        };
        IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        try{
            if(android.os.Build.VERSION.SDK_INT>=33)activity.registerReceiver(screenReceiver,filter,Context.RECEIVER_NOT_EXPORTED);
            else activity.registerReceiver(screenReceiver,filter);
            screenReceiverRegistered=true;
        }catch(RuntimeException unavailable){android.util.Log.w("HaafidhVoice","Screen-off receiver unavailable; Activity pause still protects the take");}
    }

    /** Prevent inactivity timeout during recitation. Turning the screen off
     * deliberately preserves only a Carryover capture already in foreground. */
    private void keepScreenAwake(boolean keep){
        android.view.Window window=activity.getWindow();
        int flag=android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        if(keep){
            if((window.getAttributes().flags&flag)==0){
                window.addFlags(flag);ownsKeepScreenOn=true;
            }
        }else if(ownsKeepScreenOn){
            ownsKeepScreenOn=false;window.clearFlags(flag);
        }
    }
    private void recordingChanged(boolean recording){
        if(!recording)releaseForeground();
        keepScreenAwake(recording);host.recordingChanged(recording);
    }

    private void releaseForeground(){
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER)
            RecitationForegroundService.release(activity,stopFromNotification);
    }

    private boolean recordingWithScreenOff(){
        android.os.PowerManager power=activity.getSystemService(android.os.PowerManager.class);
        return BuildConfig.TAJWEEDFORMER_CARRYOVER&&runtime.microphoneAcknowledged()
            &&power!=null&&!power.isInteractive()
            &&RecitationForegroundService.isForeground(stopFromNotification);
    }

    private String failureCode="";
    String failureCode(){return failureCode;}
    void prewarm(){runtime.prewarm();}
    boolean busy(){return runtime.busy();}
    boolean tracking(){return tracking;}
    int completedRouteIndex(){return lastCompletedSegmentIndex;}
    int pageSegmentEnd(){return passage==null?-1:passage.lastRouteIndex;}
    boolean nativeMatched(){return carryoverReview!=null?!carryoverReview.recognized.isEmpty():nativeRecitation!=null&&nativeRecitation.hasMatch();}
    boolean nativePageTailObserved(){
        List<Word> words=passage.scope.words();
        return carryoverReview!=null&&carryoverReview.recognized.contains(words.get(words.size()-1));
    }
    boolean nativeRangeComplete(){return carryoverReview!=null?carryoverReview.recognized.size()==passage.scope.words().size():nativeRecitation!=null&&nativeRecitation.reviewComplete();}
    Set<Word> nativeVisibleWords(){return nativeRecitation==null?BuildConfig.TAJWEEDFORMER_CARRYOVER&&tracker!=null?tracker.visible():Collections.emptySet():new LinkedHashSet<>(nativeRecitation.visible());}
    /** Only the exact finished take, after its metadata is committed. */
    String completedTakeId(){return !busy()&&lastCompletedSegmentIndex>=0&&coverage!=null&&coverage.complete()?takeId:null;}
    /** Microphone release alone is not evidence that the official checker drained. */
    boolean paused(){return pauseSettled&&runtime.paused();}
    boolean pauseForReview(Runnable ready){
        if(paused()){runtime.holdPaused();ready.run();return true;}
        return runtime.pauseForReview(()->{
            if(!runtime.paused())return;
            releaseForeground();
            if(BuildConfig.TAJWEEDFORMER_CARRYOVER)keepScreenAwake(false);
            saveDrainedPauseCheckpoint();
            pauseSettled=true;
            ready.run();
        });
    }
    private void saveDrainedPauseCheckpoint(){
        if(!runtime.paused())return;
        saveObservedCheckpoint();
    }
    /** Persist evidence already received before the window can be destroyed.
     * A pre-drain snapshot is never a final verdict; a later drained one replaces it. */
    private void saveObservedCheckpoint(){
        if(takeId==null||tracker==null||passage==null||coverage==null)return;
        try{
            boolean anchorObserved=recoveryAnchor!=null&&(BuildConfig.TAJWEEDFORMER_ENABLED
                ?tracker.visibleForRender().contains(recoveryAnchor):coverage.contains(recoveryAnchor));
            Word anchor=anchorObserved?recoveryAnchor:restoredAnchor;
            Set<Word> visible=nativeRecitation==null?tracker.visible():nativeRecitation.visible();
            takeStore.savePauseCheckpoint(takeId,VoicePauseCheckpoint.captureResumed(passage.scope,visible,anchor,restoredDisplay));
        }catch(Exception failed){android.util.Log.w("HaafidhVoice","Observed checkpoint unavailable");}
    }
    void resumeAfterReview(){
        if(!paused()||!runtime.resumeAfterReview())return;
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
            RecitationForegroundService.request(activity,stopFromNotification);
            keepScreenAwake(true);
        }
        lifecycleSuspended=false;lifecycleSettled=false;
        // Keep the settled checkpoint until the microphone actually opens.
        if(!BuildConfig.AL_HEEKMA_ENABLED)pauseSettled=false;
    }
    boolean suspendedForLifecycle(){return lifecycleSuspended&&runtime.busy();}
    /** Keep the official tracker and its PCM take alive, but release the microphone.
     * A pending pause is not permission to stop or restart the capture.
     */
    boolean suspendForLifecycle(Runnable settled){
        if(!runtime.busy())return false;
        if(recordingWithScreenOff())return true;
        releaseForeground();
        deferredLifecycleResume=null; // Never reopen the microphone after a second background transition.
        if(lifecycleSuspended)return true; // A second background transition cannot discard the paused take.
        lifecycleSuspended=true;lifecycleSettled=false;
        runtime.holdPaused();
        saveObservedCheckpoint();
        if(paused()){
            saveDrainedPauseCheckpoint();
            lifecycleSettled=true;
            settled.run();
            return true;
        }
        if(runtime.pauseForReview(()->{
            if(!lifecycleSuspended||!runtime.paused())return;
            saveDrainedPauseCheckpoint();
            pauseSettled=true;
            lifecycleSettled=true;
            settled.run();
            Runnable resume=deferredLifecycleResume;deferredLifecycleResume=null;
            if(resume!=null&&resumeLifecycle())resume.run();
        }))return true;
        lifecycleSuspended=false;lifecycleSettled=false;
        return false;
    }
    /** An explicit foreground tap is remembered if the official worker is still draining. */
    boolean requestLifecycleResume(Runnable resumed){
        if(!suspendedForLifecycle())return false;
        if(resumeLifecycle()){resumed.run();return true;}
        deferredLifecycleResume=resumed;return true;
    }
    boolean resumeLifecycle(){
        if(!suspendedForLifecycle()||!lifecycleSettled||!paused())return false;
        deferredLifecycleResume=null;
        resumeAfterReview();
        return true;
    }
    int lastReachedPage(){return coverage==null?0:coverage.lastReachedPage();}
    void notePaintedPage(MushafView view,int page){
        if(!busy()||passage==null||adapter==null||coverage==null)return;
        Set<Word> hints=view.voicePreVisible(passage.scope,page);
        hints.removeIf(w->w.page!=page||coverage.contains(w));
        adapter.noteVisible(hints);
    }
    Set<Integer> observedPages(){return coverage==null?Collections.emptySet():coverage.observedPages();}
    List<Event> interimReports()throws JSONException{
        if(!paused())return Collections.emptyList();
        return previewReports();
    }
    private List<Event> previewReports()throws JSONException{
        if(nativeRecitation!=null)return nativeRecitation.preview();
        JSONArray latest=new JSONArray(),confirmed=new JSONArray();
        for(JSONObject e:checker.values()){
            latest.put(e);
            if("confirmed".equals(e.optString("state")))confirmed.put(e);
        }
        List<Event> reports=new ArrayList<>();
        for(Event e:adapter.finalReports(confirmed,latest))
            { Event accepted=adapter.reviewableForTake(e,coverage);if(accepted!=null)reports.add(accepted); }
        // These temporary objects never reach the journal or take metadata.
        return reports;
    }
    void start(ActiveVoicePassage passage,Collection<Word> preVisible,String sessionId){
        start(passage,preVisible,sessionId,"ACTIVE_REVIEW");
    }
    void start(ActiveVoicePassage passage,Collection<Word> preVisible,String sessionId,String mode){
        start(passage,preVisible,sessionId,mode,null);
    }
    void start(ActiveVoicePassage passage,Collection<Word> preVisible,String sessionId,String mode,VoicePauseCheckpoint prior){
        if(busy())return;
        retainedNativeDisplay=false;
        deferredLifecycleResume=null;
        lifecycleSuspended=false;lifecycleSettled=false;pauseSettled=false;
        this.passage=passage;
        boundaryDelivered=false;requestedPageEnd=false;
        failureCode="";
        tracker=new VoiceTrackerProjection(passage.scope);
        coverage=new VoiceObservationWindow(passage.scope);
        recoveryAnchor=null;
        restoredDisplay=prior;
        restoredAnchor=prior!=null&&prior.last!=null&&passage.scope.indexOf(prior.last)>=0?prior.last:null;
        lastCompletedSegmentIndex=-1;
        clearPreview();checker.clear();
        lastFollowPage=passage.scope.words().get(0).page;
        takeId=UUID.randomUUID().toString();
        captureSession=sessionId;captureMode=mode;
        carryoverReview=null;
        fixtureTailObservedMs=fixtureVerdictDeliveredMs=fixtureJournalReadyMs=0;
        nativeRecitation=BuildConfig.AL_HEEKMA_ENABLED
            ?new NativeRecitation(passage.scope,sessionId,takeId,mode):null;
        adapter=new TilawaEvidenceAdapter(sessionId,takeId,mode,Instant.now(),
            passage.scope.words(),preVisible);
        PhoneticCapturePriority.PROCESS.captureStarting(this);
        keepScreenAwake(true);
        try{runtime.start(passage.request,sessionId,takeId);}
        finally{if(!runtime.busy()){keepScreenAwake(false);PhoneticCapturePriority.PROCESS.captureEnded(this);}}
        recordingChanged(runtime.captureRequested());
    }
    void permissionResult(int[] grants){runtime.permissionResult(grants);if(!runtime.busy())PhoneticCapturePriority.PROCESS.captureEnded(this);recordingChanged(runtime.captureRequested());}
    void finishPage(boolean pageEndRequested){requestedPageEnd=pageEndRequested;stop();}
    void stop(){releaseForeground();deferredLifecycleResume=null;lifecycleSuspended=false;pauseSettled=false;runtime.stop();if(!runtime.busy()){PhoneticCapturePriority.PROCESS.captureEnded(this);tracking=false;clearPreview();recordingChanged(false);}}
    void close(){
        releaseForeground();
        screenHandler.removeCallbacks(checkScreenReturn);
        deferredLifecycleResume=null;if(runtime.captureRequested())saveObservedCheckpoint();lifecycleSuspended=false;pauseSettled=false;
        if(screenReceiverRegistered){screenReceiverRegistered=false;try{activity.unregisterReceiver(screenReceiver);}catch(IllegalArgumentException ignored){}}
        try{runtime.close();}finally{keepScreenAwake(false);PhoneticCapturePriority.PROCESS.captureEnded(this);tracking=false;retainedNativeDisplay=false;clearPreview();}
    }
    void cancel(){retainedNativeDisplay=false;deferredLifecycleResume=null;lifecycleSuspended=false;pauseSettled=false;runtime.cancel();PhoneticCapturePriority.PROCESS.captureEnded(this);tracking=false;clearPreview();recordingChanged(false);}
    JSONArray visibleBoxes(int page){
        JSONArray boxes=new JSONArray();
        if((!tracking&&!retainedNativeDisplay)||tracker==null||passage==null)return boxes;
        if(restoredDisplay!=null)boxes=restoredDisplay.boxesOnPage(page,WordGeometryRepository.shared(activity));
        Set<Word> visible=nativeRecitation==null?tracker.visibleForRender():nativeRecitation.visible();
        JSONArray current=passage.scope.visibleBoxes(page,visible);
        for(int i=0;i<current.length();i++)boxes.put(current.optJSONArray(i));
        return boxes;
    }
    @Override public void onStarted(){
        tracking=true;
        if(lifecycleSuspended||runtime.capturePausedOrRequested())return;
        pauseSettled=false;
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER)
            RecitationForegroundService.request(activity,stopFromNotification);
        recordingChanged(true);host.captureStarted();
    }
    @Override public void onEvent(JSONObject event){
        if(!tracking)return;
        // V4 observations are a display-only channel, not legacy checker
        // events, native verdicts, acquisition credit or final fault reports.
        if("v4_observed".equals(event.optString("type"))){
            if(nativeRecitation!=null||tracker==null)return;
            long before=tracker.revision();
            tracker.acceptV4Snapshot(event);
            Set<Word> observed=tracker.visibleForRender();
            // The snapshot is canonical location only. Full observation can end
            // capture but never grants a verdict or Hifz credit.
            recoveryAnchor=null;
            for(Word word:observed)recoveryAnchor=word;
            if(recoveryAnchor!=null)restoredAnchor=null;
            if(tracker.revision()!=before)host.displayChanged(0);
            if(passage.reviewPage>0&&!boundaryDelivered&&!runtime.capturePausedOrRequested()
                    &&(observed.size()==passage.scope.words().size()||BuildConfig.TAJWEEDFORMER_CARRYOVER
                        &&observed.contains(passage.scope.words().get(passage.scope.words().size()-1)))){
                boundaryDelivered=true;
                if(BuildConfig.CARRYOVER_PCM_FIXTURE)fixtureTailObservedMs=android.os.SystemClock.elapsedRealtime();
                host.nativePageBoundary();
            }
            return;
        }
        long nativePreviewBefore=nativeRecitation==null?0:nativeRecitation.previewRevision();
        long nativeVisibleBefore=nativeRecitation==null?0:nativeRecitation.visibleRevision();
        if(nativeRecitation!=null&&nativeRecitation.accept(event)){
            if(nativePreviewBefore!=nativeRecitation.previewRevision()){
                visiblePreview=nativeRecitation.preview();
                host.previewChanged(visiblePreview);
            }
            if(nativeVisibleBefore!=nativeRecitation.visibleRevision())host.displayChanged(0);
            if(passage.reviewPage>0&&!boundaryDelivered&&nativeRecitation.reachedNativeEnd()){
                boundaryDelivered=true;host.nativePageBoundary();
            }
            return;
        }
        if("checker".equals(event.optString("type"))){
            String id=event.optString("id","");
            if(!id.isEmpty()){checker.put(id+":"+event.optInt("occurrence",1),event);if(nativeRecitation==null)queuePreview();}
            if(nativeRecitation!=null&&nativeVisibleBefore!=nativeRecitation.visibleRevision())host.displayChanged(0);
        }
        if(!"position".equals(event.optString("type")))return;
        coverage.accept(event);
        if(nativeRecitation==null&&!checker.isEmpty())queuePreview();
        long before=tracker.revision();
        Word at=tracker.accept(event);
        // Keep the latest valid observed anchor, not the furthest revealed word.
        if(recoveryAnchor!=null&&!coverage.contains(recoveryAnchor))recoveryAnchor=null;
        if(restoredAnchor!=null){
            JSONArray withdrawn=event.optJSONArray("withdrawn");
            if(withdrawn!=null)for(int i=0;i<withdrawn.length();i++){
                JSONObject w=withdrawn.optJSONObject(i);
                if(w!=null&&w.optInt("surah")==restoredAnchor.surah&&w.optInt("ayah")==restoredAnchor.ayah
                        &&w.optInt("word")==restoredAnchor.index){restoredAnchor=null;break;}
            }
        }
        if(at!=null&&coverage.contains(at)){recoveryAnchor=at;restoredAnchor=null;}
        int reached=coverage.lastReachedPage();
        int next=reached>lastFollowPage?reached:0;
        if(next>0)lastFollowPage=next;
        if(next>0||nativeRecitation==null&&before!=tracker.revision())host.displayChanged(next);
    }
    @Override public void onFinished(JSONArray mistakes){
        if(BuildConfig.TAJWEEDFORMER_CARRYOVER){
            finishCarryover(mistakes);
            return;
        }
        deferredLifecycleResume=null;lifecycleSuspended=false;pauseSettled=false;
        PhoneticCapturePriority.PROCESS.captureEnded(this);
        // onFinished follows the native final-word batches. Preserve their exact
        // covered-word projection before notifying the host that capture stopped.
        retainedNativeDisplay=nativeRecitation!=null&&nativeRecitation.hasMatch();
        tracking=false;clearPreview();recordingChanged(false);
        try{
            JSONArray observed=new JSONArray();for(JSONObject e:checker.values())observed.put(e);
            List<Event> reports=new ArrayList<>();
            for(Event r:adapter.finalReports(mistakes,observed))
                { Event accepted=adapter.reviewableForTake(r,coverage);if(accepted!=null)reports.add(BuildConfig.PHONETIC_ENABLED?accepted:accepted.sessionOnlyVoice()); }
            if(nativeRecitation!=null){
                reports=nativeRecitation.finalReports(reports,adapter.confirmedOmissionBounds(reports,coverage));
                takeStore.saveUnlocatedDiagnostics(takeId,nativeRecitation.unlocated());
                if(passage.reviewPage>0){
                    reports=nativeRecitation.pageReports(passage.reviewPage,reports);
                    reports.addAll(nativeRecitation.pageVerifications(passage.reviewPage,reports,requestedPageEnd));
                }
            }
            if(!reports.isEmpty()&&!journal.append(reports))throw new IllegalStateException("Journal write");
            // A silence/partial take cannot become a zero-error completed evaluation.
            boolean evaluated=nativeRecitation==null?coverage.hasEvidence():nativeRecitation.hasMatch();
            takeStore.finalized(takeId,reports,evaluated,coverage.complete()&&
                (nativeRecitation==null||nativeRecitation.reviewComplete()),coverage.observedPages());
            // Capture is sealed here, never in onEvent. Optional reference failure
            // must not alter the existing Tilawa report or its completion status.
            if(BuildConfig.PHONETIC_ENABLED)try{takeStore.savePhoneticReference(takeId,
                PhoneticTakeReference.fromObservedPrefix(passage.scope,coverage));}
            catch(Exception ignored){}
            takeStore.releaseFinalization(takeId); // inventory sees the committed take before refreshing UI
            if(coverage.complete())lastCompletedSegmentIndex=passage.lastRouteIndex;
            host.reportAvailable(reports);
        }catch(Exception invalid){failureCode="FINALIZE";takeStore.releaseFinalization(takeId);host.failure();}
    }
    private void finishCarryover(JSONArray payload){
        if(BuildConfig.CARRYOVER_PCM_FIXTURE)fixtureVerdictDeliveredMs=android.os.SystemClock.elapsedRealtime();
        deferredLifecycleResume=null;lifecycleSuspended=false;pauseSettled=false;
        PhoneticCapturePriority.PROCESS.captureEnded(this);
        retainedNativeDisplay=tracker!=null&&!tracker.visibleForRender().isEmpty();
        tracking=false;clearPreview();recordingChanged(false);
        try{
            Set<Word> observed=tracker.visibleForRender();
            List<Word> scoped=passage.scope.words();
            boolean tailObserved=observed.contains(scoped.get(scoped.size()-1));
            JSONObject drained=payload.getJSONObject(0);
            carryoverReview=new CarryoverReview(passage.scope,drained,observed,
                captureSession,takeId,captureMode,tailObserved);
            if(BuildConfig.CARRYOVER_PCM_FIXTURE&&passage.reviewPage==515){
                Word tail=scoped.get(scoped.size()-1);
                JSONArray evidence=drained.getJSONArray("diagnostics");
                int located=0,officialTail=0;
                String state="missing";
                for(int i=0;i<evidence.length();i++){
                    JSONObject piece=evidence.getJSONObject(i);
                    Word position=CarryoverReview.location(passage.scope,piece);
                    if(position!=null)located++;
                    if(tail.equals(position)){
                        officialTail++;
                        String kind=piece.optString("verdict");
                        state="correct".equals(kind)||"tajweedWarning".equals(kind)||"skipped".equals(kind)
                            ?kind:"other";
                    }
                }
                android.util.Log.i("HaafidhTerminalTrace","diagnostic page=515 scope="+scoped.size()
                    +" live="+observed.size()+" liveTail="+tailObserved+" nativeLocated="+located
                    +" nativeTailCount="+officialTail+" nativeTailState="+state
                    +" recognized="+carryoverReview.recognized.size()
                    +" finalTail="+carryoverReview.recognized.contains(tail));
            }
            if(!carryoverReview.reports.isEmpty()&&!journal.append(carryoverReview.reports))
                throw new IllegalStateException("Journal write");
            Set<Integer> folios=new LinkedHashSet<>();
            for(Word word:carryoverReview.recognized)folios.add(word.page);
            takeStore.saveUnlocatedDiagnostics(takeId,carryoverReview.remainingEvidence);
            takeStore.finalized(takeId,carryoverReview.reports,nativeMatched(),nativeRangeComplete(),folios);
            takeStore.releaseFinalization(takeId);
            if(nativeRangeComplete())lastCompletedSegmentIndex=passage.lastRouteIndex;
            if(BuildConfig.CARRYOVER_PCM_FIXTURE)fixtureJournalReadyMs=android.os.SystemClock.elapsedRealtime();
            host.reportAvailable(carryoverReview.reports);
        }catch(Exception invalid){failureCode="FINALIZE";takeStore.releaseFinalization(takeId);host.failure();}
    }
    @Override public void onFinishedWithoutEvaluation(){
        deferredLifecycleResume=null;lifecycleSuspended=false;pauseSettled=false;
        PhoneticCapturePriority.PROCESS.captureEnded(this);
        retainedNativeDisplay=tracker!=null&&!tracker.visibleForRender().isEmpty();
        tracking=false;clearPreview();recordingChanged(false);
        try{
            Set<Integer> folios=new LinkedHashSet<>();
            for(Word word:tracker.visibleForRender())folios.add(word.page);
            takeStore.finalized(takeId,Collections.emptyList(),false,false,folios);
            host.evaluationUnavailable();
        }catch(Exception invalid){failureCode="FINALIZE";host.failure();}
    }
    @Override public void onFailure(){
        retainedNativeDisplay=false;
        failureCode=runtime.lastFailureCode();
        // Only already delivered native observations are recoverable. This is not
        // a drained or evaluated take; resume still requires an explicit tap.
        if(tracking&&tracker!=null&&passage!=null)saveObservedCheckpoint();
        deferredLifecycleResume=null;lifecycleSuspended=false;pauseSettled=false;PhoneticCapturePriority.PROCESS.captureEnded(this);tracking=false;clearPreview();recordingChanged(false);host.failure();
    }
}
