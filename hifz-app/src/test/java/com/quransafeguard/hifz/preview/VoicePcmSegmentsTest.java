package com.quransafeguard.hifz.preview;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.util.Arrays;
import static org.junit.Assert.*;

public final class VoicePcmSegmentsTest{
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private static int le32(RandomAccessFile f)throws IOException{return Integer.reverseBytes(f.readInt());}
    @Test public void segmentsKeepAllSamplesAndRealWavLengths()throws Exception{
        File dir=folder.newFolder();
        byte[] pcm=new byte[VoicePcmSegments.SEGMENT_BYTES+2560];
        Arrays.fill(pcm,(byte)42);
        try(VoicePcmSegments writer=new VoicePcmSegments(dir)){writer.append(pcm);}
        File[] wav=VoicePcmSegments.recover(dir);
        assertEquals(2,wav.length);
        assertEquals(44+VoicePcmSegments.SEGMENT_BYTES,wav[0].length());
        assertEquals(44+2560,wav[1].length());
        try(RandomAccessFile f=new RandomAccessFile(wav[1],"r")){
            f.seek(40);assertEquals(2560,le32(f));assertEquals(42,f.readByte());
        }
    }
    @Test public void interruptedPartialRecoversOnlyActualCompleteSamples()throws Exception{
        File dir=folder.newFolder();
        try(VoicePcmSegments writer=new VoicePcmSegments(dir)){writer.append(new byte[2560]);}
        File wav=new File(dir,"0000.wav"),part=new File(dir,"0000.part");
        assertTrue(wav.renameTo(part));
        try(RandomAccessFile f=new RandomAccessFile(part,"rw")){
            f.seek(40);f.writeInt(0);f.seek(f.length());f.writeByte(7);
        }
        File[] recovered=VoicePcmSegments.recover(dir);
        assertEquals(1,recovered.length);
        assertEquals(44+2560,recovered[0].length());
        try(RandomAccessFile f=new RandomAccessFile(recovered[0],"r")){f.seek(40);assertEquals(2560,le32(f));}
        assertEquals(1,VoicePcmSegments.recover(dir).length);
    }
}
