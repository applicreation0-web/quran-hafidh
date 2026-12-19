package com.quransafeguard.hifz.preview;

import android.app.Activity;
import android.app.Application;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.quransafeguard.hifz.core.VerseRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Legacy class name retained for source stability. The audio surface is now strictly inline:
 * no modal window, no dim layer, and no overlap with the Mushaf.
 */
final class HifzAudioDialog {
    private final Activity activity;
    private final MushafView mushaf;
    private final HifzAudioPack pack;
    private final HifzPrefs prefs;
    private final ArrayList<VerseRef> queue;
    private final EinkController eink = new EinkController();
    private LinearLayout host;
    private LinearLayout panel;
    private MediaPlayer player;
    private TextView title;
    private Button playPause;
    private int index;
    private boolean paused;
    private boolean preparing;
    private boolean lifecycleRegistered;
    private boolean backgrounded;
    private boolean correctionControl;
    private Runnable correctionCompleted;

    private final Application.ActivityLifecycleCallbacks lifecycle = new Application.ActivityLifecycleCallbacks() {
        @Override public void onActivityCreated(Activity a, Bundle b) {}
        @Override public void onActivityStarted(Activity a) {}
        @Override public void onActivityResumed(Activity a) { if(a==activity)backgrounded=false; }
        @Override public void onActivityPaused(Activity a) { if(a==activity)suspendPlayback(); }
        @Override public void onActivityStopped(Activity a) {}
        @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
        @Override public void onActivityDestroyed(Activity a) { if (a == activity) detachInline(); }
    };

    HifzAudioDialog(Activity activity, MushafView mushaf, List<VerseRef> verses) {
        this.activity = activity;
        this.mushaf = mushaf;
        this.pack = new HifzAudioPack(activity);
        this.prefs = new HifzPrefs(activity);
        this.queue = new ArrayList<>(verses == null ? java.util.Collections.emptyList() : verses);
    }

    void attachInline(LinearLayout target) {
        attachInline(target, false);
    }

