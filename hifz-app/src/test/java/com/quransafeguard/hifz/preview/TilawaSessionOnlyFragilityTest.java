package com.quransafeguard.hifz.preview;
import org.junit.Test;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import static org.junit.Assert.*;
import static com.quransafeguard.hifz.preview.RecitationJournal.*;
public final class TilawaSessionOnlyFragilityTest {
 @Test public void newVoiceEvidenceIsSessionScopedAndConfirmedHistoryRemains(){
  Instant t=Instant.parse("2026-12-09T10:00:00Z");
  Word w=new Word(2,2,1,1);
  Event r=Event.voice("r","active|2026-12-09|MORNING","ACTIVE_REVIEW",t,w,Category.WRONG_WORD,false,false).sessionOnlyVoice();
  Event uncertain=Event.voice("u",r.session,r.mode,t,w,Category.OMITTED_WORD,true,false).sessionOnlyVoice();
  Snapshot s=project(Arrays.asList(r,uncertain),t);
  assertEquals(0,s.unverified);
  assertTrue(FragilityHistory.pending(s).isEmpty());assertTrue(s.assistance.isEmpty());
  Event retained=Event.decision("d",r.session,r.mode,t.plusSeconds(1),r.id,Verdict.RETAINED);
  s=project(Arrays.asList(r,uncertain,retained),t.plusSeconds(2));
  assertEquals(Verdict.RETAINED,s.verdicts.get(r.id));
  assertEquals(Integer.valueOf(1),s.categories.get(Category.WRONG_WORD));
  assertEquals(1,FragilityHistory.build(s,t.plusSeconds(2),14,ZoneOffset.UTC).retained.size());
  assertTrue(s.assistance.isEmpty());assertTrue(FragilityHistory.pending(s).isEmpty());
  assertEquals(1,VoiceReviewDialog.tilawaPages(Arrays.asList(r,r,uncertain),s).size());
  assertEquals(2,VoiceReviewDialog.tilawaPages(Arrays.asList(r,r,uncertain),s).get(w.page).size());
  assertEquals(uncertain.id,VoiceReviewDialog.tilawaPages(Arrays.asList(r,uncertain),s).get(w.page).get(0).id);
  Event manual=Event.manual("m","manual","ACTIVE_REVIEW",t,w,Category.WRONG_WORD);
  assertFalse(project(Arrays.asList(r,retained,manual),t.plusSeconds(2)).assistance.isEmpty());
 }
}
