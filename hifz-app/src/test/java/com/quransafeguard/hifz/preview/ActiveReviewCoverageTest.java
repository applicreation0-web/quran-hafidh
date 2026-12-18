package com.quransafeguard.hifz.preview;

import com.quransafeguard.hifz.core.VerseRef;
import org.json.JSONObject;
import org.json.JSONException;
import org.junit.Test;
import java.util.Arrays;
import java.util.BitSet;
import static org.junit.Assert.*;

public final class ActiveReviewCoverageTest {
    @Test public void onlyConfirmedPrefixCountsAcrossGapsAndWraps(){
        VerseRef a=new VerseRef(114,5),b=new VerseRef(114,6),c=new VerseRef(2,1),d=new VerseRef(2,2);
        BitSet covered=ActiveReviewCoverage.through(Arrays.asList(a,b,c,d),c);
        assertEquals(3,covered.cardinality());
        assertTrue(covered.get(GeometryRepository.ordinal(a)));
        assertTrue(covered.get(GeometryRepository.ordinal(c)));
        assertFalse(covered.get(GeometryRepository.ordinal(d)));
        assertEquals(covered,ActiveReviewCoverage.decode(ActiveReviewCoverage.encode(covered)));
        assertEquals(Arrays.asList(a, b, c), ActiveReviewCoverage.restoreTraversal(
            ActiveReviewCoverage.encode(covered), a, c));
        assertTrue(ActiveReviewCoverage.restoreTraversal(null, a, c).isEmpty());
    }

    @Test(expected=IllegalArgumentException.class)
    public void outOfPlanEndpointIsRejected(){
        ActiveReviewCoverage.through(Arrays.asList(new VerseRef(2,1)),new VerseRef(2,2));
    }

    @Test public void repeatedSmallCorpusDoesNotInventExtraUniqueCoverage(){
        VerseRef a=new VerseRef(2,1),b=new VerseRef(2,2);
        assertEquals(2,ActiveReviewCoverage.through(Arrays.asList(a,b,a,b),b).cardinality());
    }

    @Test public void actualSecondEndpointSurvivesRestoreWithoutInventingCoverage(){
        VerseRef a=new VerseRef(2,94),b=new VerseRef(2,95),c=new VerseRef(2,96),d=new VerseRef(2,97);
        var traversal=Arrays.asList(a,b,c,a,b,c,d);
        String first=ActiveReviewCoverage.confirm(traversal,b,1);
        assertEquals(2,ActiveReviewCoverage.decode(first).cardinality());
        assertEquals(Arrays.asList(a,b),ActiveReviewCoverage.restoreTraversal(first,a,b));
        String second=ActiveReviewCoverage.confirm(traversal,b,4);
        assertEquals(3,ActiveReviewCoverage.decode(second).cardinality());
        assertFalse(ActiveReviewCoverage.decode(second).get(GeometryRepository.ordinal(d)));
        assertEquals(Arrays.asList(a,b,c,a,b),ActiveReviewCoverage.restoreTraversal(second,a,b));
    }

    @Test(expected=IllegalArgumentException.class)
    public void guessedOccurrenceOfDifferentVerseCannotValidate(){
        VerseRef a=new VerseRef(2,94),b=new VerseRef(2,95),c=new VerseRef(2,96);
        ActiveReviewCoverage.confirm(Arrays.asList(a,b,c,a,b),b,3);
    }

    @Test(expected=IllegalArgumentException.class)
    public void malformedRepeatedTraversalCannotRestore(){
        ActiveReviewCoverage.decode("2|101,103,102,101");
    }

    private JSONObject entry(String value)throws JSONException {
        return new JSONObject().put("t","s").put("v",value);
    }

    @Test public void oldBackupWithoutNewJournalsRemainsAccepted()throws Exception {
        HifzBackup.validateActiveReview(new JSONObject());
    }

    @Test(expected=JSONException.class)
    public void duplicatedQueuePagesRefuseRestore()throws Exception {
        HifzBackup.validateActiveReview(new JSONObject().put(ActiveReviewCorrectionStore.KEY_QUEUE,entry("[7,7]")));
    }

    @Test(expected=JSONException.class)
    public void coverageWithoutCorrespondingReceiptRefusesRestore()throws Exception {
        HifzBackup.validateActiveReview(new JSONObject().put(ActiveReviewCoverage.KEY+"|2026-11-26|MORNING",entry("8:11")));
    }

    @Test(expected=JSONException.class)
    public void revealJournalWithInvalidPageRefusesRestore() throws Exception {
        String key = ActiveReviewCorrectionStore.KEY_REVEALED + "|2026-11-26|MORNING";
        JSONObject journal = new JSONObject().put("date", "2026-11-26")
            .put("start", "2:1").put("pages", new org.json.JSONArray().put(605));
        HifzBackup.validateActiveReview(new JSONObject().put(key, entry(journal.toString())));
    }

