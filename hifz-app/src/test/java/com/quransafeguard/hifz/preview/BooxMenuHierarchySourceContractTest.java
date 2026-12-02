package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import static org.junit.Assert.*;

/** BOOX menu visual contract only; Hifz engines and earned progress stay untouched. */
public final class BooxMenuHierarchySourceContractTest {
    private static String source(String relative) throws Exception {
        Path path = Paths.get(relative);
        if (!Files.exists(path)) path = Paths.get("..", relative);
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    @Test public void sixLargeHifzModesKeepAccessibleNamesWithoutCaptionsBeneathIcons() throws Exception {
        String home = source("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        assertFalse(home.contains("TextView subtitle = Ui.menuSubline(this, pathSubtitle(label))"));
        assertFalse(home.contains("tile.addView(subtitle)"));
        assertTrue(home.contains("tile.setContentDescription(getString(destination.label)+\" · \"+getString(destination.description)"));
        assertTrue("A tile without supplemental state must not announce an empty segment",
            home.contains("+(state.isEmpty()?\"\":\" · \"+state)"));
        assertTrue("Read the cumulative recap accessibility label in the selected language",
            home.contains("recallRecap.setContentDescription(getString(R.string.programme_feedback_recap_open))"));
        assertTrue("The visible title must precede the large pictogram",
            home.indexOf("tile.addView(name);") < home.indexOf("tile.addView(iconView, iconLayout);"));
        assertTrue("Both historical finales require their own distinguishable icons",
            home.contains("ic_hifz_final_sabqi") && home.contains("ic_hifz_final_itqan"));
        for (String shortText : new String[] {
            "study_new", "study_sabqi_review", "study_deep_reps",
            "study_itqan_review", "study_masked_text", "study_weak_material"
        }) assertTrue(shortText, home.contains(shortText));
        assertTrue("Long stabilization state must remain available for updates",
            home.contains("cue.setVisibility(View.GONE);") && home.contains("tile.addView(cue);"));
    }

    @Test public void menuLabelsAndValuesShareTypefaceAndKeepLiveUpdates() throws Exception {
        String ui = source("hifz-app/src/main/java/com/quransafeguard/hifz/preview/Ui.java");
        assertTrue("One shared offline UI font, with separate weights for labels and values",
            ui.contains("context.getResources().getFont(R.font.patrick_hand)")
            && ui.contains("secondary.setTypeface(typeface(context, Typeface.NORMAL))")
            && ui.contains("TextView name = bookText(context, label, 17f, true)"));
        assertFalse("No legacy serif-only menu subline", ui.contains("Typeface.create(\"serif\""));
        assertTrue(ui.contains("secondary.setMaxLines(2)"));
        assertTrue(ui.contains("TextView name = bookText(context, label, 17f, true)"));
        assertTrue(ui.contains("copy.addView(name)") && ui.contains("copy.addView(current)"));
        assertTrue(ui.contains("return (TextView) copy.getChildAt(1)"));
        assertTrue(ui.contains("row.setMinimumHeight(dp(context, 56))"));
    }

    @Test public void launcherAndHomeUseSameCleanBrandPictogram() throws Exception {
        String manifest = source("hifz-app/src/main/AndroidManifest.xml");
        String main = source("hifz-app/src/main/java/com/quransafeguard/hifz/preview/MainActivity.java");
        String asset = source("hifz-app/src/main/res/drawable/ic_quran_hifz_header.xml");
        String launcher = source("hifz-app/src/main/res/mipmap-anydpi-v26/ic_haafidh_launcher.xml");
        String foreground = source("hifz-app/src/main/res/drawable/ic_haafidh_launcher_foreground.xml");
        assertTrue(manifest.contains("android:icon=\"@mipmap/ic_haafidh_launcher\""));
        assertTrue(manifest.contains("android:roundIcon=\"@mipmap/ic_haafidh_launcher\""));
        assertTrue(launcher.contains("<adaptive-icon") && launcher.contains("@drawable/ic_haafidh_launcher_foreground"));
        assertTrue(foreground.contains("@drawable/ic_quran_hifz_header"));
        assertTrue(main.contains("appEmblem.setImageResource(R.drawable.ic_quran_hifz_header)"));
        assertTrue(asset.contains("<vector") && asset.contains("android:pathData="));
        assertFalse(asset.contains("<bitmap"));
    }
}
