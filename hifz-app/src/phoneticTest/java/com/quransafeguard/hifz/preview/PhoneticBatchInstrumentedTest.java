package com.quransafeguard.hifz.preview;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.json.JSONObject;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

public final class PhoneticBatchInstrumentedTest {
    @Test public void realOfflinePublicRecitationThroughSeparateProcess()throws Exception{
        JSONObject control=analyse("002110.wav");
        assertFalse("Correct reference produced a supported substitution",containsTargetFamily(control,false));
        JSONObject edited=analyse("002110-substitution.wav");
        assertTrue("Expected substitution not localized at 2:110 word 16",containsTargetFamily(edited,true));
    }

    private static boolean containsTargetFamily(JSONObject result,boolean exact)throws Exception{
        org.json.JSONArray errors=result.getJSONArray("errors");
        for(int i=0;i<errors.length();i++){
            JSONObject e=errors.getJSONObject(i);
            if(!"normal".equals(e.optString("type"))||!"replace".equals(e.optString("operation")))continue;
            String expected=e.optString("expected"),predicted=e.optString("predicted");
            boolean family=(expected.equals("تَ")&&predicted.equals("يَ"))||(expected.equals("يَ")&&predicted.equals("تَ"))
                ||(expected.equals("ت")&&predicted.equals("ي"))||(expected.equals("ي")&&predicted.equals("ت"));
            if(family&&(!exact||(e.optInt("surah")==2&&e.optInt("ayah")==110&&e.optInt("word")==16)))return true;
        }
        return false;
    }

    private JSONObject analyse(String asset)throws Exception{
        android.app.Instrumentation instrument=InstrumentationRegistry.getInstrumentation();
        Context app=instrument.getTargetContext();
        File wav=File.createTempFile("public-phonetic-",".wav",app.getCacheDir());
        try{
            try(InputStream in=instrument.getContext().getAssets().open(asset);FileOutputStream out=new FileOutputStream(wav)){
                byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
            }
            CountDownLatch done=new CountDownLatch(1);
            AtomicReference<JSONObject> result=new AtomicReference<>();
            AtomicReference<String> error=new AtomicReference<>();
            AtomicReference<PhoneticBatchClient> owner=new AtomicReference<>();
            instrument.runOnMainSync(()->{
                PhoneticBatchClient c=new PhoneticBatchClient(app);owner.set(c);
                c.analyse(wav,17,new int[]{2,110},new PhoneticBatchClient.Callback(){
                    public void success(JSONObject r){result.set(r);done.countDown();}
                    public void unavailable(String code){error.set(code);done.countDown();}
                });
            });
            try{
                assertTrue("Worker deadline",done.await(190,TimeUnit.SECONDS));
                assertNull(error.get(),error.get());
                JSONObject actual=result.get();assertNotNull(actual);
                assertEquals(17,actual.getInt("page"));
                assertTrue("Official engine failed to recognize public reference",actual.getBoolean("hasMatch"));
                assertNotNull(actual.getJSONArray("errors"));
                assertTrue(actual.getLong("elapsedMs")>=0);
                // A result is not a learning receipt or a phonetic category qualification.
                System.out.println("PHONETIC_ANDROID_REAL fixture="+asset+" elapsedMs="+actual.getLong("elapsedMs"));
                return actual;
            }finally{instrument.runOnMainSync(()->owner.get().close());}
        }finally{assertTrue(wav.delete());}
    }
}
