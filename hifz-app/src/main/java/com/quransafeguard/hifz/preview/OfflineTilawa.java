package com.quransafeguard.hifz.preview;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebSettings;
import android.widget.FrameLayout;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.concurrent.ArrayBlockingQueue;

/** Local-only voice transport. Never receives a HifzPrefs or a pedagogical controller. */
final class OfflineTilawa {
    static final int PERMISSION=21710;
    private static final String HOST="appassets.androidplatform.net";
    private static final String PREFIX="/voice/";
    private static final int RATE=16000;
    // Activity recreation must not race the preceding native microphone worker.
    private static final java.util.concurrent.atomic.AtomicBoolean MIC_WORKER=new java.util.concurrent.atomic.AtomicBoolean();
    interface Listener {
        void onStarted();
        void onEvent(JSONObject event);
        void onFinished(JSONArray mistakes);
        default void onFinishedWithoutEvaluation() { onFailure(); }
        void onFailure();
    }

    private final Activity activity;
    private final FrameLayout host;
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    // Up to 120s of bounded PCM while the pinned model initializes (3.84 MB raw).
    // A full queue is a visible failure, never a silent drop or fabricated word.
    static final int PCM_QUEUE_FRAMES=1500;
    private final ArrayBlockingQueue<byte[]> frames=new ArrayBlockingQueue<>(PCM_QUEUE_FRAMES);
    private WebView web;
    private VoiceInference inference;
    private int generation;
    private JSONObject passage;
    private String takeId,sessionId;
    private final VoiceTakeStore takeStore;
    private final boolean ephemeralCorrection;
    private final java.util.function.ToIntFunction<byte[]> debugPcm;
    private boolean ready,awaitingPermission,active,inFlight,endSent,closed,recordStarted,engineStarted;
    private long startMs,engineMs;
    private long firstEventMs,lastEventMs,endDispatchedMs;
    private volatile long inputEndedMs;
    private volatile long micMs;
    private volatile int peakQueued;
    private long dispatchedBytes,acknowledgedBytes;
    private int inFlightBytes;
    private int webEpoch;
    private volatile boolean capturing,recordEnded=true,captureFailed,abortCapture;
    private long maxEventDeliveryMs,maxEventHandlingMs,maxQueueWaitMs;
    private volatile long capturedBytes,maxCaptureWriteMs;
    private volatile String captureFailureCode="PCM";
    private String lastFailureCode="";
    String lastFailureCode(){return lastFailureCode;}
    private volatile boolean pauseRequested,capturePaused;
    private final Object captureGate=new Object();
    private Runnable pausedCallback;
    private boolean pauseDrained,resumeInFlight,resumeWanted;
    private boolean nativePauseInFlight,nativeLaunched,nativeStopWanted;
    private long resumeRequestedAt;
    private Thread recorder;
    private final Runnable pump=this::pump;
    // Transport guard only: the worker's own request timeout is 30 seconds.
    private final Runnable bridgeTimeout=()->{if(active&&!closed&&(inFlight||endSent||resumeInFlight||nativePauseInFlight))fail(resumeInFlight?"RESUME_TIMEOUT":"BRIDGE_TIMEOUT");};
    private void armBridgeTimeout(){main.removeCallbacks(bridgeTimeout);main.postDelayed(bridgeTimeout,35000);}
    private void clearBridgeTimeout(){main.removeCallbacks(bridgeTimeout);}

    OfflineTilawa(Activity activity,FrameLayout host,Listener listener){
        this(activity,host,listener,false);
    }
    /** Read-only correction: use identical official PCM transport without storing a new take. */
    OfflineTilawa(Activity activity,FrameLayout host,Listener listener,boolean ephemeralCorrection){
        this(activity,host,listener,ephemeralCorrection,null);
    }

    OfflineTilawa(Activity activity,FrameLayout host,Listener listener,boolean ephemeralCorrection,
                  java.util.function.ToIntFunction<byte[]> debugPcm){
        if(debugPcm!=null&&(!BuildConfig.CARRYOVER_PCM_FIXTURE||!ephemeralCorrection))
            throw new IllegalArgumentException("PCM fixture requires the internal Carryover build");
        this.activity=activity;this.host=host;this.listener=listener;
        this.takeStore=new VoiceTakeStore(activity);this.ephemeralCorrection=ephemeralCorrection;
        this.debugPcm=debugPcm;
    }