    @Test(expected=JSONException.class)
    public void revealJournalFromAnotherSlotDateRefusesRestore() throws Exception {
        String key = ActiveReviewCorrectionStore.KEY_REVEALED + "|2026-11-26|MORNING";
        JSONObject journal = new JSONObject().put("date", "2026-11-25")
            .put("start", "2:1").put("pages", new org.json.JSONArray().put(2));
        HifzBackup.validateActiveReview(new JSONObject().put(key, entry(journal.toString())));
    }

    @Test(expected=JSONException.class)
    public void mismatchedConfirmedEndpointsRefuseRestoreBeforeOpeningCorrection() throws Exception {
        String suffix = "|2026-11-26|MORNING";
        JSONObject correction = new JSONObject().put("date", "2026-11-26")
            .put("start", "2:1").put("end", "2:4").put("activeElapsedMs", 2_400_000)
            .put("originPage", 2).put("pageIndex", 0).put("stage", "READ").put("assisted", false)
            .put("pages", new org.json.JSONArray().put(2));
        HifzBackup.validateActiveReview(new JSONObject()
            .put("activeReviewReceiptV1" + suffix, entry("preuve"))
            .put(ActiveReviewCorrectionStore.KEY_STATE + suffix, entry(correction.toString()))
            .put(ActiveReviewCoverage.KEY + suffix, entry("8:10")));
    }

    @Test public void futureBackupKeepsTheOldReceiptConservativeAndRestoresTheExactStop() throws Exception {
        String suffix="|2026-11-26|MORNING";
        String v1="8:9",v2="2|8,9,10,8,9";
        VerseRef a=new VerseRef(2,1),b=new VerseRef(2,2),c=new VerseRef(2,3);
        JSONObject correction = new JSONObject().put("date", "2026-11-26")
            .put("start", "2:1").put("end", "2:2").put("activeElapsedMs", 2_400_000)
            .put("originPage", 2).put("pageIndex", 0).put("stage", "READ").put("assisted", false)
            .put("pages", new org.json.JSONArray().put(2));
        JSONObject backup = new JSONObject()
            .put("activeReviewReceiptV1"+suffix,entry("preuve"))
            .put(ActiveReviewCorrectionStore.KEY_STATE+suffix,entry(correction.toString()))
            .put(ActiveReviewCoverage.KEY+suffix,entry(v1));
        HifzBackup.validateActiveReview(backup); // A 76 backup has only this subset.
        backup.put(ActiveReviewCoverage.OCCURRENCE_KEY+suffix,entry(v2));
        HifzBackup.validateActiveReview(backup);
        assertEquals(Arrays.asList(a,b),ActiveReviewCoverage.restoreTraversal(v1,a,b));
        assertEquals(Arrays.asList(a,b,c,a,b),ActiveReviewCoverage.restoreTraversal(
            ActiveReviewCoverage.resolveStoredProof(v1,v2),a,b));
    }

    @Test(expected=JSONException.class)
    public void occurrenceWithoutLegacyProjectionRefusesRestore() throws Exception {
        String suffix="|2026-11-26|MORNING";
        HifzBackup.validateActiveReview(new JSONObject()
            .put("activeReviewReceiptV1"+suffix,entry("preuve"))
            .put(ActiveReviewCoverage.OCCURRENCE_KEY+suffix,entry("2|8,9,10,8,9")));
    }

    @Test(expected=JSONException.class)
    public void occurrenceWithoutReceiptRefusesRestore() throws Exception {
        String suffix="|2026-11-26|MORNING";
        HifzBackup.validateActiveReview(new JSONObject()
            .put(ActiveReviewCoverage.KEY+suffix,entry("8:9"))
            .put(ActiveReviewCoverage.OCCURRENCE_KEY+suffix,entry("2|8,9,10,8,9")));
    }

    @Test(expected=JSONException.class)
    public void occurrenceCannotReplaceTheConservativeProjection() throws Exception {
        String suffix="|2026-11-26|MORNING";
        HifzBackup.validateActiveReview(new JSONObject()
            .put("activeReviewReceiptV1"+suffix,entry("preuve"))
            .put(ActiveReviewCoverage.KEY+suffix,entry("8:10"))
            .put(ActiveReviewCoverage.OCCURRENCE_KEY+suffix,entry("2|8,9,10,8,9")));
    }

    @Test public void validCoverageWithReceiptAccepted()throws Exception {
        String suffix="|2026-11-26|MORNING";
        HifzBackup.validateActiveReview(new JSONObject()
            .put("activeReviewReceiptV1"+suffix,entry("preuve"))
            .put(ActiveReviewCoverage.KEY+suffix,entry("8:11")));
    }
}