    void attachInline(LinearLayout target, boolean targetedVerse) {
        if (target == null) return;
        if (!pack.installed()) {
            Toast.makeText(activity, activity.getString(R.string.fragility_audio_missing), Toast.LENGTH_LONG).show();
            return;
        }
        if (queue.isEmpty()) {
            Toast.makeText(activity, activity.getString(R.string.audio_select_verse), Toast.LENGTH_LONG).show();
            return;
        }

        detachInline();
        host = target;
        host.removeAllViews();
        host.setVisibility(View.VISIBLE);
        host.setPadding(Ui.dp(activity, 6), 0, Ui.dp(activity, 6), 0);

        panel = Ui.row(activity);
        panel.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(Ui.dp(activity, 4), 0, Ui.dp(activity, 2), 0);

        title = Ui.bookText(activity, "Al-Husary Muʿallim", 11.5f, true);
        title.setSingleLine(true);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(Ui.dp(activity, 4), 0, Ui.dp(activity, 6), 0);
        Ui.weight(title, 1f);
        panel.addView(title);

        if (!targetedVerse)
            panel.addView(Ui.iconButton(activity, R.drawable.ic_ui_previous, activity.getString(R.string.voice_review_next_verse), v -> next()));
        playPause = Ui.iconButton(activity, R.drawable.ic_ui_play, activity.getString(R.string.audio_play), v -> toggle());
        Button repeat = Ui.iconButton(activity, R.drawable.ic_ui_repeat, activity.getString(R.string.audio_repeat_verse), v -> playCurrent(false));
        Button close = Ui.iconButton(activity, R.drawable.ic_ui_close, activity.getString(R.string.ui_close), v -> detachInline());
        panel.addView(playPause);
        if (!targetedVerse)
            panel.addView(Ui.iconButton(activity, R.drawable.ic_ui_next, activity.getString(R.string.voice_review_previous_verse), v -> previous()));
        panel.addView(repeat);
        panel.addView(close);
        host.addView(panel, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        host.addView(Ui.divider(activity));

        registerLifecycle();
        updateIdentity();
        setPlayIcon(false);
        eink.local(host, prefs);
    }

    /** Reuse the existing correction button; never create a second toolbar. */
    void attachCorrectionControl(Button control){attachCorrectionControl(control,null);}
    void attachCorrectionControl(Button control,Runnable completed){
        if(control==null||queue.isEmpty())return;
        detachInline();correctionControl=true;correctionCompleted=completed;
        playPause=control;registerLifecycle();toggle();
    }
    void toggleCorrectionPlayback(){toggle();}

    void detachInline() {
        releasePlayerOnly();correctionControl=false;correctionCompleted=null;
        mushaf.setAudioVerse(null);
        LinearLayout currentHost = host;
        host = null;
        panel = null;
        title = null;
        playPause = null;
        if (currentHost != null) {
            currentHost.removeAllViews();
            currentHost.setVisibility(View.GONE);
            eink.local(currentHost, prefs);
        }
        unregisterLifecycle();
    }

    void close() { detachInline(); }

    private void registerLifecycle() {
        if (lifecycleRegistered) return;
        activity.getApplication().registerActivityLifecycleCallbacks(lifecycle);
        lifecycleRegistered = true;
    }

    private void unregisterLifecycle() {
        if (!lifecycleRegistered) return;
        try { activity.getApplication().unregisterActivityLifecycleCallbacks(lifecycle); } catch (Throwable ignored) {}
        lifecycleRegistered = false;
    }

    private void suspendPlayback(){
        backgrounded=true;
        if(player!=null&&!preparing){
            try{
                if(player.isPlaying()){player.pause();paused=true;}
                setPlayIcon(false);
            }catch(RuntimeException invalid){releasePlayerOnly();mushaf.setAudioVerse(null);}
        }
    }
    private void toggle() {
        if (preparing||backgrounded) return;
        try {
            if (player != null && player.isPlaying()) {
                player.pause();
                paused = true;
                setPlayIcon(false);
                return;
            }
            if (player != null && paused) {
                player.start();
                paused = false;
                mushaf.setAudioVerse(queue.get(index));
                setPlayIcon(true);
                return;
            }
            playCurrent(true);
        } catch (RuntimeException invalid) {
            releasePlayerOnly();mushaf.setAudioVerse(null);
            Toast.makeText(activity, activity.getString(R.string.audio_playback_error), Toast.LENGTH_LONG).show();
        }
    }

    private void previous() { if (index > 0) { index--; playCurrent(true); } }
    private void next() { if (index + 1 < queue.size()) { index++; playCurrent(true); } }

    private void playCurrent(boolean allowAutoNext) {
        if(backgrounded)return;
        releasePlayerOnly();
        // Clear the previous segment while the new local file is preparing.
        if(correctionControl)mushaf.setAudioVerse(null);
        paused = false;
        VerseRef verse = queue.get(index);
        if (!pack.hasVerse(verse)) {
            mushaf.setAudioVerse(null);
            Toast.makeText(activity, activity.getString(R.string.audio_missing_verse,verse), Toast.LENGTH_LONG).show();
            return;
        }
        try {
            final MediaPlayer candidate = new MediaPlayer();
            player = candidate;
            preparing = true;
            if (playPause != null) playPause.setEnabled(false);
            prepareVerse(candidate, pack, verse, ready -> {
                if (player != candidate) return;
                preparing = false;
                if (playPause != null) playPause.setEnabled(true);
                updateIdentity();
                try {
                    if(backgrounded){paused=true;setPlayIcon(false);return;}
                    player.start();
                    mushaf.setAudioVerse(verse);
                    setPlayIcon(true);
                } catch (Throwable error) {
                    releasePlayerOnly();
                    mushaf.setAudioVerse(null);
                    Toast.makeText(activity, activity.getString(R.string.audio_playback_error), Toast.LENGTH_LONG).show();
                }
            }, done -> {
                if (player != candidate) return;
                releasePlayerOnly();
                setPlayIcon(false);
                if (allowAutoNext && index + 1 < queue.size()) {
                    index++;
                    if(backgrounded){updateIdentity();mushaf.setAudioVerse(null);}
                    else playCurrent(true);
                } else {
                    Runnable completed=correctionControl?correctionCompleted:null;
                    if(correctionControl)index=0;
                    mushaf.setAudioVerse(null);
                    if(completed!=null)completed.run();
                }
            }, (failed, what, extra) -> {
                if (player == candidate) {
                    releasePlayerOnly();
                    mushaf.setAudioVerse(null);
                    Toast.makeText(activity, activity.getString(R.string.audio_playback_error), Toast.LENGTH_LONG).show();
                }
                return true;
            });
        } catch (Throwable error) {
            releasePlayerOnly();
            mushaf.setAudioVerse(null);
            Toast.makeText(activity, activity.getString(R.string.audio_playback_error), Toast.LENGTH_LONG).show();
        }
    }

    /** The one local verse preparation path for ordinary playback and voice feedback.
     * UI owners retain their existing pause, queue and lifecycle policies.
     */
    static void prepareVerse(MediaPlayer candidate,HifzAudioPack pack,VerseRef verse,
            MediaPlayer.OnPreparedListener ready,MediaPlayer.OnCompletionListener done,
            MediaPlayer.OnErrorListener failed)throws Exception{
        pack.setDataSource(candidate,verse);
        candidate.setOnPreparedListener(ready);
        candidate.setOnCompletionListener(done);
        candidate.setOnErrorListener(failed);
        candidate.prepareAsync();
    }

    static void releaseLocalPlayer(MediaPlayer current){
        if(current==null)return;
        try { current.setOnPreparedListener(null); } catch (Throwable ignored) {}
        try { current.setOnCompletionListener(null); } catch (Throwable ignored) {}
        try { current.setOnErrorListener(null); } catch (Throwable ignored) {}
        try { current.stop(); } catch (Throwable ignored) {}
        try { current.release(); } catch (Throwable ignored) {}
    }

    private void updateIdentity() {
        if (title == null || queue.isEmpty()) return;
        VerseRef verse = queue.get(index);
        // Spec §16: the verse reference is what matters here; the reciter is not repeated.
        title.setText(QuranSurahNames.name(verse.getSurah()) + " " + verse + " · " + (index + 1) + "/" + queue.size());
        if (host != null) eink.local(host, prefs);
    }

    private void setPlayIcon(boolean playing) {
        if (playPause == null) return;
        int pauseIcon=correctionControl?VoiceQuickReview.pauseIcon():R.drawable.ic_ui_pause;
        Ui.setButtonIcon(playPause, playing ? pauseIcon
            :correctionControl&&!BuildConfig.TAJWEEDFORMER_CARRYOVER?R.drawable.ic_ui_audio:R.drawable.ic_ui_play);
        Ui.setIconDescription(playPause, activity.getString(playing ? R.string.session_pause_action
            : paused ? R.string.session_resume_action
            : correctionControl ? (BuildConfig.TAJWEEDFORMER_CARRYOVER
                ?R.string.voice_review_husary_verse:R.string.voice_correction_listen) : R.string.audio_play));
        if (host != null) eink.local(host, prefs);else eink.local(playPause,prefs);
    }

    private void releasePlayerOnly() {
        preparing = false;
        if (playPause != null) playPause.setEnabled(true);
        MediaPlayer current = player;
        player = null;
        releaseLocalPlayer(current);
        paused = false;
        setPlayIcon(false);
    }
}