    static String errorMessage(Activity activity,String code){
        if(BuildConfig.TAJWEEDFORMER_ENABLED&&code!=null){
            switch(code){
                case "V4_needs_connection":
                case "V4_download_failed":
                    return activity.getString(R.string.voice_v4_connect_retry);
                case "V4_invalid_key":
                case "V4_server_rejected":
                    return activity.getString(R.string.voice_v4_activation_refused);
                default: break;
            }
        }
        String generic=activity.getString(R.string.voice_error);
        return code==null||code.isEmpty()?generic:generic+" ["+code+"]";
    }

    static boolean assetsAvailable(Activity activity){
        if(BuildConfig.TAJWEEDFORMER_ENABLED)return true; // SDK manages its own protected model.
        try(java.io.InputStream ignored=activity.getAssets().open(BuildConfig.AL_HEEKMA_ENABLED ? "alheekma/model.onnx" : "voice/index.html")){
            return true;
        }catch(java.io.IOException absent){return false;}
    }

    /** Prepare only the local worker/model; never request permission or capture PCM. */
    void prewarm(){
        if(closed||busy()||!assetsAvailable(activity))return;
        if(BuildConfig.AL_HEEKMA_ENABLED||BuildConfig.TAJWEEDFORMER_ENABLED){
            if(inference==null)createInference();
            return;
        }
        if(web==null)createWeb();
        else if(ready)web.evaluateJavascript("window.voiceWarmup()",null);
    }
    boolean busy(){return awaitingPermission||active;}
    boolean captureRequested(){return active;}
    private void diagnostic(String state){
        android.util.Log.i("HaafidhVoice","Voice "+state+" micMs="+micMs+" engineMs="+engineMs+
            " peakFrames="+peakQueued+" capturedBytes="+capturedBytes+" dispatchedBytes="+dispatchedBytes+" ackBytes="+acknowledgedBytes+
            " maxCaptureWriteMs="+maxCaptureWriteMs+" maxEventDeliveryMs="+maxEventDeliveryMs+
            " maxEventHandlingMs="+maxEventHandlingMs+" maxQueuedAudioMs="+maxQueueWaitMs+
            " firstEventMs="+firstEventMs+" lastEventMs="+lastEventMs+
            " drainMs="+(inputEndedMs>0&&endDispatchedMs>0?endDispatchedMs-inputEndedMs:-1)+
            " finishMs="+(endDispatchedMs>0?android.os.SystemClock.elapsedRealtime()-endDispatchedMs:-1));
    }
    boolean paused(){return active&&pauseRequested&&capturePaused;}
    boolean capturePausedOrRequested(){return pauseRequested;}
    /** The official session ACK means record.startStream succeeded. Java owns no PCM in Pure B. */
    boolean microphoneAcknowledged(){return active&&engineStarted&&recordStarted&&capturing&&!pauseRequested;}
    boolean pauseForReview(Runnable callback){
        if(BuildConfig.AL_HEEKMA_ENABLED){
            if(!active||endSent)return false;
            resumeWanted=false;pauseRequested=true;pausedCallback=callback;
            if(capturePaused&&!resumeInFlight){settleNativePause();return true;}
            // Do not open a microphone after the Activity has already left.
            if(!nativeLaunched){capturePaused=true;settleNativePause();return true;}
            nativePump();return true;
        }
        // A lifecycle interruption during model preparation must not cancel the take.
        // When the worker starts it will observe pauseRequested before opening the mic.
        if(!active||endSent||(recordStarted&&(!capturing||recordEnded)))return false;
        if(!pauseRequested)pauseDrained=false;
        resumeWanted=false;
        pauseRequested=true;pausedCallback=callback;
        main.post(pump);
        return true;
    }
    void holdPaused(){resumeWanted=false;}
    boolean resumeAfterReview(){
        if(BuildConfig.AL_HEEKMA_ENABLED){
            if(!paused()||!pauseDrained||closed||endSent||resumeInFlight)return false;
            resumeWanted=true;
            if(!nativeLaunched){pauseRequested=false;capturePaused=false;pauseDrained=false;resumeWanted=false;if(ready)launch();return true;}
            resumeInFlight=true;armBridgeTimeout();inference.resume(generation);return true;
        }
        if(!paused()||!pauseDrained||closed||endSent||recordEnded||!capturing)return false;
        if(inference==null){releaseResume();return true;}
        resumeWanted=true;
        if(!resumeInFlight){
            resumeInFlight=true;
            resumeRequestedAt=android.os.SystemClock.elapsedRealtime();
            armBridgeTimeout();
            inference.resume(generation);
        }
        return true;
    }
    private void releaseResume(){
        pauseDrained=false;pausedCallback=null;
        synchronized(captureGate){pauseRequested=false;captureGate.notifyAll();}
        main.post(pump);
    }

