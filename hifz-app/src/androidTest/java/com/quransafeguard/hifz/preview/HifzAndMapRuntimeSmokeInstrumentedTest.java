package com.quransafeguard.hifz.preview;

import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import com.quransafeguard.hifz.core.VerseRef;

import org.junit.Test;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

/** Android runtime gates absent from the previous audit-only CI.
 * Pure opening/navigation smoke tests: never mark a Hifz unit complete. */
public final class HifzAndMapRuntimeSmokeInstrumentedTest {
    @Test public void eachOfficialHifzModeOpensWithoutCrash() {
        Context context=ApplicationProvider.getApplicationContext();
        new HifzPrefs(context); // valid schema-6 bootstrap before opening any official mode
        String[] modes={
            HifzSessionActivity.SABQI,
            HifzSessionActivity.ITQAN,
            HifzSessionActivity.LEARNING_CONSOLIDATION,
            HifzSessionActivity.RECENT_SABQI_REVIEW,
            HifzSessionActivity.LEARNING_FINAL,
            HifzSessionActivity.CONSOLIDATION_FINAL,
            HifzSessionActivity.MURAJAAH_ACTIVE,
            HifzSessionActivity.MURAJAAH
        };
        for(String mode:modes) {
            java.util.concurrent.atomic.AtomicBoolean sessionDrawn=new java.util.concurrent.atomic.AtomicBoolean();
            Intent intent=new Intent(context,HifzSessionActivity.class)
                .putExtra(HifzSessionActivity.EXTRA_MODE,mode);
            try(ActivityScenario<HifzSessionActivity> scenario=ActivityScenario.launch(intent)) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity->{
                    assertFalse("Unexpected close of Hifz "+mode,activity.isFinishing());
                    assertNotNull("Missing Hifz view "+mode,
                        activity.findViewById(android.R.id.content));
                    TextView program=(TextView)reflect(activity,"program");
                    if(program==null){
                        // Current Hifz forbids a lesson that is NOT in the dated
                        // attendance backlog. The dialog appears before buildUi().
                        // This is not a crash; never fabricate progress to force
                        // an empty new-install test into a valid lesson.
                        assertTrue("Only a non-due Sabqi/Itqan can be legitimately gated",
                            HifzSessionActivity.SABQI.equals(mode)||HifzSessionActivity.ITQAN.equals(mode));
                        assertTrue("No debt => no artificial lesson credit",
                            new HifzPrefs(activity).lastSabqiDate().isEmpty()
                                && new HifzPrefs(activity).lastItqanDate().isEmpty());
                        return;
                    }
                    sessionDrawn.set(true);
                    String title=program.getText().toString();
                    assertFalse("Hifz "+mode+" rendered an error instead of a session: "+title,
                        title.contains("état à vérifier"));
                });
                if(sessionDrawn.get() &&
                    (HifzSessionActivity.SABQI.equals(mode) || HifzSessionActivity.ITQAN.equals(mode)))
                    awaitMushafPage(scenario,"mushaf",mode);
                saveScreenshot("audit-hifz-"+mode.toLowerCase(java.util.Locale.ROOT)+".png");
            }
        }
    }

    /** Changing display is not a pedagogical action and must never award repetitions or completion. */
    @Test public void displayRecreationDoesNotAwardHifzCredit() {
        Context context = ApplicationProvider.getApplicationContext();
        android.content.SharedPreferences display = context.getSharedPreferences("haafidh_display", Context.MODE_PRIVATE);
        String original = display.getString("display_profile", null);
        HifzPrefs prefs = new HifzPrefs(context);
        try {
            for (String mode : new String[]{HifzSessionActivity.SABQI, HifzSessionActivity.ITQAN,
                    HifzSessionActivity.MURAJAAH}) {
                assertTrue(HaafidhActivity.setDisplayProfile(context, HaafidhActivity.DisplayProfile.SMARTPHONE));
                Intent intent = new Intent(context, HifzSessionActivity.class)
                    .putExtra(HifzSessionActivity.EXTRA_MODE, mode);
                try (ActivityScenario<HifzSessionActivity> scenario = ActivityScenario.launch(intent)) {
                    int sabqi = prefs.sabqiRep(), itqan = prefs.itqanRep();
                    String lastSabqi = prefs.lastSabqiDate(), lastItqan = prefs.lastItqanDate();
                    for (HaafidhActivity.DisplayProfile target : new HaafidhActivity.DisplayProfile[]{
                            HaafidhActivity.DisplayProfile.BOOX, HaafidhActivity.DisplayProfile.TABLET,
                            HaafidhActivity.DisplayProfile.AUTOMATIC}) {
                        assertTrue(HaafidhActivity.setDisplayProfile(context, target));
                        scenario.recreate();
                        scenario.onActivity(activity -> {
                            assertFalse("Session closed after display change: " + mode, activity.isFinishing());
                            assertEquals(mode, reflect(activity, "mode"));
                            assertEquals(target, HaafidhActivity.displayProfile(activity));
                            HifzPrefs fresh = new HifzPrefs(activity);
                            assertEquals(sabqi, fresh.sabqiRep());
                            assertEquals(itqan, fresh.itqanRep());
                            assertEquals(lastSabqi, fresh.lastSabqiDate());
                            assertEquals(lastItqan, fresh.lastItqanDate());
                        });
                    }
                }
            }
        } finally {
            android.content.SharedPreferences.Editor restore = display.edit();
            if (original == null) restore.remove("display_profile");
            else restore.putString("display_profile", original);
            assertTrue(restore.commit());
        }
    }

    @Test public void readingAndGraphicalMapCompleteTheQcfRoundTrip() {
        Context context=ApplicationProvider.getApplicationContext();
        Intent intent=new Intent(context,StudyReaderActivity.class)
            .putExtra(StudyReaderActivity.EXTRA_JUMP_PAGE,518);
        try(ActivityScenario<StudyReaderActivity> scenario=ActivityScenario.launch(intent)) {
            awaitMushafPage(scenario,"mushaf","Lecture Mushaf without lists");
            scenario.onActivity(activity->{
                assertFalse("Reader must remain open",activity.isFinishing());
                android.widget.LinearLayout actions=(android.widget.LinearLayout)reflect(activity,"readerActions");
                for(int i=0;i<actions.getChildCount();i++) {
                    CharSequence c=actions.getChildAt(i).getContentDescription();
                    assertFalse("Passage-list Carte button still accessible",c!=null&&c.toString().equals("Carte"));
                }
            });
            saveScreenshot("audit-lecture-mushaf.png");
        }

        try(ActivityScenario<IbnKathirMapActivity> shortMap=ActivityScenario.launch(
                new Intent(context,IbnKathirMapActivity.class)
                    .putExtra(IbnKathirMapActivity.EXTRA_SURAH,1)
                    .putExtra(IbnKathirMapActivity.EXTRA_AYAH,1))) {
            awaitMushafPage(shortMap,"pagePreview","Carte courte Al-Fatiha");
            shortMap.onActivity(activity->{
                assertEquals(1,((Integer)reflect(activity,"surah")).intValue());
                assertFalse("Graphical map must expose nodes",
                    ((List<?>)reflect(activity,"graphicalNodes")).isEmpty());
            });
            saveScreenshot("audit-cp03-carte-courte.png");
        }

        GeometryRepository geometry=GeometryRepository.get(context);
        IbnKathirGroupIndex.Group multipage=null;
        // Non-Al-Baqarah retains the original Ibn Kathir map model unchanged.
        outer: for(int surah=3;surah<=114;surah++) {
            for(IbnKathirGroupIndex.Group group:IbnKathirGroupIndex.shared().groupsForSurah(surah)) {
                if(IbnKathirMapModel.pageSpan(group,geometry).last>
                        IbnKathirMapModel.pageSpan(group,geometry).first) {
                    multipage=group;
                    break outer;
                }
            }
        }
        assertNotNull("The verified corpus must contain a multipage group",multipage);
        final IbnKathirGroupIndex.Group selectedMultipage=multipage;
        try(ActivityScenario<IbnKathirMapActivity> map=ActivityScenario.launch(
                new Intent(context,IbnKathirMapActivity.class)
                    .putExtra(IbnKathirMapActivity.EXTRA_SURAH,multipage.surah)
                    .putExtra(IbnKathirMapActivity.EXTRA_AYAH,multipage.startAyah))) {
            awaitMushafPage(map,"pagePreview","Carte multipage Ibn Kathir");
            AtomicInteger selectedIndex=new AtomicInteger();
            AtomicInteger selectedPage=new AtomicInteger();
            map.onActivity(activity->{
                selectedIndex.set((Integer)reflect(activity,"selectedGroupIndex"));
                selectedPage.set((Integer)reflect(activity,"previewPage"));
                assertEquals(IbnKathirMapModel.pageSpan(selectedMultipage,geometry).first,
                    selectedPage.get());
            });
            saveScreenshot("audit-cp03-carte-multipage.png");

            map.onActivity(activity->invoke(activity,"openPreviewInReader"));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            android.os.SystemClock.sleep(1200);
            assertTrue("Touching the QCF preview must open Lecture",
                resumedActivityName().endsWith("StudyReaderActivity"));
            saveScreenshot("audit-cp03-carte-lecture.png");
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            android.os.SystemClock.sleep(500);
            map.onActivity(activity->{
                assertEquals(selectedMultipage.surah,
                    ((Integer)reflect(activity,"surah")).intValue());
                assertEquals(selectedIndex.get(),
                    ((Integer)reflect(activity,"selectedGroupIndex")).intValue());
                assertEquals(selectedPage.get(),
                    ((Integer)reflect(activity,"previewPage")).intValue());
            });
            saveScreenshot("audit-cp03-carte-retour.png");
        }

        // New Al-Baqarah pilot: preserve the real QCF view and the 10-stage
        // Mawdudi -> Ayah Themes navigation. The CI build has NO private
        // English titles, so the data loader must fail closed, not fabricate.
        try(ActivityScenario<IbnKathirMapActivity> largeMap=ActivityScenario.launch(
                new Intent(context,IbnKathirMapActivity.class)
                    .putExtra(IbnKathirMapActivity.EXTRA_SURAH,2)
                    .putExtra(IbnKathirMapActivity.EXTRA_AYAH,286))) {
            awaitMushafPage(largeMap,"pagePreview","Grande sourate Al-Baqara");
            largeMap.onActivity(activity->{
                Object pilot=reflect(activity,"baqaraPilot");
                assertNotNull("Mawdudi/Ayah Themes pilot must be loaded",pilot);
                assertSame("One genuine QCF MushafView is retained",
                    reflect(activity,"pagePreview"),reflect(pilot,"mushaf"));
                assertEquals(10,((java.util.List<?>)reflect(pilot,"themes")).size());
                assertEquals(-1,((Integer)reflect(pilot,"theme")).intValue());
                assertEquals("Every grand theme must be navigable",
                    10,((android.widget.LinearLayout)reflect(pilot,"mapColumn")).getChildCount());
                assertEquals(173,IbnKathirGroupIndex.shared().groupsForSurah(2).size());
            });
            saveScreenshot("audit-mawdudi-baqara-10-continuous-stages.png");
            largeMap.onActivity(activity->{
                Object pilot=reflect(activity,"baqaraPilot");
                android.widget.LinearLayout mapColumn=
                    (android.widget.LinearLayout)reflect(pilot,"mapColumn");
                assertTrue("First macro stage should be clickable",
                    mapColumn.getChildAt(0).performClick());
                assertEquals(0,((Integer)reflect(pilot,"theme")).intValue());
                TextView caption=(TextView)reflect(pilot,"caption");
                MushafView intact=(MushafView)reflect(pilot,"mushaf");
                assertTrue("Passage header opens English commentary panel",
                    caption.performClick());
                assertTrue((Boolean)reflect(pilot,"commentaryOpen"));
                assertEquals(View.GONE,
                    ((ScrollView)reflect(pilot,"mapScroll")).getVisibility());
                assertEquals(View.VISIBLE,
                    ((ScrollView)reflect(pilot,"commentaryScroll")).getVisibility());
                assertSame("Opening commentary must not recreate the QCF Mushaf",
                    intact,reflect(pilot,"mushaf"));
                assertTrue("No invented English commentary",
                    ((TextView)reflect(pilot,"commentaryBody")).getText().length()>0);
                activity.onBackPressed();
                assertFalse((Boolean)reflect(pilot,"commentaryOpen"));
                assertSame(intact,reflect(pilot,"mushaf"));
                assertEquals(View.VISIBLE,
                    ((ScrollView)reflect(pilot,"mapScroll")).getVisibility());
                activity.onBackPressed();
                assertEquals(-1,((Integer)reflect(pilot,"theme")).intValue());
            });
            saveScreenshot("audit-mawdudi-baqara-compact-map-commentary-return.png");
        }
    }

    /** Assert the actual QCF page was rendered, not merely an empty Activity shell.
     * The first audit passed while screenshots captured WebViews before onPageShown. */
    static <T extends android.app.Activity> void awaitMushafPage(
            ActivityScenario<T> scenario,String field,String label) {
        java.util.concurrent.atomic.AtomicBoolean drawn=new java.util.concurrent.atomic.AtomicBoolean();
        for(int attempt=0;attempt<44;attempt++) {
            scenario.onActivity(activity->{
                Object view=reflect(activity,field);
                assertTrue("Expected genuine MushafView in "+label,view instanceof MushafView);
                drawn.set((Boolean)reflect(view,"pageShown"));
            });
            if(drawn.get()) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                android.os.SystemClock.sleep(800);
                return;
            }
            android.os.SystemClock.sleep(250);
        }
        fail("QCF page was NOT rendered in real Android for "+label);
    }

    static void saveScreenshot(String name) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        android.os.SystemClock.sleep(900); // allow WebView/GPU frame to reach the display
        android.app.UiAutomation automation=InstrumentationRegistry.getInstrumentation().getUiAutomation();
        String target=InstrumentationRegistry.getInstrumentation().getTargetContext().getPackageName();
        boolean ready=false;
        for(int attempt=0;attempt<12;attempt++){
            android.view.accessibility.AccessibilityNodeInfo root=automation.getRootInActiveWindow();
            if(root!=null){
                try{
                    // Only remove the independently failing emulator launcher, never
                    // suppress an ANR or crash of the application under test.
                    if(!root.findAccessibilityNodeInfosByText("Pixel Launcher isn't responding").isEmpty()
                            && !target.contentEquals(root.getPackageName()==null?"":root.getPackageName())){
                        try(android.os.ParcelFileDescriptor.AutoCloseInputStream in=
                                new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                                    automation.executeShellCommand("am force-stop com.google.android.apps.nexuslauncher"))){
                            byte[] drain=new byte[1024];while(in.read(drain)!=-1){}
                        }catch(java.io.IOException e){throw new AssertionError("Cannot dismiss emulator launcher failure",e);}
                        android.util.Log.w("HaafidhPublicQA","Removed unrelated Pixel Launcher ANR before "+name);
                    }else if(target.contentEquals(root.getPackageName()==null?"":root.getPackageName())){
                        ready=true;break;
                    }
                }finally{root.recycle();}
            }
            android.os.SystemClock.sleep(350);
        }
        assertTrue("Screenshot blocked by non-Haafidh foreground window: "+name,ready);
        android.graphics.Bitmap image=automation.takeScreenshot();
        assertNotNull("Cannot capture Android UI screenshot "+name,image);
        Context context=ApplicationProvider.getApplicationContext();
        java.io.File base=context.getExternalFilesDir(null);
        assertNotNull("Android external audit dir unavailable",base);
        try(java.io.FileOutputStream output=new java.io.FileOutputStream(new java.io.File(base,name))) {
            assertTrue("PNG encoding failed",image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,output));
        } catch(java.io.IOException error) {
            throw new AssertionError("Cannot save "+name,error);
        } finally {
            image.recycle();
        }
    }

    @Test public void weeklyProgramAndFreeMemStayUsableWithoutEngineCredit() {
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity->{
                TextView selector=(TextView)reflect(activity,"dashboardTitle");
                assertNotNull(selector);
                assertEquals("Voir le calendrier sur sept jours",
                    selector.getContentDescription().toString());
                try {
                    java.lang.reflect.Method show=MainActivity.class.getDeclaredMethod("showParcours");
                    show.setAccessible(true);
                    show.invoke(activity);
                }catch(ReflectiveOperationException error) {throw new AssertionError(error);}
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            saveScreenshot("audit-programme-choix.png");
            scenario.onActivity(activity->{
                TextView selector=(TextView)reflect(activity,"dashboardTitle");
                assertTrue("Weekly mode selector must be clickable",selector.isClickable());
                selector.performClick();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            saveScreenshot("audit-calendrier-dialogue.png");
            scenario.onActivity(activity->{
                assertFalse("Calendar must not close MainActivity",activity.isFinishing());
                // The program selector moved to the Parcours control; the
                // dashboardTitle now explicitly opens the 7-day calendar.
                // Invoke the real new menu rather than asserting the old label.
                invoke(activity,"chooseWeeklyProgram");
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            saveScreenshot("audit-programme-dialogue.png");
        }

        Context context=ApplicationProvider.getApplicationContext();
        android.content.SharedPreferences freeState=context.getSharedPreferences(
            "free_mem_preview",Context.MODE_PRIVATE);
        java.util.Map<String,?> originalFree=new java.util.HashMap<>(freeState.getAll());
        try {
            assertTrue(freeState.edit().clear().commit());
            try(ActivityScenario<FreeMemActivity> free=ActivityScenario.launch(FreeMemActivity.class)) {
                awaitMushafPage(free,"mushaf","Mémorisation libre avant sélection");
                java.util.concurrent.atomic.AtomicReference<java.util.Map<String,?>> hifzBefore=
                    new java.util.concurrent.atomic.AtomicReference<>();
                free.onActivity(activity->{
                    TextView caption=(TextView)reflect(activity,"selection");
                    assertEquals("La légende doit pouvoir occuper deux lignes",2,caption.getMaxLines());
                    @SuppressWarnings("unchecked")
                    List<android.widget.Button> masks=(List<android.widget.Button>)reflect(activity,"maskButtons");
                    assertEquals(5,masks.size());
                    for(android.widget.Button button:masks) {
                        assertTrue("Masque trop étroit",button.getMinimumWidth()>=Ui.dp(activity,48));
                        assertTrue("Masque trop bas",button.getMinimumHeight()>=Ui.dp(activity,48));
                    }
                    hifzBefore.set(new java.util.HashMap<>(activity.getSharedPreferences(
                        "quran_hifz_preview_v1",Context.MODE_PRIVATE).getAll()));
                });
                saveScreenshot("audit-cp04-memo-libre-avant.png");

                free.onActivity(activity->{
                    activity.onVerseTap(new VerseRef(1,1));
                    activity.onVerseTap(new VerseRef(1,2));
                    @SuppressWarnings("unchecked")
                    List<android.widget.Button> masks=(List<android.widget.Button>)reflect(activity,"maskButtons");
                    assertTrue(masks.get(3).performClick()); // 75 %
                    View add=viewByDescription(activity.findViewById(android.R.id.content),
                        "Ajouter une répétition");
                    assertNotNull(add);
                    assertTrue(add.performClick());
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                saveScreenshot("audit-cp04-memo-libre-apres.png");
                free.recreate();
                awaitMushafPage(free,"mushaf","Mémorisation libre reprise");
                free.onActivity(activity->{
                    assertEquals(75,((Integer)reflect(activity,"mask")).intValue());
                    assertEquals(1,((Integer)reflect(activity,"count")).intValue());
                    assertEquals(new VerseRef(1,1),reflect(activity,"start"));
                    assertEquals(new VerseRef(1,2),reflect(activity,"end"));
                    assertEquals("Mémorisation libre ne doit écrire aucun état Hifz",
                        hifzBefore.get(),new java.util.HashMap<>(activity.getSharedPreferences(
                            "quran_hifz_preview_v1",Context.MODE_PRIVATE).getAll()));
                });
            }
        } finally {
            android.content.SharedPreferences.Editor restore=freeState.edit().clear();
            for(java.util.Map.Entry<String,?> entry:originalFree.entrySet()) {
                Object value=entry.getValue();String key=entry.getKey();
                if(value instanceof String)restore.putString(key,(String)value);
                else if(value instanceof Integer)restore.putInt(key,(Integer)value);
                else if(value instanceof Long)restore.putLong(key,(Long)value);
                else if(value instanceof Boolean)restore.putBoolean(key,(Boolean)value);
                else if(value instanceof Float)restore.putFloat(key,(Float)value);
                else throw new AssertionError("Unknown free-memory state type: "+key);
            }
            assertTrue(restore.commit());
        }
    }

    static Object reflect(Object owner,String name) {
        try {
            Field f=owner.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(owner);
        } catch(Exception x) {throw new AssertionError("Cannot inspect runtime view "+name,x);}
    }

    private static void invoke(Object owner,String name) {
        try {
            Method method=owner.getClass().getDeclaredMethod(name);
            method.setAccessible(true);
            method.invoke(owner);
        } catch(Exception x) {throw new AssertionError("Cannot invoke runtime action "+name,x);}
    }

    private static View viewByDescription(View node,String description) {
        CharSequence current=node.getContentDescription();
        if(current!=null&&description.contentEquals(current))return node;
        if(node instanceof android.view.ViewGroup) {
            android.view.ViewGroup group=(android.view.ViewGroup)node;
            for(int i=0;i<group.getChildCount();i++) {
                View found=viewByDescription(group.getChildAt(i),description);
                if(found!=null)return found;
            }
        }
        return null;
    }

    private static String resumedActivityName() {
        java.util.concurrent.atomic.AtomicReference<String> name=
            new java.util.concurrent.atomic.AtomicReference<>("");
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            java.util.Collection<android.app.Activity> resumed=
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED);
            if(!resumed.isEmpty()) name.set(resumed.iterator().next().getClass().getName());
        });
        return name.get();
    }
}
