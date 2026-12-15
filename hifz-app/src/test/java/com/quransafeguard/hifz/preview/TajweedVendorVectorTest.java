package com.quransafeguard.hifz.preview;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Official offline vector parity for the CTC sites (steps 1–9).
 * Separate from the later whole-take/live, word, timing and tajweed checks.
 */
public class TajweedVendorVectorTest {
    private static int[] ints(JSONArray a)throws Exception{
        int[] out=new int[a.length()];
        for(int i=0;i<out.length;i++)out[i]=a.getInt(i);
        return out;
    }
    private static float[] values(JSONObject h)throws Exception{
        byte[] raw=Base64.getDecoder().decode(h.getString("float32le_base64"));
        assertEquals(h.getInt("frames")*h.getInt("classes")*4,raw.length);
        float[] out=new float[raw.length/4];
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(out);
        return out;
    }
    static final class Cal implements TajweedOfficialSiteCheck.Calibration {
        final JSONObject root;
        Cal(JSONObject root){this.root=root;}
        JSONObject context(String c){return root.optJSONObject("contexts").optJSONObject(c);}
        JSONObject site(String c,String r){return context(c).optJSONObject("sites").optJSONObject(r);}
        public String status(String c,String r){return site(c,r).optString("status");}
        public Double threshold(String c,String r,String p){return site(c,r).optJSONObject("thresholds").optDouble(p,Double.NaN);}
        public double weight(String c,String r){JSONObject a=context(c).optJSONObject("fusion").optJSONObject("a");return a.optDouble(r,a.optDouble("default"));}
        public double clipMin(String c){return context(c).optJSONObject("fusion").optJSONArray("clip").optDouble(0);}
        public double clipMax(String c){return context(c).optJSONObject("fusion").optJSONArray("clip").optDouble(1);}
        public List<String> classes(){List<String> out=new ArrayList<>();JSONArray a=root.optJSONArray("classes");for(int i=0;i<a.length();i++)out.add(a.optString(i));return out;}
    }
    @Test public void officialDefaultValidatedSiteParity()throws Exception{
        String file=System.getenv("HAAFIDH_V4_VECTOR_FILE");
        org.junit.Assume.assumeTrue("Official vectors supplied by SDK qualification",file!=null);
        JSONObject vector=new JSONObject(new String(Files.readAllBytes(Paths.get(file)),java.nio.charset.StandardCharsets.UTF_8));
        Object calibration=vector.get("calibration");
        Cal cal=new Cal(calibration instanceof JSONObject?(JSONObject)calibration:new JSONObject(calibration.toString()));
        JSONArray cases=vector.getJSONArray("cases");
        int compared=0,skipped=0;
        for(int i=0;i<cases.length();i++){
            JSONObject row=cases.getJSONObject(i);
            // Base validated policy only: probes changing calibration or opting into
            // experimental signals are deliberately outside this test's claim.
            if(row.opt("calibration_changes")!=null&&!row.isNull("calibration_changes")
                &&!row.opt("calibration_changes").toString().matches("\\[\\]|\\{\\}")){skipped++;continue;}
            if(row.optJSONArray("opt_in")!=null&&row.optJSONArray("opt_in").length()>0){skipped++;continue;}
            JSONObject heads=row.optJSONObject("heads");
            if(heads==null){skipped++;continue;}
            JSONObject a=heads.getJSONObject("log_probs"),b=heads.getJSONObject("inter1_log_probs");
            String ctx=row.getString("context");
            List<TajweedOfficialSiteCheck.SiteResult> actual=TajweedOfficialSiteCheck.evaluate(
                values(a),a.getInt("frames"),values(b),b.getInt("frames"),
                ints(row.getJSONArray("path")),ints(row.getJSONArray("path_word")),cal,ctx);
            JSONArray expected=row.getJSONArray("sites");
            assertEquals(expected.length(),actual.size());
            for(int j=0;j<expected.length();j++){
                JSONObject site=expected.getJSONObject(j);
                TajweedOfficialSiteCheck.SiteResult found=actual.get(j);
                assertEquals(site.getInt("i"),found.index);
                assertEquals(site.getInt("word"),found.word);
                JSONObject classes=site.getJSONObject("classes");
                for(String rule:found.classes.keySet()){
                    JSONObject e=classes.getJSONObject(rule);
                    TajweedOfficialSiteCheck.Evidence got=found.classes.get(rule);
                    assertEquals(e.getDouble("fused"),got.fused,0.001);
                    assertEquals(e.getDouble("llr_log_probs"),Math.max(-30,Math.min(30,got.llrA)),0.001);
                    assertEquals(e.getDouble("llr_inter1"),Math.max(-30,Math.min(30,got.llrB)),0.001);
                }
                for(TajweedCorrectionSensitivity preset:TajweedCorrectionSensitivity.values()){
                    TajweedOfficialSiteCheck.Evidence winner=found.winner(cal,ctx,preset);
                    JSONObject flag=site.getJSONObject("flagged").getJSONObject(preset.vendorKey);
                    assertEquals(flag.isNull("site_class")?null:flag.getString("site_class"),winner==null?null:winner.rule);
                }
                compared++;
            }
        }
        assertTrue("No official sites compared",compared>0);
        System.out.println("HAAFIDH_V4_OFFICIAL_SITE_PARITY sites="+compared+" casesNotCovered="+skipped);
    }
}
