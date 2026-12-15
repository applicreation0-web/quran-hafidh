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
        Map<String,JSONObject> byId=new LinkedHashMap<>();
        for(int i=0;i<cases.length();i++){
            JSONObject row=cases.getJSONObject(i);
            assertNull("Duplicate case",byId.put(row.getString("id"),row));
        }
        double tolerance=vector.getJSONObject("tolerance").getDouble("llr");
        int compared=0,comparedTakes=0,reusedHeads=0,modifiedCalibration=0,optInCases=0;
        Map<String,Integer> requiresLiveHeads=new LinkedHashMap<>();
        for(JSONObject row:byId.values()){
            String id=row.getString("id"),ctx=row.getString("context");
            JSONObject heads=row.optJSONObject("heads");
            if(heads==null&&!row.isNull("heads_from")){
                JSONObject original=byId.get(row.getString("heads_from"));
                assertNotNull(id+" head source",original);
                assertEquals(id+" head source context",ctx,original.getString("context"));
                heads=original.getJSONObject("heads");
                reusedHeads++;
            }
            if(heads==null){
                // The vendor's non-default contexts require live CPU inference.
                assertNotEquals(id+" must supply frozen heads",cal.root.getString("default_context"),ctx);
                requiresLiveHeads.merge(ctx,1,Integer::sum);
                continue;
            }
            JSONObject changes=row.getJSONObject("calibration_changes");
            Cal caseCalibration=changes.length()==0?cal:new Cal(patchedCalibration(cal.root,changes));
            if(changes.length()>0)modifiedCalibration++;
            if(row.getJSONArray("opt_in").length()>0)optInCases++;
            JSONObject a=heads.getJSONObject("log_probs"),b=heads.getJSONObject("inter1_log_probs");
            List<TajweedOfficialSiteCheck.SiteResult> actual=TajweedOfficialSiteCheck.evaluate(
                values(a),a.getInt("frames"),values(b),b.getInt("frames"),
                ints(row.getJSONArray("path")),ints(row.getJSONArray("path_word")),caseCalibration,ctx);
            comparedTakes++;
            JSONArray expected=row.getJSONArray("sites");
            assertEquals(expected.length(),actual.size());
            for(int j=0;j<expected.length();j++){
                JSONObject site=expected.getJSONObject(j);
                TajweedOfficialSiteCheck.SiteResult found=actual.get(j);
                assertEquals(site.getInt("i"),found.index);
                assertEquals(site.getInt("word"),found.word);
                JSONObject classes=site.getJSONObject("classes");
                assertEquals(id+" site "+j+" classes",keys(classes),found.classes.keySet());
                for(String rule:found.classes.keySet()){
                    JSONObject e=classes.getJSONObject(rule);
                    TajweedOfficialSiteCheck.Evidence got=found.classes.get(rule);
                    String label=id+" site "+j+" "+rule;
                    assertArrayEquals(label+" alternative",ints(e.getJSONArray("alternative")),got.alternative);
                    assertEquals(label+" fused",e.getDouble("fused"),got.fused,tolerance);
                    assertEquals(label+" main",e.getDouble("llr_log_probs"),Math.max(-30,Math.min(30,got.llrA)),tolerance);
                    assertEquals(label+" inter1",e.getDouble("llr_inter1"),Math.max(-30,Math.min(30,got.llrB)),tolerance);
                }
                for(TajweedCorrectionSensitivity preset:TajweedCorrectionSensitivity.values()){
                    TajweedOfficialSiteCheck.Evidence winner=found.winner(caseCalibration,ctx,preset);
                    JSONObject flag=site.getJSONObject("flagged").getJSONObject(preset.vendorKey);
                    // Haafidh enables only the validated entries of the official list.
                    Set<String> flagged=new HashSet<>();
                    JSONArray enabled=flag.getJSONArray("classes");
                    for(int n=0;n<enabled.length();n++)flagged.add(enabled.getString(n));
                    String expectedWinner=null;
                    double largest=Double.NEGATIVE_INFINITY;
                    for(String rule:caseCalibration.classes()){
                        if(!classes.has(rule))continue;
                        boolean validated="validated".equals(caseCalibration.status(ctx,rule));
                        String label=id+" site "+j+" "+rule+" "+preset.vendorKey;
                        if(validated)assertEquals(label,flagged.contains(rule),
                            preset.evaluate(caseCalibration,ctx,rule,found.classes.get(rule).fused,true)
                                ==TajweedCorrectionSensitivity.Result.ABOVE_THRESHOLD);
                        if(!validated||!flagged.contains(rule))continue;
                        double fused=classes.getJSONObject(rule).getDouble("fused");
                        if(fused>largest){largest=fused;expectedWinner=rule;}
                    }
                    assertEquals(id+" site "+j+" "+preset.vendorKey,expectedWinner,winner==null?null:winner.rule);
                }
                compared++;
            }
        }
        assertTrue("No official sites compared",compared>0);
        assertTrue("No derived-vector coverage",reusedHeads>0&&modifiedCalibration>0&&optInCases>0);
        System.out.println("HAAFIDH_V4_OFFICIAL_SITE_PARITY sites="+compared+" takes="+comparedTakes
            +" reusedHeads="+reusedHeads+" modifiedCalibration="+modifiedCalibration
            +" optInCases="+optInCases+" requiresLiveHeads="+requiresLiveHeads);
    }

    private static Set<String> keys(JSONObject object){
        Set<String> result=new LinkedHashSet<>();
        Iterator<?> it=object.keys();
        while(it.hasNext())result.add((String)it.next());
        return result;
    }

    private static JSONObject patchedCalibration(JSONObject base,JSONObject changes)throws Exception{
        JSONObject result=new JSONObject(base.toString());
        for(String path:keys(changes)){
            String[] parts=path.split("\\.");
            JSONObject target=result;
            for(int i=0;i<parts.length-1;i++)target=target.getJSONObject(parts[i]);
            target.put(parts[parts.length-1],changes.get(path));
        }
        return result;
    }
}
