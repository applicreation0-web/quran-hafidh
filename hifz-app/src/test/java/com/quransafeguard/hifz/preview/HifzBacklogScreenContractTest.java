package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public final class HifzBacklogScreenContractTest {
    private String file(String suffix)throws Exception {
        Path f=Paths.get("hifz-app/src/main/java/com/quransafeguard/hifz/preview/"+suffix);
        if(!Files.exists(f)) f=Paths.get("../hifz-app/src/main/java/com/quransafeguard/hifz/preview/"+suffix);
        return new String(Files.readAllBytes(f),StandardCharsets.UTF_8);
    }
    @Test public void missedDatesCannotBypassTodayOnlyFamilyGuards()throws Exception {
        String home=file("MainActivity.java"),session=file("HifzSessionActivity.java");
        assertTrue(home.contains("HifzBacklog.pending(prefs,ledger"));
        assertTrue(home.contains("HifzBacklog.onDate(slots,today)"));
        assertTrue(home.contains("!today.equals(scheduledDate)"));
        assertTrue(home.contains("historical missed"));
        assertTrue(session.contains("HifzBacklog.pending("));
        assertTrue(session.contains("HifzBacklog.onDate(HifzBacklog.pending("));
        assertTrue(session.contains("!capturedToday.equals(sessionDate)"));
        assertTrue(session.contains("attendance.capture(prefs)"));
    }
    @Test public void booxPalaceIconsAreRealAndLarge()throws Exception {
        String home=file("MainActivity.java");
        for(String s:new String[]{"apprentissage","stabilisation","renforcement","consolidation","revision_active","fragilities"})
            assertTrue(home.contains("R.drawable.ic_haafidh_"+s));
        assertTrue(home.contains("booxIconDp(2, 124)"));
        assertTrue(home.contains("architectural.setBounds(0, 0, Ui.dp(this, sideDp), Ui.dp(this, sideDp))"));
        assertFalse(home.contains("backlogParcoursRow"));
        assertFalse(home.contains("backlogHomeRow"));
        assertFalse(home.contains("showBacklog("));
    }
    @Test public void noRetroactiveSundayPromotion()throws Exception {
        String home=file("MainActivity.java");
        assertTrue(home.contains("R.string.programme_feedback_advisory_today"));
        assertTrue(home.contains("R.string.programme_feedback_advisory_sunday"));
        Path french = Paths.get("hifz-app/src/main/res/values/programme_feedback_strings.xml");
        if (!Files.exists(french)) french = Paths.get("..").resolve(french);
        String labels = new String(Files.readAllBytes(french), StandardCharsets.UTF_8);
        assertTrue(labels.contains("name=\"programme_feedback_advisory_today\">À consolider · %1$s · finales du jour · aucun crédit anticipé"));
        assertTrue(labels.contains("name=\"programme_feedback_advisory_sunday\">À consolider · %1$s · prochaines finales dimanche · aucun crédit anticipé"));
        assertTrue(home.contains("learningSnowballFinalUnits(HifzClock.today())"));
        assertTrue(home.contains("stabilizationSnowballFinalUnits(HifzClock.today())"));
    }
}
