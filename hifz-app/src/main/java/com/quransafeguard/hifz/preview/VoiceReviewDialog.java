package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.media.MediaPlayer;
import android.widget.Toast;
import com.quransafeguard.hifz.core.VerseRef;
import java.time.Instant;
import java.util.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;

/** Optional final report: user decisions only. No score and no inferred pronunciation. */
final class VoiceReviewDialog {
    private final Activity activity;
    private final RecitationJournalStore journal;
    private MediaPlayer player;

    VoiceReviewDialog(Activity activity){
        this.activity=activity;this.journal=new RecitationJournalStore(activity);
    }
    void closeAudio(){if(player!=null){player.release();player=null;}}
    void show(List<Event> reports){
        if(activity.isFinishing()||activity.isDestroyed())return;
        closeAudio();
        Snapshot snapshot=journal.snapshot(Instant.now());
        String[] labels=new String[reports.size()];
        for(int i=0;i<labels.length;i++){
            Event r=reports.get(i);
            labels[i]=label(r)+" · "+verdict(snapshot.verdicts.get(r.id));
        }
        AlertDialog.Builder d=new AlertDialog.Builder(activity).setTitle(R.string.voice_report)
            .setNegativeButton(R.string.ui_close,null);
        if(labels.length==0)d.setMessage(R.string.voice_no_reports);
        else d.setItems(labels,(dialog,i)->details(reports,reports.get(i)));
        d.show();
    }
    private void details(List<Event> reports,Event r){
        closeAudio();
        String[] options={activity.getString(R.string.voice_retain),activity.getString(R.string.voice_reject),
            activity.getString(R.string.voice_open_page),activity.getString(R.string.voice_husary)};
        new AlertDialog.Builder(activity).setTitle(label(r)).setItems(options,(d,i)->{
            if(i==0||i==1){
                new AlertDialog.Builder(activity).setTitle(options[i]).setMessage(label(r))
                    .setPositiveButton(android.R.string.ok,(a,b)->{
                        try{
                            Event decision=Event.decision(UUID.randomUUID().toString(),r.session,r.mode,Instant.now(),r.id,
                                i==0?Verdict.RETAINED:Verdict.REJECTED);
                            if(!journal.append(Collections.singletonList(decision)))throw new IllegalStateException("Save failed");
                            show(reports);
                        }catch(RuntimeException failed){error();}
                    }).setNegativeButton(android.R.string.cancel,null).show();
            }else if(i==2){
                activity.startActivity(new Intent(activity,StudyReaderActivity.class)
                    .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,r.word.page)
                    .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE,r.word.surah+":"+r.word.ayah));
            }else playVerse(r);
        }).setNegativeButton(R.string.ui_close,null).show();
    }
    private void playVerse(Event r){
        try{
            HifzAudioPack pack=new HifzAudioPack(activity);
            VerseRef verse=new VerseRef(r.word.surah,r.word.ayah);
            if(!pack.hasVerse(verse)){error();return;}
            player=new MediaPlayer();
            pack.setDataSource(player,verse);
            player.setOnPreparedListener(MediaPlayer::start);
            player.setOnCompletionListener(p->closeAudio());
            player.setOnErrorListener((p,w,e)->{closeAudio();error();return true;});
            player.prepareAsync();
        }catch(Exception failure){closeAudio();error();}
    }
    private void error(){Toast.makeText(activity,R.string.voice_error,Toast.LENGTH_SHORT).show();}
    private String label(Event r){
        int category=r.category==Category.OMITTED_WORD?R.string.voice_omitted:
            r.category==Category.ADDED_WORD?R.string.voice_added:
            r.category==Category.SKIPPED_PASSAGE?R.string.voice_skipped:R.string.voice_wrong;
        return activity.getString(category)+" · "+activity.getString(R.string.voice_word_reference,
            r.word.page,r.word.surah,r.word.ayah,r.word.index);
    }
    private String verdict(Verdict v){
        return activity.getString(v==Verdict.RETAINED?R.string.voice_retained:
            v==Verdict.REJECTED?R.string.voice_rejected:v==Verdict.UNCERTAIN?R.string.voice_uncertain:R.string.voice_unverified);
    }
}
