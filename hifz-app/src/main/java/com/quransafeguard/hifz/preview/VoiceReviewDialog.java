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
    private final VoiceTakeStore takes;
    private MediaPlayer player;
    private AlertDialog playbackDialog;
    private int playbackGeneration;
    private String sessionId;
    private boolean decisionsAllowed;
    private Runnable onDecision=()->{};
    private boolean playbackReady;
    private List<Event> correctionReturnReports;
    private int correctionReturnPage;
    private int preferredReportPage;

    VoiceReviewDialog(Activity activity){
        this.activity=activity;this.journal=new RecitationJournalStore(activity);
        this.takes=new VoiceTakeStore(activity);
    }
    void closeAudio(){
        playbackGeneration++;playbackReady=false;
        releasePlayer();
        AlertDialog dialog=playbackDialog;playbackDialog=null;
        if(dialog!=null)dialog.dismiss();
    }
    private void releasePlayer(){MediaPlayer current=player;player=null;HifzAudioDialog.releaseLocalPlayer(current);}

    void show(List<Event> reports,String session){
        show(reports,session,true);
    }
    void show(List<Event> reports,String session,boolean allowDecisions){
        onDecision=()->{};
        sessionId=session;
        preferredReportPage=0;
        decisionsAllowed=allowDecisions;
        show(reports);
    }
    void showSignal(Event report,Runnable changed){
        onDecision=changed==null?()->{}:changed;
        sessionId=report.session;decisionsAllowed=true;
        Verdict verdict=journal.snapshot(Instant.now()).verdicts.get(report.id);
        if(verdict==Verdict.SIGNALLED||verdict==Verdict.UNCERTAIN)
            details(Collections.singletonList(report),report);
        else onDecision.run();
    }
    private void show(List<Event> reports){
        if(activity.isFinishing()||activity.isDestroyed())return;
        closeAudio();
        Snapshot snapshot=journal.snapshot(Instant.now());
        if(!BuildConfig.PHONETIC_ENABLED&&!reports.isEmpty()&&reports.stream().allMatch(e->e.sessionOnly)){
            showTilawaPage(reports,snapshot,preferredReportPage);
            return;
        }
        List<Event> ordered=new ArrayList<>(reports);
        ordered.sort(Comparator.comparingInt((Event r)->r.word.page)
            .thenComparingInt(r->r.word.surah).thenComparingInt(r->r.word.ayah).thenComparingInt(r->r.word.index)
            .thenComparing(r->r.at));
        String[] labels=new String[ordered.size()];
        for(int i=0;i<labels.length;i++){
            Event r=ordered.get(i);
            labels[i]=label(r)+" · "+verdict(snapshot.verdicts.get(r.id));
        }
        AlertDialog.Builder d=new AlertDialog.Builder(activity).setTitle(R.string.voice_report)
            .setNegativeButton(R.string.ui_close,null);
        List<VoiceTakeStore.Take> recordings=sessionId==null?Collections.emptyList():takes.forSession(sessionId);
        // Only a fully evaluated session inventory may display the no-error summary.
        // A partial or unevaluated take is still playable, but is not a success.
        boolean evaluated=!recordings.isEmpty();
        for(VoiceTakeStore.Take t:recordings)
            if(!t.evaluated||!t.complete||t.observedPages.isEmpty())evaluated=false;
        // Offer the newest closed, eligible take from THIS session, without
        // waiting for the pedagogical timer or browsing old recordings.
        // A live capture is not eligible; partial diagnostics remain explicit.
        VoiceTakeStore.Take latest=recordings.isEmpty()?null:recordings.get(0);
        final String phoneticTake=BuildConfig.PHONETIC_ENABLED&&latest!=null
            &&takes.phoneticReference(latest.id)!=null?latest.id:null;
        if(labels.length==0)d.setMessage(evaluated?R.string.voice_no_reports:R.string.voice_no_final_report);
        else if(phoneticTake==null)d.setItems(labels,(dialog,i)->details(ordered,ordered.get(i)));
        else{
            String[] actions=Arrays.copyOf(labels,labels.length+1);
            actions[labels.length]=activity.getString(R.string.phonetic_review_title);
            d.setItems(actions,(dialog,i)->{
                if(i==ordered.size())openPhoneticReview(phoneticTake);
                else details(ordered,ordered.get(i));
            });
        }
        List<Event> eligible=new ArrayList<>();
        for(Event report:ordered)
            if(!report.sessionOnly&&snapshot.verdicts.get(report.id)==Verdict.SIGNALLED)eligible.add(report);
        if(decisionsAllowed&&!eligible.isEmpty())
            d.setPositiveButton(R.string.voice_retain_selected,(dialog,which)->retainSelected(reports,eligible));
        else if(labels.length==0&&phoneticTake!=null)
            d.setPositiveButton(R.string.phonetic_review_title,(dialog,which)->openPhoneticReview(phoneticTake));
        if(takes.hasAnyRecording())
            d.setNeutralButton(R.string.voice_own_recordings,(dialog,which)->chooseRecording(reports,null));
        d.show();
    }
    /** Read one observed page at a time; confirmed and uncertain evidence remain separate. */
    static Map<Integer,List<Event>> tilawaPages(List<Event> reports,Snapshot snapshot){
        Map<Integer,List<Event>> pages=new TreeMap<>();
        Set<String> seen=new HashSet<>();
        for(Event r:reports)
            if(r.sessionOnly&&seen.add(r.id)&&snapshot.verdicts.containsKey(r.id))
                pages.computeIfAbsent(r.word.page,k->new ArrayList<>()).add(r);
        for(List<Event> rows:pages.values())rows.sort(Comparator
            .comparingInt((Event e)->reviewPriority(snapshot.verdicts.get(e.id)))
            .thenComparingInt(e->e.word.surah).thenComparingInt(e->e.word.ayah)
            .thenComparingInt(e->e.word.index).thenComparing(e->e.at));
        return pages;
    }
    private static int reviewPriority(Verdict v){
        return v==Verdict.SIGNALLED?0:v==Verdict.UNCERTAIN?1:2;
    }
    private String pageTitle(int page){
        return activity.getString(R.string.home_fragility_page,page);
    }
    private void showTilawaPage(List<Event> reports,Snapshot snapshot,int preferred){
        Map<Integer,List<Event>> pages=tilawaPages(reports,snapshot);
        if(pages.isEmpty())return;
        int page=pages.containsKey(preferred)?preferred:0;
        if(page==0){
            for(Map.Entry<Integer,List<Event>> entry:pages.entrySet())
                if(entry.getValue().stream().anyMatch(e->reviewPriority(snapshot.verdicts.get(e.id))<2))
                    page=entry.getKey();
            if(page==0)page=Collections.max(pages.keySet());
        }
        preferredReportPage=page;
        List<Event> rows=pages.get(page);
        String[] labels=new String[rows.size()];
        for(int i=0;i<rows.size();i++){
            Event e=rows.get(i);labels[i]=label(e)+" · "+verdict(snapshot.verdicts.get(e.id));
        }
        AlertDialog.Builder d=new AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.voice_report)+" · "+pageTitle(page))
            .setItems(labels,(dialog,i)->details(reports,rows.get(i)))
            .setNegativeButton(R.string.ui_close,null);
        if(pages.size()>1)d.setNeutralButton(R.string.voice_other_page,(dialog,w)->{
            List<Integer> numbers=new ArrayList<>(pages.keySet());
            String[] titles=new String[numbers.size()];
            for(int i=0;i<titles.length;i++){
                int p=numbers.get(i);
                long pending=pages.get(p).stream().filter(e->reviewPriority(snapshot.verdicts.get(e.id))<2).count();
                titles[i]=pageTitle(p)+" · "+pending+" / "+pages.get(p).size();
            }
            new AlertDialog.Builder(activity).setTitle(R.string.voice_other_page)
                .setItems(titles,(a,i)->showTilawaPage(reports,journal.snapshot(Instant.now()),numbers.get(i)))
                .setNegativeButton(R.string.ui_close,null).show();
        });
        if(takes.hasAnyRecording())d.setPositiveButton(R.string.voice_own_recordings,
            (dialog,w)->chooseRecording(reports,null));
        d.show();
    }

    /** Return only to the original session and page; a decision never advances a cursor. */
    void resumeAfterCorrection(String expectedSession){
        List<Event> reports=correctionReturnReports;
        if(reports==null)return;
        correctionReturnReports=null;
        if(!Objects.equals(sessionId,expectedSession)||activity.isFinishing()||activity.isDestroyed())return;
        preferredReportPage=correctionReturnPage;
        show(reports);
    }

    /** No preselection and no implicit retention of uncertain signals. */
    private void retainSelected(List<Event> reports,List<Event> eligible){
        if(!decisionsAllowed)return;
        String[] labels=new String[eligible.size()];
        for(int i=0;i<labels.length;i++)labels[i]=label(eligible.get(i));
        Set<String> selected=new LinkedHashSet<>();
        AlertDialog dialog=new AlertDialog.Builder(activity)
            .setTitle(R.string.voice_retain_selected)
            .setMultiChoiceItems(labels,null,(d,i,checked)->{
                String id=eligible.get(i).id;
                if(checked)selected.add(id);else selected.remove(id);
                ((AlertDialog)d).getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!selected.isEmpty());
            })
            .setPositiveButton(R.string.voice_retain_selected,(d,w)->{
                if(!decisionsAllowed||selected.isEmpty())return;
                try{
                    Event first=eligible.get(0);
                    if(!journal.retainExamined(selected,first.session,first.mode,Instant.now()))
                        throw new IllegalStateException("Save failed");
                    show(reports);
                }catch(RuntimeException failed){error();}
            }).setNegativeButton(R.string.voice_cancel,null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false));
        dialog.show();
    }

    /** Open the latest page containing actual signals, preferring the current
     * observed page when it has a signal. Never select a non-observed page
     * ahead of real evidence merely because it is currently displayed. */
    static int initialInterimPage(List<Event> reports,Set<Integer> observedPages,int preferred){
        TreeSet<Integer> signals=new TreeSet<>();
        for(Event report:reports)if(observedPages.contains(report.word.page))signals.add(report.word.page);
        if(signals.contains(preferred))return preferred;
        if(!signals.isEmpty())return signals.last();
        if(observedPages.contains(preferred)||observedPages.isEmpty())return preferred;
        return Collections.max(observedPages);
    }

    /** Read-only snapshot during a paused take. No retain/reject actions before finalization. */
    void showInterim(List<Event> reports,Set<Integer> observedPages,int page,Runnable resume,Runnable finish){
        if(activity.isFinishing()||activity.isDestroyed())return;
        List<Event> rows=new ArrayList<>();
        for(Event e:reports)if(e.word.page==page)rows.add(e);
        StringBuilder message=new StringBuilder(activity.getString(R.string.voice_interim_note));
        if(rows.isEmpty())message.append("\n\n").append(activity.getString(R.string.voice_interim_empty));
        for(Event r:rows)message.append("\n\n").append(label(r)).append(" · ").append(verdict(r.verdict));
        AlertDialog.Builder dialog=new AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.voice_interim_page,page))
            .setMessage(message.toString())
            .setPositiveButton(R.string.voice_resume,(d,w)->resume.run())
            .setNegativeButton(R.string.voice_finish,(d,w)->finish.run());
        if(observedPages.size()>1)dialog.setNeutralButton(R.string.voice_other_page,(d,w)->{
            List<Integer> pages=new ArrayList<>(new TreeSet<>(observedPages));
            String[] labels=new String[pages.size()];
            for(int i=0;i<labels.length;i++)labels[i]=activity.getString(R.string.voice_interim_page,pages.get(i));
            new AlertDialog.Builder(activity).setTitle(R.string.voice_other_page)
                .setItems(labels,(a,i)->showInterim(reports,observedPages,pages.get(i),resume,finish))
                .setNegativeButton(R.string.ui_close,null).show();
        });
        dialog.show();
    }

    private void details(List<Event> reports,Event r){
        closeAudio();
        String[] options={activity.getString(R.string.voice_retain),activity.getString(R.string.voice_reject),
            activity.getString(R.string.voice_open_page),activity.getString(R.string.voice_husary),
            activity.getString(R.string.voice_own_recordings)};
        Verdict current=journal.snapshot(Instant.now()).verdicts.get(r.id);
        final boolean canDecide=decisionsAllowed&&(!r.sessionOnly||reviewPriority(current)<2);
        String[] visible=canDecide?options:Arrays.copyOfRange(options,2,options.length);
        new AlertDialog.Builder(activity).setTitle(label(r)).setItems(visible,(d,selected)->{
            final int i=canDecide?selected:selected+2;
            if(i==0||i==1){
                if(!canDecide||!decisionsAllowed)return;
                if(i==0&&r.sessionOnly){openCorrection(reports,r);return;}
                new AlertDialog.Builder(activity).setTitle(options[i]).setMessage(label(r))
                    .setPositiveButton(R.string.joker_confirm,(a,b)->{
                        if(!decisionsAllowed)return;
                        try{
                            Event decision=Event.decision(UUID.randomUUID().toString(),r.session,r.mode,Instant.now(),r.id,
                                i==0?Verdict.RETAINED:Verdict.REJECTED);
                            if(!journal.append(Collections.singletonList(decision)))throw new IllegalStateException("Save failed");
                            onDecision.run();show(reports);
                        }catch(RuntimeException failed){error();}
                    }).setNegativeButton(R.string.voice_cancel,null).show();
            }else if(i==2){
                Intent inspect=new Intent(activity,StudyReaderActivity.class)
                    .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,r.word.page)
                    .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE,r.word.surah+":"+r.word.ayah);
                // An added word has no expected glyph, and a skipped passage is not
                // represented as a one-word mistake. Those use verse context only.
                if(r.category==Category.WRONG_WORD||r.category==Category.OMITTED_WORD){
                    inspect.putExtra(StudyReaderActivity.EXTRA_VOICE_WORD,
                        r.word.page+":"+r.word.surah+":"+r.word.ayah+":"+r.word.index);
                    inspect.putExtra(StudyReaderActivity.EXTRA_VOICE_UNCERTAIN,
                        journal.snapshot(Instant.now()).verdicts.get(r.id)==Verdict.UNCERTAIN);
                }
                activity.startActivity(inspect);
            }else if(i==3)playVerse(r);
            else chooseRecording(reports,r.id);
        }).setNegativeButton(R.string.ui_close,null).show();
    }
    private void openCorrection(List<Event> reports,Event r){
        correctionReturnReports=new ArrayList<>(reports);correctionReturnPage=r.word.page;
        Intent inspect=new Intent(activity,StudyReaderActivity.class)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,r.word.page)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE,r.word.surah+":"+r.word.ayah)
            .putExtra(StudyReaderActivity.EXTRA_TILAWA_CORRECTION,r.id);
        if(r.category==Category.WRONG_WORD||r.category==Category.OMITTED_WORD){
            inspect.putExtra(StudyReaderActivity.EXTRA_VOICE_WORD,
                r.word.page+":"+r.word.surah+":"+r.word.ayah+":"+r.word.index);
            inspect.putExtra(StudyReaderActivity.EXTRA_VOICE_UNCERTAIN,
                journal.snapshot(Instant.now()).verdicts.get(r.id)==Verdict.UNCERTAIN);
        }
        activity.startActivity(inspect);
    }

    private void chooseRecording(List<Event> reports,String reportId){
        closeAudio();
        List<VoiceTakeStore.Take> rows=new ArrayList<>();
        // General inventory includes earlier local takes; a specific signal remains session-bound.
        for(VoiceTakeStore.Take t:takes.forSession(reportId==null?null:sessionId))
            if(reportId==null||t.reports.contains(reportId)||reportId.startsWith("phonetic:"+t.id+":"))rows.add(t);
        AlertDialog.Builder dialog=new AlertDialog.Builder(activity)
            .setTitle(R.string.voice_own_recordings).setNegativeButton(R.string.ui_close,null);
        if(rows.isEmpty())dialog.setMessage(R.string.voice_recording_missing);
        else{
            String[] labels=new String[rows.size()];
            for(int i=0;i<rows.size();i++){
                VoiceTakeStore.Take t=rows.get(i);
                String date=java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(t.started));
                String pages=t.observedPages.isEmpty()?"":(" · "+android.text.TextUtils.join(", ",t.observedPages));
                int status=!t.evaluated||t.observedPages.isEmpty()?R.string.voice_recording_unevaluated
                    :t.complete?R.string.voice_recording_evaluated:R.string.voice_recording_partial;
                VoicePauseCheckpoint saved=takes.pauseCheckpoint(t.id);
                if(saved!=null&&saved.last!=null&&saved.matchesGeometry(WordGeometryRepository.shared(activity))){
                    Word w=saved.last;
                    pages=" · "+activity.getString(R.string.voice_word_reference,w.page,w.surah,w.ayah,w.index);
                }
                labels[i]=date+pages+" · "+activity.getString(status);
            }
            dialog.setItems(labels,(d,i)->recordingActions(reports,reportId,rows.get(i)));
        }
        dialog.show();
    }

    private void recordingActions(List<Event> reports,String reportId,VoiceTakeStore.Take take){
        List<String> options=new ArrayList<>();
        options.add(activity.getString(R.string.voice_play_recording));
        options.add(activity.getString(R.string.voice_delete_recording));
        final boolean phonetic=BuildConfig.PHONETIC_ENABLED&&takes.phoneticReference(take.id)!=null;
        if(phonetic)options.add(activity.getString(R.string.phonetic_review_title));
        final VoicePauseCheckpoint saved=takes.pauseCheckpoint(take.id);
        final boolean recoverable=saved!=null&&saved.last!=null&&saved.matchesGeometry(WordGeometryRepository.shared(activity));
        final int recoveryIndex=options.size();
        if(recoverable)options.add(activity.getString(R.string.voice_open_page));
        new AlertDialog.Builder(activity).setTitle(R.string.voice_own_recordings).setItems(options.toArray(new String[0]),(d,i)->{
            if(i==0)playTake(take);
            else if(phonetic&&i==2)openPhoneticReview(take.id);
            else if(recoverable&&i==recoveryIndex){
                // Deliberate read-only recovery at the last proven word, not a fabricated native state.
                closeAudio();
                RecitationJournal.Word w=saved.last;
                Intent inspect=new Intent(activity,StudyReaderActivity.class)
                    .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,w.page)
                    .putExtra(StudyReaderActivity.EXTRA_JUMP_VERSE,w.surah+":"+w.ayah)
                    .putExtra(StudyReaderActivity.EXTRA_VOICE_WORD,w.page+":"+w.surah+":"+w.ayah+":"+w.index);
                activity.startActivity(inspect);
            }
            else new AlertDialog.Builder(activity).setTitle(R.string.voice_delete_recording)
                .setMessage(R.string.voice_delete_recording_confirm)
                .setPositiveButton(R.string.joker_confirm,(a,b)->{
                    if(!takes.delete(take.id))error();
                    chooseRecording(reports,reportId);
                }).setNegativeButton(R.string.voice_cancel,null).show();
        }).setNegativeButton(R.string.ui_close,null).show();
    }

    /** Automatic only after a complete, sealed, single physical page.
     * Do not infer a page cut, auto-open a partial take, or steal focus.
     */
    void openAutomaticPageReview(String takeId,int page){
        if(!BuildConfig.PHONETIC_ENABLED||takeId==null||activity.isFinishing()
                ||activity.isDestroyed()||!activity.hasWindowFocus())return;
        PhoneticTakeReference scope=takes.phoneticReference(takeId);
        if(scope==null||scope.pages.size()!=1||scope.page!=page)return;
        List<Word> canonical=new ArrayList<>();
        for(WordGeometryRepository.WordBox b:WordGeometryRepository.shared(activity).wordsForPage(page))
            canonical.add(new Word(page,b.surah,b.ayah,b.word));
        if(!scope.coversWholePage(page,canonical))return;
        // Actual take must be fully sealed; the worker independently rechecks geometry.
        try{if(takes.sealedPhoneticSegments(takeId).length==0)return;}
        catch(java.io.IOException invalid){return;}
        openPhoneticReview(takeId);
    }

    private void openPhoneticReview(String takeId){
        // Recheck eligibility at the actual click; the worker also verifies
        // canonical coverage and sealed PCM independently before analysis.
        if(!BuildConfig.PHONETIC_ENABLED||takes.phoneticReference(takeId)==null){error();return;}
        closeAudio();
        Intent intent=new Intent().setClassName(activity,
            "com.quransafeguard.hifz.preview.PhoneticReviewActivity").putExtra("take",takeId);
        try{activity.startActivity(intent);}catch(android.content.ActivityNotFoundException unavailable){error();}
    }

    /** Replay the entire actual take, not a fabricated error timestamp. */
    void playTake(VoiceTakeStore.Take take){
        closeAudio();
        try{
            java.io.File[] segments=takes.playable(take.id);
            if(segments.length==0){error();return;}
            int generation=playbackGeneration;
            playbackDialog=new AlertDialog.Builder(activity).setTitle(R.string.voice_play_recording)
                .setMessage(R.string.voice_whole_recording)
                .setPositiveButton(R.string.voice_pause_action,null)
                .setNeutralButton(R.string.voice_replay_take,null)
                .setNegativeButton(R.string.ui_close,(d,w)->closeAudio()).create();
            final AlertDialog recordingDialog=playbackDialog;
            recordingDialog.setOnDismissListener(d->{if(playbackDialog==recordingDialog)closeAudio();});
            playbackDialog.setOnCancelListener(d->closeAudio());
            playbackDialog.show();
            android.widget.Button toggle=playbackDialog.getButton(AlertDialog.BUTTON_POSITIVE);
            toggle.setText(activity.getString(R.string.voice_pause_action));
            toggle.setEnabled(false);
            toggle.setOnClickListener(v->{
                if(!playbackReady||player==null)return;
                try{
                    if(player.isPlaying()){player.pause();toggle.setText(R.string.voice_resume);}
                    else{player.start();toggle.setText(R.string.voice_pause_action);}
                }catch(RuntimeException invalid){closeAudio();error();}
            });
            playbackDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                if(playbackDialog!=recordingDialog)return;
                // Replaying invalidates any outstanding completion/prepared callback.
                int nextGeneration=++playbackGeneration;
                playSegment(segments,0,nextGeneration);
            });
            playSegment(segments,0,generation);
        }catch(Exception invalid){closeAudio();error();}
    }

    private void playSegment(java.io.File[] segments,int index,int generation){
        if(generation!=playbackGeneration)return;
        releasePlayer();playbackReady=false;
        if(playbackDialog!=null)playbackDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        if(index>=segments.length){
            // Keep the recording controls open for deliberate replay; no loop.
            return;
        }
        try{
            MediaPlayer next=new MediaPlayer();player=next;
            next.setDataSource(segments[index].getAbsolutePath());
            next.setOnPreparedListener(p->{if(generation==playbackGeneration&&player==p){
                try{p.start();playbackReady=true;
                    if(playbackDialog!=null){
                        android.widget.Button button=playbackDialog.getButton(AlertDialog.BUTTON_POSITIVE);
                        button.setText(R.string.voice_pause_action);button.setEnabled(true);
                    }
                }catch(RuntimeException invalid){closeAudio();error();}
            }});
            next.setOnCompletionListener(p->{if(generation==playbackGeneration&&player==p)playSegment(segments,index+1,generation);});
            next.setOnErrorListener((p,w,e)->{if(generation==playbackGeneration){closeAudio();error();}return true;});
            next.prepareAsync();
        }catch(Exception invalid){closeAudio();error();}
    }

    void playVerse(Event r){
        closeAudio();
        try{
            HifzAudioPack pack=new HifzAudioPack(activity);
            VerseRef verse=new VerseRef(r.word.surah,r.word.ayah);
            if(!pack.hasVerse(verse)){error();return;}
            // Reference uses the very same original local MP3 and preparation path
            // as Sabqi, Itqan and Lecture. No additional audio assets.
            AlertDialog dialog=new AlertDialog.Builder(activity)
                .setTitle(R.string.voice_husary)
                .setMessage(QuranSurahNames.name(verse.getSurah())+" · "+verse)
                .setPositiveButton(R.string.voice_pause_action,null)
                .setNeutralButton(R.string.audio_repeat_verse,null)
                .setNegativeButton(R.string.ui_close,null).create();
            playbackDialog=dialog;
            dialog.setOnDismissListener(d->{if(playbackDialog==dialog)closeAudio();});
            dialog.show();
            android.widget.Button toggle=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            android.widget.Button repeat=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            toggle.setEnabled(false);repeat.setEnabled(false);
            toggle.setOnClickListener(v->{
                if(!playbackReady||player==null)return;
                try{
                    if(player.isPlaying()){player.pause();toggle.setText(R.string.voice_resume);}
                    else{player.start();toggle.setText(R.string.voice_pause_action);}
                }catch(RuntimeException failure){closeAudio();error();}
            });
            repeat.setOnClickListener(v->{
                if(!playbackReady||player==null)return;
                try{player.seekTo(0);player.start();toggle.setText(R.string.voice_pause_action);}
                catch(RuntimeException failure){closeAudio();error();}
            });
            player=new MediaPlayer();
            int generation=playbackGeneration;
            HifzAudioDialog.prepareVerse(player,pack,verse,p->{
                if(generation==playbackGeneration&&player==p&&playbackDialog==dialog){
                    try{p.start();playbackReady=true;toggle.setEnabled(true);repeat.setEnabled(true);}
                    catch(RuntimeException failure){closeAudio();error();}
                }
            },p->{
                if(generation==playbackGeneration&&player==p){
                    toggle.setText(R.string.audio_play);
                }
            },(p,w,e)->{if(generation==playbackGeneration&&player==p){closeAudio();error();}return true;});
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
