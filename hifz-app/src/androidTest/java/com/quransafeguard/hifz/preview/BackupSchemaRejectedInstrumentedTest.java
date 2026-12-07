package com.quransafeguard.hifz.preview;
import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import org.json.JSONObject;
import org.json.JSONException;
import org.junit.Test;
import java.util.LinkedHashMap;
import java.util.Map;
import static org.junit.Assert.*;

/** Isolated Android test installation only. */
public final class BackupSchemaRejectedInstrumentedTest {
 @Test public void malformedSchemasPreserveAllStoresAndJournal() throws Exception {
  Context context=ApplicationProvider.getApplicationContext();new HifzPrefs(context);new DashboardLedger(context);
  JSONObject backup=HifzBackup.export(context);
  String[] names={"quran_hifz_preview_v1","quran_hifz_dashboard_ledger_v1","quran_hifz_j10_v1",
    "hifz_preview_session_gates","free_mem_preview","quran_hifz_restore_journal_v1"};
  Map<String,Map<String,?>> before=new LinkedHashMap<>();
  for(String name:names)before.put(name,context.getSharedPreferences(name,0).getAll());
  for(int version:new int[]{1,2,3})for(Object[] schema:new Object[][]{
    {"s","6"},{"i",999},{"i",0},{"i",5.5},{"i","6"},{null,null}}){
   JSONObject corrupt=new JSONObject(backup.toString()).put("version",version);
   if(schema[0]==null)corrupt.getJSONObject("values").remove("schema");
   else corrupt.getJSONObject("values").put("schema",new JSONObject().put("t",schema[0]).put("v",schema[1]));
   assertThrows(JSONException.class,()->HifzBackup.restore(context,corrupt));
   for(String name:names)assertEquals(name,before.get(name),context.getSharedPreferences(name,0).getAll());
  }
  for (String key : new String[]{"programStartDate", "itqanCursor", "v6AcquiredCreditLineIds"}) {
   JSONObject partial = new JSONObject(backup.toString());
   partial.getJSONObject("values").remove(key);
   assertThrows(JSONException.class, () -> HifzBackup.restore(context, partial));
   for (String name : names) assertEquals(name, before.get(name), context.getSharedPreferences(name,0).getAll());
  }
  JSONObject incomplete = new JSONObject(backup.toString());
  incomplete.put("values", new JSONObject().put("schema", backup.getJSONObject("values").getJSONObject("schema")));
  assertThrows(JSONException.class, () -> HifzBackup.restore(context, incomplete));
  for (String name : names) assertEquals(name, before.get(name), context.getSharedPreferences(name,0).getAll());
  for(Object badVersion:new Object[]{"3",3.9,2.5,0,4,true,JSONObject.NULL}){
    JSONObject malformed=new JSONObject(backup.toString()).put("version",badVersion);
    assertThrows(JSONException.class,()->HifzBackup.restore(context,malformed));
    for(String name:names)assertEquals(name,before.get(name),context.getSharedPreferences(name,0).getAll());
  }
  for(Object[] invalid:new Object[][]{
    {"b","true"},{"i","12"},{"i",12.5},{"i",2147483648L},{"l",12.5},{"l","12"},
    {"f","1.5"},{"f",1e39},{"s",123},{"s",JSONObject.NULL},
    {"set",new org.json.JSONArray().put(1)},{"set",new org.json.JSONArray().put("x").put("x")}}){
   JSONObject malformed=new JSONObject(backup.toString());
   malformed.getJSONObject("values").put("sabqiLineCursor",
     new JSONObject().put("t",invalid[0]).put("v",invalid[1]));
   assertThrows(JSONException.class,()->HifzBackup.restore(context,malformed));
   for(String name:names)assertEquals(name,before.get(name),context.getSharedPreferences(name,0).getAll());
  }
  for(String badKey:new String[]{"unexpected","mask"}){
    JSONObject malformed=new JSONObject(backup.toString());
    if("mask".equals(badKey))malformed.getJSONObject("free_mem")
      .put("mask",new JSONObject().put("t","i").put("v",99));
    else malformed.getJSONObject("free_mem")
      .put("unexpected",new JSONObject().put("t","s").put("v","invalid"));
    assertThrows(JSONException.class,()->HifzBackup.restore(context,malformed));
    for(String name:names)assertEquals(name,before.get(name),context.getSharedPreferences(name,0).getAll());
  }
  String aidPrefix=ActiveAidSession.PREFIX;
  String validKey=aidPrefix+"active|2026-12-07|MORNING";
  RecitationJournal.Word word=new RecitationJournal.Word(2,2,1,1);
  RecitationJournal.Event wrongSession=RecitationJournal.Event.exposure("wrong-id",
    "active|2026-12-06|MORNING",java.time.Instant.parse("2026-12-07T06:00:00Z"),word);
  RecitationJournal.Event wrongIdentity=RecitationJournal.Event.exposure("wrong-id",
    "active|2026-12-07|MORNING",java.time.Instant.parse("2026-12-07T06:00:00Z"),word);
  for(String[] bad:new String[][]{
    {aidPrefix+"active|invalid|MORNING",""},
    {validKey,"not-json"},
    {validKey,RecitationJournalStore.encode(java.util.Collections.singletonList(wrongSession))},
    {validKey,RecitationJournalStore.encode(java.util.Collections.singletonList(wrongIdentity))}
  }){
   JSONObject malformed=new JSONObject(backup.toString());
   malformed.getJSONObject("values").put(bad[0],new JSONObject().put("t","s").put("v",bad[1]));
   assertThrows(JSONException.class,()->HifzBackup.restore(context,malformed));
   for(String name:names)assertEquals(name,before.get(name),context.getSharedPreferences(name,0).getAll());
  }
  assertEquals(PreviewConfig.SCHEMA_VERSION,context.getSharedPreferences(names[0],0).getInt("schema",0));
  String revision=HifzBackup.restoreRevision(context);
  assertEquals(revision,HifzBackup.restoreRevision(context));
  try {
   android.content.SharedPreferences freeMemory=context.getSharedPreferences(names[4],0);
   assertTrue(freeMemory.edit().putInt("page",freeMemory.getInt("page",1)==604?1:604).commit());
   Map<String,?> localProgress=freeMemory.getAll();
   assertThrows(HifzBackup.RestoreConflict.class,()->HifzBackup.restore(context,backup,revision));
   assertEquals(localProgress,context.getSharedPreferences(names[4],0).getAll());
   assertEquals(before.get(names[5]),context.getSharedPreferences(names[5],0).getAll());
  } finally {
   HifzBackup.restore(context,backup,HifzBackup.restoreRevision(context));
  }
  for(String name:names)assertEquals(name,before.get(name),context.getSharedPreferences(name,0).getAll());
  // Even a direct call to the durable timed-review completion cannot credit a Joker day.
  java.time.LocalDate jokerDay=java.time.LocalDate.of(2026,12,7);
  try{
   HifzClock.setClockForTests(java.time.Clock.fixed(jokerDay.atTime(6,0).toInstant(java.time.ZoneOffset.UTC),java.time.ZoneOffset.UTC));
   HifzPrefs prefs=new HifzPrefs(context);
   assertTrue(prefs.reserveJoker(jokerDay));
   Map<String,?> frozen=context.getSharedPreferences(names[0],0).getAll();
   assertFalse(prefs.completeSabqiTodayReview(jokerDay.toString(),"Joker must not credit"));
   assertEquals(frozen,context.getSharedPreferences(names[0],0).getAll());
   assertFalse(JokerSessionPolicy.suspended(HifzSessionActivity.MURAJAAH_ACTIVE));
   assertFalse(JokerSessionPolicy.suspended(HifzSessionActivity.MURAJAAH));
   HifzClock.setClockForTests(java.time.Clock.fixed(jokerDay.plusWeeks(1).atTime(6,0).toInstant(java.time.ZoneOffset.UTC),java.time.ZoneOffset.UTC));
   assertFalse(prefs.isJoker(HifzClock.today()));
   assertTrue(prefs.completeSabqiTodayReview(jokerDay.plusWeeks(1).toString(),"Normal review"));
  }finally{
   HifzClock.resetClockForTests();
   HifzBackup.restore(context,backup);
  }
 }
 @Test public void variedValidBackupsRoundTripTwiceWithoutChangingOtherStores() throws Exception {
  Context context=ApplicationProvider.getApplicationContext();
  new HifzPrefs(context);new DashboardLedger(context);
  JSONObject original=HifzBackup.export(context);
  String[] sections={"values","dashboard","j10","legacy_gates","free_mem"};
  int[] budgets={0,30,40,45,60,70};
  java.util.Random random=new java.util.Random(640206L);
  try {
   for(int n=0;n<24;n++){
    JSONObject fixture=new JSONObject(original.toString());
    fixture.getJSONObject("values").put(HifzPrefs.UNIVERSAL_REVIEW_MINUTES,
      new JSONObject().put("t","i").put("v",budgets[n%budgets.length]));
    fixture.getJSONObject("free_mem").put("page",
      new JSONObject().put("t","i").put("v",1+random.nextInt(604)));
    HifzBackup.restore(context,fixture);
    JSONObject first=HifzBackup.export(context);
    HifzBackup.restore(context,new JSONObject(first.toString()));
    JSONObject second=HifzBackup.export(context);
    for(String section:sections){
     assertEquals(section,first.getJSONObject(section).toString(),second.getJSONObject(section).toString());
     if(!section.equals("values") && !section.equals("free_mem") && !section.equals("dashboard"))
      assertEquals(section,original.getJSONObject(section).toString(),second.getJSONObject(section).toString());
    }
    assertEquals(budgets[n%budgets.length],second.getJSONObject("values")
      .getJSONObject(HifzPrefs.UNIVERSAL_REVIEW_MINUTES).getInt("v"));
   }
  } finally { HifzBackup.restore(context,original); }
 }
 @Test public void backupImportLimitsRejectOversizedInputWithoutChangingProgress() throws Exception {
  byte[] exact=new byte[16*1024*1024];
  byte[] oversized=new byte[16*1024*1024+1];
  assertEquals(exact.length,SettingsActivity.readBoundedBackup(new java.io.ByteArrayInputStream(exact)).length);
  assertThrows(java.io.IOException.class,()->SettingsActivity.readBoundedBackup(new java.io.ByteArrayInputStream(oversized)));
  assertThrows(java.io.IOException.class,()->SettingsActivity.readBoundedBackup(null));
  java.nio.charset.Charset utf8=java.nio.charset.StandardCharsets.UTF_8;
  assertEquals("ë ñ ŋ à",SettingsActivity.decodeBackup("{\"note\":\"ë ñ ŋ à\"}".getBytes(utf8)).getString("note"));
  byte[] corrupt=new byte[]{123,34,120,34,58,34,(byte)0xc3,34,125};
  assertThrows(java.io.IOException.class,()->SettingsActivity.decodeBackup(corrupt));
  assertThrows(JSONException.class,()->SettingsActivity.decodeBackup("{} {}".getBytes(utf8)));
  assertThrows(JSONException.class,()->SettingsActivity.decodeBackup("[]".getBytes(utf8)));
  assertThrows(JSONException.class,()->SettingsActivity.decodeBackup(
      "{\"values\":{},\"values\":{\"schema\":6}}".getBytes(utf8)));
  assertThrows(JSONException.class,()->SettingsActivity.decodeBackup(
      "{\"values\":{\"schema\":6,\"\\u0073chema\":7}}".getBytes(utf8)));
  assertThrows(JSONException.class,()->SettingsActivity.decodeBackup(("{}" + (char) 0 + "{}").getBytes(utf8)));
 }
}
