package com.quransafeguard.hifz.preview;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class VoiceErgonomicsContractTest {
    private String read(String path)throws Exception{
        Path p=Paths.get("src/main/"+path);
        if(!Files.exists(p))p=Paths.get("hifz-app").resolve(p);
        return Files.readString(p);
    }
    private String java(String name)throws Exception{
        return read("java/com/quransafeguard/hifz/preview/"+name+".java");
    }
    @Test public void preserveSingleLineAndProgressOnNarrowScreens()throws Exception{
        String s=java("HifzSessionActivity"),r=java("StudyReaderActivity"),u=java("Ui");
        // No voice controls in the progress header on ANY display profile.
        assertFalse(s.contains("meta.addView(voiceActions)"));
        assertTrue(s.contains("if(activeVoiceActions==null&&voiceActions.getChildCount()>0)controlBar.addView(voiceActions)"));
        assertTrue(s.contains("if(active && activeVoiceActions!=null)actions.addView(activeVoiceActions)"));
        assertTrue(s.contains("R.drawable.ic_ui_hide_page"));
        assertTrue(r.contains("freeActiveMaskButton=Ui.iconButton(this,R.drawable.ic_ui_revision"));
        assertTrue(r.contains("freeActiveMaskButton.setVisibility(View.VISIBLE)"));
        assertTrue(s.contains("Ui.readerActionStrip(this, controlBar)"));
        assertTrue(r.contains("Ui.readerActionStrip(this, readerActions)"));
        assertTrue(u.contains("DisplayLayout.MIN_TOUCH_DP"));
        assertTrue(s.contains("Ui.setIconDescription(voiceMicButton,getString(recording?R.string.voice_finish:R.string.voice_microphone))"));
        assertTrue(r.contains("Ui.setIconDescription(readingMic,getString(recording?(BuildConfig.PHONETIC_ENABLED?R.string.voice_finish:R.string.voice_pause_action):R.string.voice_microphone))"));
        assertTrue(java("VoiceQuickReview").contains("boolean visible=busy||count>0"));
        assertTrue(r.contains("ActiveVoicePassage.readingRoute(geometry,folio)"));
        assertTrue(r.contains("followReadingVoicePage()"));
        assertTrue(r.contains("mushaf.setVoiceWordBoxes(page,boxes)"));
        String report=java("VoiceReviewDialog");
        assertTrue(report.contains("TextUtils.join(\", \",t.observedPages)"));
        assertTrue(report.contains("R.string.voice_recording_unevaluated"));
        assertFalse(report.contains("observedPages.stream().min"));
    }
    private Map<String,List<String>> resources(String dir)throws Exception{
        String xml=read("res/"+dir+"/voice_strings.xml");
        Matcher m=Pattern.compile("<string name=\"([^\"]+)\">([^<]*)</string>").matcher(xml);
        Map<String,List<String>> out=new TreeMap<>();
        while(m.find()){
            String key=m.group(1),value=m.group(2);
            assertFalse(key,value.trim().isEmpty());
            Matcher params=Pattern.compile("%[0-9]+\\$[ds]").matcher(value);
            List<String> args=new ArrayList<>();
            while(params.find())args.add(params.group());
            Collections.sort(args);
            assertNull("Duplicate "+key,out.put(key,args));
        }
        return out;
    }
    @Test public void allThreeLanguagesHaveIdenticalVoiceKeysAndFormatArguments()throws Exception{
        Map<String,List<String>> fr=resources("values");
        assertTrue(fr.size()>30);
        assertEquals(fr,resources("values-en"));
        assertEquals(fr,resources("values-wo"));
    }
}
