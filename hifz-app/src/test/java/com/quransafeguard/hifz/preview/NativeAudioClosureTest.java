package com.quransafeguard.hifz.preview;

import org.junit.Test;
import java.nio.file.*;
import static org.junit.Assert.*;

public final class NativeAudioClosureTest {
    @Test public void deletesOnlyClosedNativeAudioAndPreservesEvidence()throws Exception{
        Path p=Files.createTempDirectory("native-audio");
        try{
            for(String name:new String[]{"0000.wav","0001.part","take.json","native-unlocated.json","pause-checkpoint.json"})
                Files.write(p.resolve(name),new byte[]{1});
            Files.createFile(p.resolve("native-session"));
            assertFalse(VoiceTakeStore.purgeClosedNativeAudio(p.toFile()));
            assertTrue(Files.exists(p.resolve("0000.wav")));
            Files.createFile(p.resolve("audio-closed"));
            assertTrue(VoiceTakeStore.purgeClosedNativeAudio(p.toFile()));
            assertFalse(Files.exists(p.resolve("0000.wav")));
            assertFalse(Files.exists(p.resolve("0001.part")));
            assertTrue(Files.exists(p.resolve("take.json")));
            assertTrue(Files.exists(p.resolve("native-unlocated.json")));
            assertTrue(Files.exists(p.resolve("pause-checkpoint.json")));
            assertTrue(VoiceTakeStore.purgeClosedNativeAudio(p.toFile()));
        }finally{
            try(java.util.stream.Stream<Path> paths=Files.walk(p)){
                for(Path f:paths.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(f);
            }
        }
    }
    @Test public void neverPurgesHistoricalRecorderWithoutNativeMarker()throws Exception{
        Path p=Files.createTempDirectory("historical-audio");
        try{
            Files.createFile(p.resolve("0000.wav"));
            Files.createFile(p.resolve("audio-closed"));
            assertFalse(VoiceTakeStore.purgeClosedNativeAudio(p.toFile()));
            assertTrue(Files.exists(p.resolve("0000.wav")));
        }finally{
            Files.deleteIfExists(p.resolve("0000.wav"));
            Files.deleteIfExists(p.resolve("audio-closed"));
            Files.deleteIfExists(p);
        }
    }
}
