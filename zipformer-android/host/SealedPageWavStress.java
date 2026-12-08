package com.quransafeguard.phonetic;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class SealedPageWavStress {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    private static File segment(File dir,int number,int length,int value)throws Exception{
        File f=new File(dir,String.format(Locale.ROOT,"%04d.wav",number));
        try(RandomAccessFile out=new RandomAccessFile(f,"rw")){
            SealedPageWav.header(out,length);byte[] data=new byte[length];
            Arrays.fill(data,(byte)value);out.write(data);
        }return f;
    }
    private static void rejected(File out,File... sources)throws Exception{
        try{File bad=SealedPageWav.assemble(out,sources);bad.delete();throw new AssertionError("Accepted invalid capture");}
        catch(IOException expected){}
        check(Objects.requireNonNull(out.list()).length==0);
    }
    public static void main(String[] args)throws Exception{
        File root=Files.createTempDirectory("sealed-qa").toFile();
        File src=new File(root,"source"),out=new File(root,"private");check(src.mkdir()&&out.mkdir());
        File first=segment(src,0,960000,37),last=segment(src,1,2560,81);
        byte[] before=Files.readAllBytes(first.toPath()),after=Files.readAllBytes(last.toPath());
        for(int i=0;i<25;i++){
            File result=SealedPageWav.assemble(out,new File[]{last,first});
            check(result.length()==44+960000+2560);
            try(RandomAccessFile audio=new RandomAccessFile(result,"r")){
                audio.seek(40);check(Integer.reverseBytes(audio.readInt())==962560);
                for(int j=0;j<960000;j++)check(audio.readUnsignedByte()==37);
                for(int j=0;j<2560;j++)check(audio.readUnsignedByte()==81);
                check(audio.read()==-1);
            }
            check(result.delete());
        }
        check(Arrays.equals(before,Files.readAllBytes(first.toPath())));
        check(Arrays.equals(after,Files.readAllBytes(last.toPath())));
        rejected(out,last);rejected(out,first,first);rejected(out,first,null);
        File gap=segment(src,2,2,11);rejected(out,first,gap);
        try(RandomAccessFile f=new RandomAccessFile(last,"rw")){f.seek(24);f.writeInt(0);}
        rejected(out,first,last);
        check(first.delete()&&last.delete()&&gap.delete()&&src.delete()&&out.delete()&&root.delete());
        System.out.println("PASS: exact PCM preservation, WAV validation, gaps, duplicates, and cleanup");
    }
}
