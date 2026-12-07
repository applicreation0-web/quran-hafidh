package com.quransafeguard.hifz.preview;

import org.json.JSONObject;
import org.junit.Test;
import java.nio.file.*;
import static org.junit.Assert.*;

public final class HusaryVoicePlaybackTest {
    @Test public void metadataDistinguishesMuallimFromOtherHusaryReadings()throws Exception {
        assertTrue(HifzAudioPack.isMuallimMetadata(new JSONObject()
            .put("reciter","Mahmoud Khalil Al-Husary — Muʿallim (Hafṣ)")));
        assertTrue(HifzAudioPack.isMuallimMetadata(new JSONObject()
            .put("baseUrl","https://everyayah.com/data/Husary_Muallim_128kbps")));
        assertFalse(HifzAudioPack.isMuallimMetadata(new JSONObject()
            .put("reciter","Al-Husary")));
        assertFalse(HifzAudioPack.isMuallimMetadata(new JSONObject()
            .put("reciter","Al-Husary Murattal").put("source","Muallim")));
        assertFalse(HifzAudioPack.isMuallimMetadata(new JSONObject()
            .put("baseUrl","https://everyayah.com/data/Husary_Mujawwad_64kbps")));
        assertFalse(HifzAudioPack.isMuallimMetadata(new JSONObject()
            .put("reciter","Al-Minshawy Muallim")));
    }

    private String source(String file)throws Exception {
        Path p=Paths.get("src/main/java/com/quransafeguard/hifz/preview/"+file);
        if(!Files.exists(p))p=Paths.get("hifz-app").resolve(p);
        return Files.readString(p);
    }

    @Test public void correctionAndHistoricalPlayerShareOneLocalVersePath()throws Exception {
        String player=source("HifzAudioDialog.java"),review=source("VoiceReviewDialog.java");
        assertTrue(player.contains("prepareVerse(candidate, pack, verse, ready ->"));
        assertTrue(player.contains("pack.setDataSource(candidate,verse)"));
        assertTrue(player.contains("candidate.prepareAsync()"));
        assertTrue(review.contains("HifzAudioDialog.prepareVerse(player,pack,verse"));
        assertTrue(review.contains("HifzAudioDialog.releaseLocalPlayer(current)"));
        assertFalse(review.contains("pack.setDataSource("));
        assertTrue(source("HifzAudioPack.java").contains("audio/husary-muallim"));
    }
}
