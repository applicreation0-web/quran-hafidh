package com.quransafeguard.hifz.preview;
import java.nio.file.*;
import org.junit.Test;
import static org.junit.Assert.*;
public final class ApprovedCommandBarContractTest {
    private String read(String p)throws Exception{
        Path f=Paths.get("hifz-app/src/main/"+p);
        if(!Files.exists(f))f=Paths.get("src/main/"+p);
        if(!Files.exists(f))f=Paths.get("..","hifz-app/src/main/"+p);
        return Files.readString(f);
    }
    private String java(String n)throws Exception{return read("java/com/quransafeguard/hifz/preview/"+n+".java");}
    @Test public void confirmedRolesAndPhysicalOrder()throws Exception{
        String s=java("HifzSessionActivity"),r=java("StudyReaderActivity");
        assertTrue(s.contains("ic_ui_voice_aid,getString(R.string.voice_assistance)"));
        assertTrue(s.contains("ic_ui_voice_report,getString(R.string.voice_report)"));
        assertTrue(r.contains("ic_ui_voice_report,getString(R.string.voice_report)"));
        assertFalse(r.contains("ic_ui_revision,getString(R.string.voice_report)"));
        String order=s.substring(s.indexOf("private void updateMurajaahActions()"),s.indexOf("private int murajaahSegmentIndexForPage"));
        int next=order.indexOf("ic_ui_jump_next"),aid=order.indexOf("actions.addView(activeVoiceActions)"),eye=order.indexOf("ic_ui_reveal"),check=order.indexOf("ic_ui_validate"),prev=order.indexOf("ic_ui_jump_prev");
        assertTrue(next>=0&&next<aid&&aid<eye&&eye<check&&check<prev);
        assertTrue(s.contains("actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR)"));
        assertTrue(read("res/drawable/ic_ui_jump_next.xml").contains("Lucide arrow-left-to-line"));
        assertTrue(read("res/drawable/ic_ui_jump_prev.xml").contains("Lucide arrow-right-to-line"));
        assertTrue(read("res/drawable/ic_ui_semantic_anchor.xml").contains("Lucide key-round"));
        // Fresh single-passage capture must still open directly; only the explicitly
        // selected recovery entry can restore previously observed display evidence.
        assertTrue(r.contains("if(starts.size()==1){startReadingVoice(route,starts.get(0),folio,false);return;}"));
        assertTrue(r.contains("startReadingVoice(route,starts.get(index),folio,recovered>=0&&index==0);"));
        assertTrue(r.contains("if(recover&&(saved==null||saved.resumeIndex(route,folio)!=index))"));
        assertTrue(java("OfflineTilawa").contains("record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING"));
        assertTrue(java("CapHifzPanel").contains("SettingsActivity.EXTRA_JOKER,true"));
        assertTrue(java("SettingsActivity").contains("jokerRow.post(()->showJokerSettings(jokerRow))"));
    }
}
