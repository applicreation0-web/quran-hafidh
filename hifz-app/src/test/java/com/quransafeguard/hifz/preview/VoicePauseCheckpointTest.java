package com.quransafeguard.hifz.preview;
import org.junit.Test;
import org.json.*;
import java.util.*;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.Word;

public final class VoicePauseCheckpointTest {
    @Test public void checkpointPreservesExactlyRevealedWordsAcrossPages()throws Exception{
        Map<Integer,List<WordGeometryRepository.WordBox>> pages=new TreeMap<>();
        List<String> keys=new ArrayList<>();
        for(int p=2;p<=21;p++){
            List<WordGeometryRepository.WordBox> boxes=new ArrayList<>();
            for(int w=1;w<=5;w++){
                String key="2:"+(p-1)+":"+w;
                keys.add(key);boxes.add(new WordGeometryRepository.WordBox(key,0,0,1,1));
            }
            pages.put(p,boxes);
        }
        VoiceWordScope scope=VoiceWordScope.freeze(pages,keys);
        List<Word> selected=new ArrayList<>();
        for(int i=0;i<scope.words().size();i+=3)selected.add(scope.words().get(i));
        VoicePauseCheckpoint saved=VoicePauseCheckpoint.capture(scope,selected,scope.words().get(4));
        VoicePauseCheckpoint restored=VoicePauseCheckpoint.decode(saved.encode());
        assertEquals(selected,restored.revealed);
        assertEquals(scope.words().get(4),restored.last);
        assertNotEquals(selected.get(selected.size()-1),restored.last);
        assertEquals(3,restored.encode().length());
    }
    @Test public void recoveryRestartsContainingVerseOnlyInSameFolioAndAllowedRoute()throws Exception{
        JSONArray a=new JSONArray().put(new JSONArray().put(17).put(2).put(110).put(16));
        VoicePauseCheckpoint legacy=VoicePauseCheckpoint.decode(new JSONObject().put("version",1).put("revealed",a));
        assertNull("Legacy display state is not a recognition anchor",legacy.last);
        VoicePauseCheckpoint saved=VoicePauseCheckpoint.decode(new JSONObject().put("version",2).put("revealed",a).put("anchor",a.getJSONArray(0)));
        com.quransafeguard.hifz.core.VerseRef prior=new com.quransafeguard.hifz.core.VerseRef(2,109),
            current=new com.quransafeguard.hifz.core.VerseRef(2,110),next=new com.quransafeguard.hifz.core.VerseRef(2,111);
        assertEquals(1,saved.resumeIndex(Arrays.asList(prior,current,next),17));
        assertEquals(-1,saved.resumeIndex(Arrays.asList(prior,next),17));
        assertEquals(-1,saved.resumeIndex(Arrays.asList(prior,current,next),18));
    }
    @Test public void emptyStateDoesNotInventProgress()throws Exception{
        VoicePauseCheckpoint restored=VoicePauseCheckpoint.decode(new JSONObject().put("version",1).put("revealed",new JSONArray()));
        assertNull(restored.last);assertTrue(restored.revealed.isEmpty());
    }
    @Test(expected=JSONException.class) public void duplicatedWordRejected()throws Exception{
        JSONArray word=new JSONArray().put(2).put(2).put(1).put(1);
        VoicePauseCheckpoint.decode(new JSONObject().put("version",1).put("revealed",new JSONArray().put(word).put(word)));
    }
}
