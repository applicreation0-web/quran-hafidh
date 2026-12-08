package com.quransafeguard.phonetic;

import java.io.*;
import java.util.*;

/** Assemble ONLY a sealed, single-scope native capture for the official batch engine.
 * No audio editing, resampling, timestamp inference, or page splitting.
 * Source files are never changed; the caller owns and must delete the private temporary result.
 */
public final class SealedPageWav {
    private static final int RATE=16000, SEGMENT=30*RATE*2;
    private static final long LIMIT=32L*1024*1024-44;
    private SealedPageWav(){}
    public static File assemble(File privateDirectory,File[] segments)throws IOException{
        if(privateDirectory==null||!privateDirectory.isDirectory()||segments==null||segments.length==0
                ||segments.length>120)throw new IOException("Invalid sealed capture");
        File[] files=segments.clone();
        for(File file:files)if(file==null)throw new IOException("Missing segment");
        Arrays.sort(files,Comparator.comparing(File::getName));
        long[] sizes=new long[files.length];
        long total=0;
        for(int i=0;i<files.length;i++){
            File f=files[i];
            if(!f.getName().equals(String.format(Locale.ROOT,"%04d.wav",i))||!f.isFile()
                    ||!f.getCanonicalFile().getParentFile().equals(files[0].getCanonicalFile().getParentFile()))
                throw new IOException("Noncontiguous sealed capture");
            try(RandomAccessFile in=new RandomAccessFile(f,"r")){sizes[i]=validate(in);}
            if(i<files.length-1&&sizes[i]!=SEGMENT)throw new IOException("Short nonterminal segment");
            total+=sizes[i];
            if(total>LIMIT)throw new IOException("Capture exceeds batch limit");
        }
        File output=File.createTempFile("phonetic-page-", ".wav",privateDirectory);
        boolean success=false;
        try{
            try(RandomAccessFile out=new RandomAccessFile(output,"rw")){
                header(out,(int)total);
                byte[] buffer=new byte[32768];
                for(int i=0;i<files.length;i++){
                    try(RandomAccessFile in=new RandomAccessFile(files[i],"r")){
                        if(validate(in)!=sizes[i])throw new IOException("Source changed");
                        long remaining=sizes[i];
                        while(remaining>0){
                            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Cancelled batch preparation");
                            int n=(int)Math.min(buffer.length,remaining);
                            in.readFully(buffer,0,n);out.write(buffer,0,n);remaining-=n;
                        }
                    }
                }
                if(out.length()!=44+total)throw new IOException("Incomplete batch WAV");
                out.getFD().sync();
            }
            success=true;
            return output;
        }finally{if(!success)output.delete();}
    }
    private static long validate(RandomAccessFile f)throws IOException{
        if(f.length()<46||f.length()>44L+SEGMENT)throw new IOException("Invalid WAV length");
        f.seek(0);
        if(f.readInt()!=0x52494646||le32(f)!=f.length()-8||f.readInt()!=0x57415645
                ||f.readInt()!=0x666d7420||le32(f)!=16||le16(f)!=1||le16(f)!=1
                ||le32(f)!=RATE||le32(f)!=RATE*2||le16(f)!=2||le16(f)!=16
                ||f.readInt()!=0x64617461)throw new IOException("Noncanonical PCM");
        int bytes=le32(f);
        if(bytes<=0||(bytes&1)!=0||bytes!=f.length()-44)throw new IOException("Invalid PCM size");
        return bytes;
    }
    private static int le32(RandomAccessFile f)throws IOException{return Integer.reverseBytes(f.readInt());}
    private static int le16(RandomAccessFile f)throws IOException{return Short.toUnsignedInt(Short.reverseBytes(f.readShort()));}
    private static void put32(RandomAccessFile f,int v)throws IOException{f.writeInt(Integer.reverseBytes(v));}
    private static void put16(RandomAccessFile f,int v)throws IOException{f.writeShort(Short.reverseBytes((short)v));}
    static void header(RandomAccessFile f,int bytes)throws IOException{
        f.writeBytes("RIFF");put32(f,36+bytes);f.writeBytes("WAVEfmt ");put32(f,16);
        put16(f,1);put16(f,1);put32(f,RATE);put32(f,RATE*2);put16(f,2);put16(f,16);
        f.writeBytes("data");put32(f,bytes);
    }
}
