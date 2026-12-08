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
        assertTrue(s.contains("boolean narrowVoiceHeader=Ui.windowWidthDp(this)<420"));
        assertTrue(s.contains("if(activeVoiceActions==null&&!narrowVoiceHeader&&voiceActions.getChildCount()>0)meta.addView(voiceActions)"));
        assertTrue(s.contains("if(activeVoiceActions==null&&narrowVoiceHeader&&voiceActions.getChildCount()>0)controlBar.addView(voiceActions)"));
        assertTrue(s.contains("Ui.readerActionStrip(this, controlBar)"));
        assertTrue(r.contains("Ui.readerActionStrip(this, readerActions)"));
        assertTrue(u.contains("DisplayLayout.MIN_TOUCH_DP"));
        assertTrue(s.contains("Ui.setIconDescription(voiceMicButton,getString(recording?R.string.voice_finish:R.string.voice_microphone))"));
        assertTrue(r.contains("Ui.setIconDescription(readingMic,getString(recording?R.string.voice_finish:R.string.voice_microphone))"));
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
