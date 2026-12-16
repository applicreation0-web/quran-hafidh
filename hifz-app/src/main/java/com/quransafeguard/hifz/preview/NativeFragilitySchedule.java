package com.quransafeguard.hifz.preview;

import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Two additional validated masked page recalls in distinct subsequent active sessions.
 * The existing Fragilites queue renders these pages; neither a timer nor a visit consumes
 * a recall. A neutral verification is not a fault and cannot enter this schedule. */
final class NativeFragilitySchedule {
    static final String KEY="nativeFragilityScheduleV1";
    static final class Entry {
        final long origin,last;
        final int remaining;
        Entry(long origin,long last,int remaining){
            if(last<origin||remaining<1||remaining>2)throw new IllegalArgumentException("Invalid voice fragility");
            this.origin=origin;this.last=last;this.remaining=remaining;
        }
    }
    static long sessionOrder(String session){
        String[] parts=session.split("\\|",-1);
        if(parts.length!=3||!"active".equals(parts[0]))throw new IllegalArgumentException("Not an active session");
        return LocalDate.parse(parts[1]).toEpochDay()*2+ActiveReviewSlots.Slot.valueOf(parts[2]).ordinal();
    }
    static long latestReceipt(SharedPreferences prefs){
        long latest=Long.MIN_VALUE;
        for(DashboardLedger.Record r:new ActiveReviewSlots(prefs).receipts()){
            ActiveReviewSlots.Slot slot=ActiveReviewSlots.Slot.fromMode(r.type);
            if(slot!=null)latest=Math.max(latest,r.date.toEpochDay()*2+slot.ordinal());
        }
        return latest;
    }
    static Map<Integer,Entry> decode(String raw){
        try{
            Map<Integer,Entry> result=new TreeMap<>();
            JSONArray rows=new JSONArray(raw);
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);
                int page=row.getInt("page");
                if(page<1||page>604||result.containsKey(page))throw new IllegalArgumentException("Invalid scheduled page");
                result.put(page,new Entry(row.getLong("origin"),row.getLong("last"),row.getInt("remaining")));
            }
            return result;
        }catch(Exception invalid){throw new IllegalArgumentException("Invalid voice fragility schedule",invalid);}
    }
    static String encode(Map<Integer,Entry> entries){
        try{
            JSONArray rows=new JSONArray();
            for(Map.Entry<Integer,Entry> row:entries.entrySet()){
                Entry e=row.getValue();
                rows.put(new JSONObject().put("page",row.getKey()).put("origin",e.origin)
                    .put("last",e.last).put("remaining",e.remaining));
            }
            return rows.toString();
        }catch(Exception invalid){throw new IllegalStateException(invalid);}
    }
    static boolean schedule(Map<Integer,Entry> entries,Event e){
        return schedule(entries,e,Long.MIN_VALUE);
    }
    static boolean schedule(Map<Integer,Entry> entries,Event e,long lastActiveReceipt){
        if(VoiceCorrectionLevel.diagnosticFor(e)==null)return false;
        long source;
        if("ACTIVE_REVIEW".equals(e.mode))source=sessionOrder(e.session);
        else if(CARRYOVER_ENGINE.equals(e.engine)&&"READING".equals(e.mode)
                &&e.session.startsWith("reading|"))source=lastActiveReceipt;
        else return false;
        Entry old=entries.get(e.word.page);
        if(old!=null&&old.origin>=source)return false;
        entries.put(e.word.page,new Entry(source,source,2));
        return true;
    }
    static boolean recall(Map<Integer,Entry> entries,int page,long session){
        Entry e=entries.get(page);
        if(e==null||session<=e.last)return false;
        if(e.remaining==1)entries.remove(page);
        else entries.put(page,new Entry(e.origin,session,e.remaining-1));
        return true;
    }
    static void stageFaults(SharedPreferences prefs,SharedPreferences.Editor editor,Collection<Event> confirmed){
        if(confirmed.isEmpty())return;
        Map<Integer,Entry> entries=decode(prefs.getString(KEY,"[]"));
        boolean changed=false;
        long lastActiveReceipt=latestReceipt(prefs);
        for(Event e:confirmed)changed|=schedule(entries,e,lastActiveReceipt);
        if(changed)editor.putString(KEY,encode(entries));
    }
    static void stageRecall(SharedPreferences prefs,SharedPreferences.Editor editor,int page){
        Map<Integer,Entry> entries=decode(prefs.getString(KEY,"[]"));
        if(!entries.containsKey(page))return;
        if(recall(entries,page,latestReceipt(prefs)))editor.putString(KEY,encode(entries));
    }
    static List<Integer> duePages(SharedPreferences prefs){
        Map<Integer,Entry> entries=decode(prefs.getString(KEY,"[]"));
        List<Integer> pages=new ArrayList<>();
        if(entries.isEmpty())return pages;
        long session=latestReceipt(prefs);
        for(Map.Entry<Integer,Entry> row:entries.entrySet())
            if(session>row.getValue().last)pages.add(row.getKey());
        return pages;
    }
    private NativeFragilitySchedule(){}
}
