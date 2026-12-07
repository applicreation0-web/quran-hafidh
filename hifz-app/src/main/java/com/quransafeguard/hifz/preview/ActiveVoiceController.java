package com.quransafeguard.hifz.preview;

import android.app.Activity;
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
        void displayChanged(int nextPage);
        void reportAvailable(List<Event> reports);
        void failure();
    }
    private final OfflineTilawa runtime;
    private final RecitationJournalStore journal;
    private final VoiceTakeStore takeStore;
    private String takeId;
    private final Host host;
    private ActiveVoicePassage passage;
    private VoiceTrackerProjection tracker;
    private TilawaEvidenceAdapter adapter;
    private final Map<String,JSONObject> checker=new LinkedHashMap<>();
    private boolean tracking;
    private int lastFollowPage;

    ActiveVoiceController(Activity activity,FrameLayout viewHost,Host host){
        this.host=host;
        journal=new RecitationJournalStore(activity);
        takeStore=new VoiceTakeStore(activity);
        runtime=new OfflineTilawa(activity,viewHost,this);
    }

    boolean busy(){return runtime.busy();}
    boolean tracking(){return tracking;}
    void start(ActiveVoicePassage passage,Collection<Word> preVisible,String sessionId){
        if(busy())return;
        this.passage=passage;
        tracker=new VoiceTrackerProjection(passage.scope);
        checker.clear();
        lastFollowPage=passage.scope.words().get(0).page;
        takeId=UUID.randomUUID().toString();
        adapter=new TilawaEvidenceAdapter(sessionId,takeId,"ACTIVE_REVIEW",Instant.now(),
            passage.scope.words(),preVisible);
        runtime.start(passage.request,sessionId,takeId);
        host.recordingChanged(runtime.busy());
    }
    void permissionResult(int[] grants){runtime.permissionResult(grants);host.recordingChanged(runtime.busy());}
    void stop(){runtime.stop();if(!runtime.busy()){tracking=false;host.recordingChanged(false);}}
    void close(){runtime.close();tracking=false;}
    void cancel(){runtime.cancel();tracking=false;host.recordingChanged(false);}
    JSONArray visibleBoxes(int page){
        return tracking&&tracker!=null?passage.scope.visibleBoxes(page,tracker.visible()):new JSONArray();
    }
    @Override public void onStarted(){tracking=true;host.recordingChanged(true);}
    @Override public void onEvent(JSONObject event){
        if(!tracking)return;
        if("checker".equals(event.optString("type"))){
            String id=event.optString("id","");
            if(!id.isEmpty())checker.put(id+":"+event.optInt("occurrence",1),event);
        }
        if(!"position".equals(event.optString("type")))return;
        Set<Word> before=tracker.visible();
        Word at=tracker.accept(event);
        int next=at!=null&&at.page>lastFollowPage?at.page:0;
        if(next>0)lastFollowPage=next;
        if(next>0||!before.equals(tracker.visible()))host.displayChanged(next);
    }
    @Override public void onFinished(JSONArray mistakes){
        tracking=false;host.recordingChanged(false);
        try{
            JSONArray observed=new JSONArray();for(JSONObject e:checker.values())observed.put(e);
            List<Event> reports=adapter.finalReports(mistakes,observed);
            if(!reports.isEmpty()&&!journal.append(reports))throw new IllegalStateException("Journal write");
            takeStore.evaluated(takeId,reports);
            host.reportAvailable(reports);
        }catch(Exception invalid){host.failure();}
    }
    @Override public void onFailure(){tracking=false;host.recordingChanged(false);host.failure();}
}
