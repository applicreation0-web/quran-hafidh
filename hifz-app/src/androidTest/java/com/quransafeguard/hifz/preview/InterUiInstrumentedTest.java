package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.util.Locale;
import static org.junit.Assert.*;

/** Actual Android views, with the language and display preferences applied before launch. */
public final class InterUiInstrumentedTest {
    @Test public void actualScreensRemainReadableInSelectedLanguage() {
        Context app=ApplicationProvider.getApplicationContext();
        var args=InstrumentationRegistry.getArguments();
        String lang=args.getString("inter_locale","fr");
        String profile=args.getString("inter_profile","boox").toLowerCase(Locale.ROOT);
        String tag=profile+"-"+lang;
        int language="wo".equals(lang)?2:"en".equals(lang)?1:0;
        var mode="boox".equals(profile)?HaafidhActivity.DisplayProfile.BOOX:
            "tablette".equals(profile)?HaafidhActivity.DisplayProfile.TABLET:HaafidhActivity.DisplayProfile.SMARTPHONE;
        assertTrue(HaafidhActivity.setLanguage(app,language));
        assertTrue(HaafidhActivity.setDisplayProfile(app,mode));
        // pm clear starts the first-run wizard. Deliberately create a synthetic completed profile
        // through the production setup store, rather than looking for Home inside onboarding.
        HifzPrefs profilePrefs=new HifzPrefs(app,true);
        if(profilePrefs.universalSetupPending()){
            var from=new com.quransafeguard.hifz.core.VerseRef(2,1);
            var to=new com.quransafeguard.hifz.core.VerseRef(2,20);
            var range=new com.quransafeguard.hifz.core.VerseRange(from,to);
            assertTrue(profilePrefs.configureNewProfile(java.util.List.of(range),java.util.List.of(),
                java.util.List.of(),false,false,3,GeometryRepository.get(app)));
        }
        assertFalse("Synthetic setup must be complete before exercising Home",profilePrefs.universalSetupPending());
        String displayTag=args.getString("inter_display_tag","");
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)) {
            capture("11-accueil-"+tag+displayTag);
            scenario.onActivity(activity->{
                assertEquals(lang,activity.getResources().getConfiguration().getLocales().get(0).getLanguage());
                assertEquals(mode,HaafidhActivity.appliedDisplayProfile(activity));
                assertLabel(activity.getWindow().getDecorView(),"Quran Haafidh");
                TextView text=Ui.text(activity,"Écouter · ñëw · Ŋ · œ",17,false);
                assertEquals(activity.getResources().getFont(R.font.inter_ui),text.getTypeface());
                for(String glyph:new String[]{"É","œ","ñ","ë","Ŋ","ŋ","ḥ"})
                    assertTrue(glyph,text.getPaint().hasGlyph(glyph));
                android.graphics.Paint old=new android.graphics.Paint(text.getPaint());
                old.setTypeface(activity.getResources().getFont(R.font.patrick_hand));
                String title=QuranSurahNames.rawName(1);
                assertEquals("Canonical Arabic title retains its shaped advance",
                    old.measureText(title),text.getPaint().measureText(title),.15f);
            });
            scenario.onActivity(activity->{
                assertLabel(activity.getWindow().getDecorView(),activity.getString(R.string.nav_plan));
                View tile=byDescription(activity.getWindow().getDecorView(),activity.getString(R.string.nav_plan));
                assertNotNull("Parcours remains reachable from Home",tile);
                assertTrue(tile.performClick());
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity->{
                View decor=activity.getWindow().getDecorView();
                assertLabel(decor,activity.getString(R.string.nav_hifdh_plan));
                assertLabel(decor,activity.getString(R.string.path_group_learning));
            });
            capture("12-parcours-"+tag+displayTag);
        }
        try(ActivityScenario<SettingsActivity> scenario=ActivityScenario.launch(SettingsActivity.class)) {
            capture("13-reglages-"+tag+displayTag);
            scenario.onActivity(activity->{
                assertLabel(activity.getWindow().getDecorView(),activity.getString(R.string.nav_settings));
                assertLabel(activity.getWindow().getDecorView(),activity.getString(R.string.app_language));
                assertLabel(activity.getWindow().getDecorView(),HaafidhActivity.LANGUAGE_LABELS[language]);
            });
        }
        try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(
                new Intent(app,StudyReaderActivity.class).putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,1))) {
            final MushafView[] mushaf={null};
            scenario.onActivity(activity->mushaf[0]=findMushaf(activity.getWindow().getDecorView()));
            assertNotNull(mushaf[0]);
            final String[] proof={null};
            for(int i=0;i<30&&!"true".equals(proof[0]);i++){
                final java.util.concurrent.CountDownLatch check=new java.util.concurrent.CountDownLatch(1);
                scenario.onActivity(activity->mushaf[0].evaluateJavascript(
                    "!!document.querySelector('#mushaf svg')&&Array.from(document.fonts).some(f=>f.family==='HaafidhInter'&&f.status==='loaded')"
                    +"&&document.getElementById('pagebadge').classList.contains('show')&&getComputedStyle(document.getElementById('pagebadge')).fontFamily.includes('HaafidhInter')"
                    +"&&getComputedStyle(document.querySelector('#mushaf')).fontFamily.indexOf('HaafidhInter')===-1",
                    x->{proof[0]=x;check.countDown();}));
                try {check.await(2,java.util.concurrent.TimeUnit.SECONDS);}
                catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}
                if(!"true".equals(proof[0])) android.os.SystemClock.sleep(300);
            }
            assertEquals("Real QCF SVG preserved; only the outer folio uses Inter","true",proof[0]);
            capture("14-lecture-"+tag+displayTag);
        }
    }

    private static View byDescription(View view,String label){
        if(view.isClickable()&&label.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View found=byDescription(group.getChildAt(i),label);if(found!=null)return found;
            }
        }
        return null;
    }
    private static MushafView findMushaf(View view){
        if(view instanceof MushafView)return (MushafView)view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                MushafView found=findMushaf(group.getChildAt(i));if(found!=null)return found;
            }
        }
        return null;
    }
    private static void assertLabel(View root,String label){
        TextView view=byText(root,label);
        assertNotNull("Missing visible label: "+label,view);
        var layout=view.getLayout();
        assertNotNull("Label is not laid out: "+label,layout);
        assertTrue("Label has no line: "+label,layout.getLineCount()>0);
        int last=layout.getLineCount()-1;
        assertEquals("Clipped label: "+label,label.length(),layout.getLineEnd(last));
        for(int i=0;i<=last;i++) assertEquals("Ellipsis: "+label,0,layout.getEllipsisCount(i));
    }
    private static TextView byText(View view,String label){
        if(view instanceof TextView && view.isShown() && label.contentEquals(((TextView)view).getText()))return (TextView)view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                TextView found=byText(group.getChildAt(i),label);if(found!=null)return found;
            }
        }
        return null;
    }
    private static void capture(String name){HifzAndMapRuntimeSmokeInstrumentedTest.saveScreenshot(name+".png");}
}
