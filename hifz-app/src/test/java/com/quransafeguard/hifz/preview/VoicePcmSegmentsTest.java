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
    @Test public void fullHourKeepsEverySampleIn120IndependentSegments()throws Exception{
        File dir=folder.newFolder();
        byte[] pcm=new byte[VoicePcmSegments.SEGMENT_BYTES];
        try(VoicePcmSegments writer=new VoicePcmSegments(dir)){
            for(int i=0;i<120;i++){
                Arrays.fill(pcm,(byte)i);
                writer.append(pcm);
                if(i%10==0)writer.checkpoint();
            }
            assertEquals(0L,writer.remainingBytes());
            try{writer.append(new byte[2]);fail("Capture limit not enforced");}
            catch(IOException expected){}
        }
        File[] wav=VoicePcmSegments.recover(dir);
        assertEquals(120,wav.length);
        long total=0;
        for(int i=0;i<wav.length;i++){
            assertEquals(VoicePcmSegments.SEGMENT_BYTES+44L,wav[i].length());
            try(RandomAccessFile f=new RandomAccessFile(wav[i],"r")){
                f.seek(40);
                assertEquals(VoicePcmSegments.SEGMENT_BYTES,le32(f));
                assertEquals(i,f.readUnsignedByte());
                f.seek(f.length()-1);
                assertEquals(i,f.readUnsignedByte());
            }
            total+=wav[i].length()-44;
        }
        assertEquals(VoicePcmSegments.MAX_BYTES,total);
    }
    @Test public void interruptedHeaderNeverHidesEarlierSealedAudio()throws Exception{
        File dir=folder.newFolder();
        byte[] pcm=new byte[VoicePcmSegments.SEGMENT_BYTES];
        Arrays.fill(pcm,(byte)37);
        try(VoicePcmSegments writer=new VoicePcmSegments(dir)){writer.append(pcm);}
        File broken=new File(dir,"0001.part");
        try(FileOutputStream out=new FileOutputStream(broken)){out.write(new byte[]{82,73,70});}
        for(int i=0;i<10;i++){
            File[] recovered=VoicePcmSegments.recover(dir);
            assertEquals(1,recovered.length);
            assertEquals(44L+pcm.length,recovered[0].length());
            assertEquals(3L,broken.length());
            try(RandomAccessFile f=new RandomAccessFile(recovered[0],"r")){
                f.seek(44);assertEquals(37,f.readUnsignedByte());
                f.seek(f.length()-1);assertEquals(37,f.readUnsignedByte());
            }
        }
    }
}