    void start(JSONObject passage,String sessionId,String takeId){
        if(closed||busy())return;
        lastFailureCode="";
        if(!assetsAvailable(activity)){fail("ASSETS");return;}
        try{
            this.passage=BuildConfig.TAJWEEDFORMER_CARRYOVER?new JSONObject(passage.toString())
                .put("v4MatchingStrictness",CarryoverTolerance.read(activity).key):passage;
        }catch(org.json.JSONException invalid){fail("REFERENCE");return;}
        this.sessionId=sessionId;this.takeId=takeId;
        if(activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            awaitingPermission=true;
            activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},PERMISSION);
            return;
        }
        begin();
    }

    void permissionResult(int[] grants){
        if(!awaitingPermission||closed)return;
        awaitingPermission=false;
        // Permission dialog can obscure/pause the Activity. Require a fresh deliberate tap.
        // A grant alone must never start capture after an interruption.
        if(grants.length==0||grants[0]!=PackageManager.PERMISSION_GRANTED)fail("MIC_PERMISSION");
    }

    @SuppressLint("SetJavaScriptEnabled") private void createWeb(){
        final int epoch=++webEpoch;
        web=new WebView(activity);
        WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean onRenderProcessGone(WebView v,android.webkit.RenderProcessGoneDetail detail){
                if(epoch==webEpoch&&v==web){if(active)fail("WEB_RENDERER");else cancel();}
                return true;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
                Uri uri=req.getUrl();String path=uri.getPath();
                if(!"https".equals(uri.getScheme())||!HOST.equals(uri.getHost())
                    ||(uri.getPort()!=-1&&uri.getPort()!=443)||!"GET".equals(req.getMethod())
                    ||path==null||!path.startsWith(PREFIX)||!path.matches("/voice/[A-Za-z0-9_./-]+"))
                    return denied();
                for(String part:path.substring(1).split("/",-1))
                    if(part.isEmpty()||".".equals(part)||"..".equals(part))return denied();
                try{
                    return new WebResourceResponse(mime(path),null,200,"OK",
                        Collections.singletonMap("Cache-Control","no-store"),activity.getAssets().open(path.substring(1)));
                }catch(java.io.IOException missing){return denied();}
            }
        });
        web.addJavascriptInterface(new Bridge(epoch),"HaafidhVoice");
        web.setAlpha(0f);web.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        host.addView(web,0,new FrameLayout.LayoutParams(1,1));
        web.loadUrl("https://"+HOST+PREFIX+"index.html");
    }

    private void createInference(){
        inference=VoiceInference.open(activity,new Bridge(++webEpoch));
        if(ephemeralCorrection)inference.setCorrectiveCapture();
        inference.initialize();
    }

    private static WebResourceResponse denied(){
        return new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",
            Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
    }
    private static String mime(String path){
        if(path.endsWith(".wasm"))return "application/wasm";
        if(path.endsWith(".js")||path.endsWith(".mjs"))return "text/javascript";
        if(path.endsWith(".json"))return "application/json";
        if(path.endsWith(".html"))return "text/html";
        return "application/octet-stream";
    }

    private void begin(){
        if(closed||active)return;
        if(!recordEnded){fail("MIC_DRAIN");return;}
        generation++;active=true;inFlight=false;endSent=false;recordStarted=false;engineStarted=false;captureFailed=false;captureFailureCode="PCM";frames.clear();
        startMs=android.os.SystemClock.elapsedRealtime();engineMs=-1;micMs=-1;peakQueued=0;dispatchedBytes=0;acknowledgedBytes=0;inFlightBytes=0;
        firstEventMs=-1;lastEventMs=-1;inputEndedMs=-1;endDispatchedMs=-1;
        abortCapture=false;capturedBytes=0;maxCaptureWriteMs=0;maxEventDeliveryMs=0;maxEventHandlingMs=0;maxQueueWaitMs=0;
        pauseRequested=false;capturePaused=false;pausedCallback=null;
        pauseDrained=false;resumeInFlight=false;resumeWanted=false;
        final int id=generation;
        if(BuildConfig.AL_HEEKMA_ENABLED){
            nativeLaunched=false;nativePauseInFlight=false;nativeStopWanted=false;
            try{
                if(!ephemeralCorrection){takeStore.reserveFinalization(takeId);takeStore.beginNative(takeId,sessionId);}
                if(inference==null)createInference();
                if(ready)launch();
            }catch(Exception failure){fail("NATIVE_START");return;}
            main.postDelayed(()->{if(current(id)&&!engineStarted&&!pauseRequested&&!endSent)fail("START_TIMEOUT");},95000);
            return;
        }
        // Carryover starts acquisition after the native session acknowledgement.
        // This keeps model preparation out of the PCM transport queue.
        if(!BuildConfig.TAJWEEDFORMER_CARRYOVER)startRecording(id);
        if(!current(id))return;
        try{
            if(BuildConfig.AL_HEEKMA_ENABLED||BuildConfig.TAJWEEDFORMER_ENABLED){if(inference==null)createInference();}
            else if(web==null)createWeb();
            if(ready)launch();
        }
        catch(RuntimeException failure){fail("WEB_INIT");return;}
        main.postDelayed(()->{if(current(id)&&!engineStarted&&!endSent)fail("START_TIMEOUT");},95000);
    }
    private void launch(){
        if(active&&inference!=null){
            if(BuildConfig.AL_HEEKMA_ENABLED){if(nativeLaunched||pauseRequested||nativeStopWanted)return;nativeLaunched=true;}
            inference.start(generation,passage);
        }
        else if(active&&web!=null)web.evaluateJavascript("window.voiceStart("+generation+","+passage.toString()+")",null);
    }

    private boolean current(int id){return active&&!closed&&id==generation;}
    private final class Bridge implements VoiceInference.Callbacks {
        private final int epoch;
        Bridge(int epoch){this.epoch=epoch;}
        @Override public void retired(){
            if(closed||epoch!=webEpoch)return;
            if(active){fail("V4_TRANSPORT");return;}
            inference=null;ready=false;webEpoch++;
        }
        @JavascriptInterface public void ready(){main.post(()->{if(!closed&&epoch==webEpoch){ready=true;if(active)launch();else if(web!=null)web.evaluateJavascript("window.voiceWarmup()",null);}});}
        @JavascriptInterface public void started(int id){main.post(()->{
            if(current(id)&&!endSent&&!engineStarted){engineStarted=true;engineMs=android.os.SystemClock.elapsedRealtime()-startMs;diagnostic("engine-ready");
                if(BuildConfig.AL_HEEKMA_ENABLED){capturing=true;recordStarted=true;recordEnded=false;listener.onStarted();nativePump();}
                else{
                    if(BuildConfig.TAJWEEDFORMER_CARRYOVER)startRecording(id);
                    main.post(pump);
                }
            }
        });}
        @JavascriptInterface public void event(int id,String json){
            final long received=android.os.SystemClock.elapsedRealtime();
            if(json==null||json.length()>256000){main.post(()->{if(current(id))fail("EVENT_SIZE");});return;}
            main.post(()->{if(current(id))try{
                long started=android.os.SystemClock.elapsedRealtime();
                maxEventDeliveryMs=Math.max(maxEventDeliveryMs,started-received);
                lastEventMs=started-startMs;
                if(firstEventMs<0)firstEventMs=lastEventMs;
                listener.onEvent(new JSONObject(json));
                maxEventHandlingMs=Math.max(maxEventHandlingMs,android.os.SystemClock.elapsedRealtime()-started);
            }catch(Exception invalid){fail("EVENT");}});
        }
        @Override public void paused(int id){
            main.post(()->{if(current(id)&&epoch==webEpoch&&nativePauseInFlight){
                clearBridgeTimeout();nativePauseInFlight=false;capturePaused=true;capturing=false;settleNativePause();nativePump();
            }});
        }
        @Override public void resumed(int id){
            main.post(()->{
                if(!current(id)||epoch!=webEpoch||!resumeInFlight)return;
                clearBridgeTimeout();resumeInFlight=false;
                if(BuildConfig.AL_HEEKMA_ENABLED){
                    boolean accepted=resumeWanted&&!nativeStopWanted;
                    resumeWanted=false;capturePaused=false;pauseDrained=false;capturing=true;
                    if(accepted){pauseRequested=false;pausedCallback=null;listener.onStarted();}
                    nativePump();return;
                }
                boolean release=resumeWanted&&OfflineTilawa.this.paused()&&capturing&&!endSent;
                resumeWanted=false;
                android.util.Log.i("HaafidhVoice","Resume ACK accepted="+release+
                    " ms="+(android.os.SystemClock.elapsedRealtime()-resumeRequestedAt));
                if(release)releaseResume();else main.post(pump);
            });
        }
        @JavascriptInterface public void frameDone(int id){main.post(()->{if(current(id)&&inFlight){clearBridgeTimeout();acknowledgedBytes+=inFlightBytes;inFlightBytes=0;inFlight=false;main.post(pump);}});}
        @Override public void renewalDue(int id){
            main.post(()->{
                if(current(id)&&epoch==webEpoch&&!pauseRequested&&activity.hasWindowFocus())
                    android.widget.Toast.makeText(activity,R.string.voice_v4_renewal_due,android.widget.Toast.LENGTH_LONG).show();
            });
        }
        @Override public void finishedWithoutEvaluation(int id){
            main.post(()->{
                if(!current(id)||epoch!=webEpoch||!endSent||!BuildConfig.TAJWEEDFORMER_ENABLED)return;
                clearBridgeTimeout();active=false;inFlight=false;main.removeCallbacks(pump);
                String completedTake=takeId;
                diagnostic("finished-unassessed");
                try{listener.onFinishedWithoutEvaluation();}
                finally{takeStore.releaseFinalization(completedTake);}
            });
        }
        @JavascriptInterface public void finished(int id,String json){
            main.post(()->{if(current(id)&&endSent){
                clearBridgeTimeout();active=false;inFlight=false;main.removeCallbacks(pump);diagnostic("finished");
                String completedTake=takeId;
                if(BuildConfig.AL_HEEKMA_ENABLED){capturing=false;recordEnded=true;takeStore.ended(completedTake);}
                try{listener.onFinished(new JSONArray(json));}catch(Exception invalid){fail("FINAL_RESULT");}
                finally{takeStore.releaseFinalization(completedTake);}
            }});
        }
        @JavascriptInterface public void failed(String message){
            final String code=BuildConfig.AL_HEEKMA_ENABLED||BuildConfig.TAJWEEDFORMER_ENABLED?message:
                message!=null&&message.contains("timeout")?"WORKER_TIMEOUT":"WORKER";
            main.post(()->{if(!closed&&epoch==webEpoch){if(active)fail(code);else{android.util.Log.w("HaafidhVoice","Prewarm failure: "+code);cancel();}}});
        }
    }

    private void startRecording(int id){
        if(BuildConfig.AL_HEEKMA_ENABLED)throw new IllegalStateException("Official session owns capture");
        if(!current(id)||!recordEnded||recordStarted)return;
        if(!MIC_WORKER.compareAndSet(false,true)){fail("MIC_BUSY");return;}
        recordStarted=true;capturing=true;recordEnded=false;
        final String take=takeId,session=sessionId;
        takeStore.reserveFinalization(take);
        recorder=new Thread(()->record(id,session,take),"haafidh-pcm");
        try{recorder.start();}catch(RuntimeException failed){
            recordEnded=true;MIC_WORKER.set(false);fail("MIC_THREAD");return;
        }
        main.post(pump);
    }

    @SuppressLint("MissingPermission") private void record(int id,String session,String take){
        AudioRecord record=null;
        VoicePcmSegments audio=null;
        java.util.List<android.media.audiofx.AudioEffect> effects=new java.util.ArrayList<>(3);
        try{
            captureFailureCode="MIC_INIT";
            int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IllegalStateException("No audio input");
            int bytes=BuildConfig.AL_HEEKMA_ENABLED ? min*2 : RATE*2*80/1000;
            captureFailureCode="PCM_OPEN";
            if(BuildConfig.TAJWEEDFORMER_ENABLED){
                // Store only take metadata; never persist the V4 learner PCM.
                if(!ephemeralCorrection)takeStore.beginNative(take,session);
            }else if(!ephemeralCorrection)audio=takeStore.begin(take,session);
            while(capturing){
                if(pauseRequested){
                    if(record!=null){releaseEffects(effects);releaseRecord(record);record=null;}
                    captureFailureCode="PCM_CHECKPOINT";
                    if(audio!=null)audio.checkpoint();
                    synchronized(captureGate){
                        capturePaused=true;
                        main.post(()->{if(current(id))main.post(pump);});
                        while(capturing&&pauseRequested)captureGate.wait();
                        capturePaused=false;
                    }
                    continue;
                }
                if(record==null&&debugPcm==null){
                    captureFailureCode="MIC_INIT";
                    int source=BuildConfig.AL_HEEKMA_ENABLED ? MediaRecorder.AudioSource.DEFAULT : MediaRecorder.AudioSource.MIC;
                    int buffer=BuildConfig.AL_HEEKMA_ENABLED ? min*4 : Math.max(min,bytes*4);
                    record=new AudioRecord(source,RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,buffer);
                    if(record.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException("Audio unavailable");
                    if(BuildConfig.AL_HEEKMA_ENABLED){
                        configureOfficialCaptureEffects(record.getAudioSessionId(),effects);
                        android.util.Log.i("HaafidhVoice","Native capture pcmBytes="+bytes+" bufferBytes="+buffer+
                            " effectsEnabled="+effects.size());
                    }
                    record.startRecording();
                    if(record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)
                        throw new IllegalStateException("Microphone not recording");
                    if(micMs<0)micMs=android.os.SystemClock.elapsedRealtime()-startMs;
                    main.post(()->{if(current(id))listener.onStarted();});
                }
                byte[] frame=new byte[bytes];
                captureFailureCode="MIC_READ";
                int count;
                try{count=debugPcm==null?record.read(frame,0,frame.length):debugPcm.applyAsInt(frame);}
                catch(RuntimeException interrupted){
                    if(!capturing)break;
                    if(pauseRequested)continue;
                    throw interrupted;
                }
                // Android may interrupt a blocking read while the Activity is being paused.
                // Honour the stop/pause first; never turn that expected interruption into
                // cancellation of the entire take. Retain genuine errors during live capture.
                // A successful blocking read can finish concurrently with Stop or Pause.
                // Keep those last actual samples on Stop; only explicit cancellation discards them.
                if(abortCapture||debugPcm!=null&&count==0)break;
                if(count<=0&&!capturing)break;
                if(count<=0&&pauseRequested)continue;
                if(count==AudioRecord.ERROR_DEAD_OBJECT)captureFailureCode="MIC_DEAD";
                if(count<=0||count%2!=0)throw new IllegalStateException("Audio read failed");
                if(count!=frame.length)frame=java.util.Arrays.copyOf(frame,count);
                long remaining=audio==null?Math.max(0L,VoicePcmSegments.MAX_BYTES-capturedBytes):audio.remainingBytes();
                if(frame.length>remaining)
                    frame=java.util.Arrays.copyOf(frame,(int)remaining);
                if(frame.length>0){
                    // Transport does not wait for a slow storage sync. Audio is still persisted
                    // before the capture worker can announce that the take has drained.
                    captureFailureCode="QUEUE_FULL";
                    boolean accepted=frames.offer(frame);
                    capturedBytes+=frame.length;
                    peakQueued=Math.max(peakQueued,frames.size());
                    main.post(pump);
                    captureFailureCode="PCM_WRITE";
                    long writeStarted=android.os.SystemClock.elapsedRealtime();
                    if(audio!=null)audio.append(frame);
                    maxCaptureWriteMs=Math.max(maxCaptureWriteMs,android.os.SystemClock.elapsedRealtime()-writeStarted);
                    if(!accepted){captureFailureCode="QUEUE_FULL";throw new IllegalStateException("Audio queue overrun");}
                }
                if(audio!=null){if(audio.remainingBytes()==0)break;}
                else if(capturedBytes>=VoicePcmSegments.MAX_BYTES)break;
            }
        }catch(Exception invalid){captureFailed=true;}
        finally{
            capturing=false;capturePaused=false;
            releaseEffects(effects);
            if(record!=null)releaseRecord(record);
            if(audio!=null)try{audio.close();}catch(java.io.IOException failed){if(!captureFailed)captureFailureCode="PCM_CLOSE";captureFailed=true;}
            if(inputEndedMs<0)inputEndedMs=android.os.SystemClock.elapsedRealtime();
            takeStore.ended(take);
            recordEnded=true;
            MIC_WORKER.set(false);
            main.post(()->{if(current(id))main.post(pump);});
        }
    }

    private static void configureOfficialCaptureEffects(int session,
            java.util.List<android.media.audiofx.AudioEffect> effects){
        // Matches record_android 2.3.0 when RecitationSession enables the
        // three platform effects. One AudioRecord still owns all PCM.
        addEffect(effects,android.media.audiofx.AutomaticGainControl.isAvailable(),
            android.media.audiofx.AutomaticGainControl::create,session);
        addEffect(effects,android.media.audiofx.AcousticEchoCanceler.isAvailable(),
            android.media.audiofx.AcousticEchoCanceler::create,session);
        addEffect(effects,android.media.audiofx.NoiseSuppressor.isAvailable(),
            android.media.audiofx.NoiseSuppressor::create,session);
    }
    private static void addEffect(java.util.List<android.media.audiofx.AudioEffect> effects,boolean available,
            java.util.function.IntFunction<android.media.audiofx.AudioEffect> create,int session){
        if(!available)return;
        android.media.audiofx.AudioEffect effect=null;
        try{
            effect=create.apply(session);
            if(effect!=null&&effect.setEnabled(true)==android.media.audiofx.AudioEffect.SUCCESS){
                effects.add(effect);
                effect=null;
            }
        }catch(RuntimeException unavailable){android.util.Log.i("HaafidhVoice","Optional input effect unavailable");}
        finally{if(effect!=null)try{effect.release();}catch(RuntimeException ignored){}}
    }
    private static void releaseEffects(java.util.List<android.media.audiofx.AudioEffect> effects){
        for(android.media.audiofx.AudioEffect effect:effects)
            try{effect.release();}catch(RuntimeException ignored){}
        effects.clear();
    }

    private static void releaseRecord(AudioRecord record){
        try{record.stop();}catch(Exception ignored){}
        try{record.release();}catch(RuntimeException ignored){}
    }

    private void settleNativePause(){
        pauseDrained=true;Runnable callback=pausedCallback;pausedCallback=null;
        if(callback!=null)callback.run();
    }
    private void nativePump(){
        if(!active||closed||endSent||!engineStarted||nativePauseInFlight||resumeInFlight)return;
        if(nativeStopWanted){endSent=true;armBridgeTimeout();inference.end(generation);return;}
        if(pauseRequested&&!capturePaused){nativePauseInFlight=true;armBridgeTimeout();inference.pause(generation);}
    }

    private void pump(){
        main.removeCallbacks(pump);
        if(BuildConfig.AL_HEEKMA_ENABLED){nativePump();return;}
        // Before the worker acknowledges start, recordEnded describes the previous take.
        // Never send voiceEnd for a new take that has not started its PCM worker.
        if(!active||closed||endSent||!recordStarted)return;
        // A native capture failure must surface even before WebView/model readiness.
        if(captureFailed){fail(captureFailureCode);return;}
        if((web==null&&inference==null)||!engineStarted)return;
        if(inFlight||resumeInFlight)return;
        byte[] frame=frames.poll();
        if(frame!=null){
            // Estimate buffered audio duration using this capture's frame size.
            maxQueueWaitMs=Math.max(maxQueueWaitMs,frames.size()*(long)frame.length/(RATE*2/1000));
            inFlightBytes=frame.length;dispatchedBytes+=frame.length;
            inFlight=true;armBridgeTimeout();
            if(inference!=null)inference.frame(generation,frame);
            else web.evaluateJavascript("window.voiceFrame("+generation+","+JSONObject.quote(Base64.encodeToString(frame,Base64.NO_WRAP))+","+RATE+")",null);
        }else if(recordEnded&&!capturing){
            if(dispatchedBytes!=capturedBytes||acknowledgedBytes!=capturedBytes){fail("PCM_INTEGRITY");return;}
            endSent=true;endDispatchedMs=android.os.SystemClock.elapsedRealtime();armBridgeTimeout();
            if(inference!=null)inference.end(generation);
            else web.evaluateJavascript("window.voiceEnd("+generation+")",null);
        }else if(capturePaused&&pauseRequested){
            // All preceding PCM frames have been consumed and the microphone is released.
            pauseDrained=true;
            Runnable callback=pausedCallback;pausedCallback=null;
            if(callback!=null)callback.run();
        }
        // PCM arrival, pause, end and bridge acknowledgements wake the pump.
    }

    /** End/drain the actual capture; never restart the microphone automatically. */
    void stop(){
        awaitingPermission=false;resumeWanted=false;
        if(BuildConfig.AL_HEEKMA_ENABLED){
            if(!active)return;
            nativeStopWanted=true;pausedCallback=null;
            if(!nativeLaunched){cancel();return;}
            nativePump();return;
        }
        if(active&&capturing)inputEndedMs=android.os.SystemClock.elapsedRealtime();
        synchronized(captureGate){capturing=false;pauseRequested=false;captureGate.notifyAll();}
        pausedCallback=null;
        if(active&&recordEnded&&!endSent){
            // During model preparation no PCM has been accepted. Cancel rather than start later.
            if(!recordStarted){cancel();return;}
            main.post(pump);
        }
    }

    void cancel(){
        awaitingPermission=false;abortCapture=true;active=false;generation++;webEpoch++;
        if(takeId!=null){takeStore.releaseFinalization(takeId);if(BuildConfig.AL_HEEKMA_ENABLED)takeStore.ended(takeId);}
        if(BuildConfig.AL_HEEKMA_ENABLED){recordEnded=true;nativeLaunched=false;nativePauseInFlight=false;nativeStopWanted=false;capturePaused=false;}
        synchronized(captureGate){capturing=false;pauseRequested=false;captureGate.notifyAll();}
        pausedCallback=null;
        frames.clear();main.removeCallbacks(pump);clearBridgeTimeout();
        if(inference!=null){inference.close();inference=null;}
        if(web!=null){web.removeJavascriptInterface("HaafidhVoice");host.removeView(web);web.destroy();web=null;}
        ready=false;engineStarted=false;inFlight=false;endSent=false;inFlightBytes=0;
        pauseDrained=false;resumeInFlight=false;resumeWanted=false;
    }

    private void fail(String code){
        lastFailureCode=code;
        // Stable local diagnostic only: never log PCM, words or raw worker exceptions.
        android.util.Log.w("HaafidhVoice","Capture failure: "+code);
        diagnostic("failure-"+code);
        cancel();listener.onFailure();
    }
    void close(){cancel();closed=true;}
}
