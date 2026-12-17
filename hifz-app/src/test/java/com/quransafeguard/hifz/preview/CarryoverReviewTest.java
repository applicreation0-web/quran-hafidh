package com.quransafeguard.hifz.preview;

import java.util.Collections;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CarryoverReviewTest {
    @Test public void rereadRejectsOnlySelectedNativeErrorsOnTheTarget() throws Exception {
        VoiceWordScope scope=VoiceWordScope.freeze(
            Collections.singletonMap(1,Collections.singletonList(
                new WordGeometryRepository.WordBox("1:1:1",0,0,1,1))),
            Collections.singleton("1:1:1"));
        RecitationJournal.Word target=scope.resolve(1,1,1);
        JSONObject row=new JSONObject().put("verdict","tajweedWarning")
            .put("sourceWordIndex",0)
            .put("location",new JSONObject().put("surah",1).put("ayah",1).put("word",1));
        JSONObject batch=new JSONObject().put("diagnostics",new JSONArray().put(row));
        row.put("errors",new JSONArray().put(new JSONObject().put("category","tajweed").put("operation","replace")));
        assertTrue(CarryoverReview.acceptsRetry(scope,batch,target,false));
        assertFalse(CarryoverReview.acceptsRetry(scope,batch,target,true));
        row.put("errors",new JSONArray().put(new JSONObject().put("category","tashkeel").put("operation","replace")
            .put("expectedPh","a").put("predictedPh","u")));
        assertFalse(CarryoverReview.acceptsRetry(scope,batch,target,false));
        row.put("errors",new JSONArray().put(new JSONObject().put("category","tashkeel").put("operation","replace")
            .put("expectedPh","aa").put("predictedPh","uu")));
        assertTrue(CarryoverReview.acceptsRetry(scope,batch,target,false));
        assertFalse(CarryoverReview.acceptsRetry(scope,batch,target,true));
        row.put("verdict","skipped");
        assertFalse(CarryoverReview.acceptsRetry(scope,batch,target,false));
    }
}
