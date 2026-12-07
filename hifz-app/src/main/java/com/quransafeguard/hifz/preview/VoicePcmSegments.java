package com.quransafeguard.hifz.preview;

import java.io.*;
import java.util.*;

/** Local segmented mono PCM16. Every committed segment is self-contained WAV.
 * Recover an interrupted final segment from actual bytes, not a fabricated duration.
 * No recording bytes in Hifz JSON or SharedPreferences.
 */
final class VoicePcmSegments implements Closeable {
    static final int RATE=16000;
    static final int BYTES_PER_SECOND=RATE*2;
    static final int SEGMENT_BYTES=30*BYTES_PER_SECOND;
    static final long MAX_BYTES=3600L*BYTES_PER_SECOND;
    private final File directory;
    private RandomAccessFile current;
    private File partial,finished;
    private int segment,bytes;
    private long total;
    private int synced;

    VoicePcmSegments(File directory)throws IOException{
        this.directory=directory;
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Audio directory");
        if(list(directory).length!=0)throw new IOException("Take already exists");
    }

    long remainingBytes(){return MAX_BYTES-total;}
    void checkpoint()throws IOException{
        if(current!=null){current.getFD().sync();synced=bytes;}
    }

    void append(byte[] frame)throws IOException{
        if(frame==null||frame.length==0||frame.length%2!=0)throw new IOException("Invalid PCM");
        if(total+frame.length>MAX_BYTES)throw new IOException("Capture limit reached");
        for(int offset=0;offset<frame.length;){
            if(current==null)open();
            int length=Math.min(SEGMENT_BYTES-bytes,frame.length-offset);
            current.write(frame,offset,length);bytes+=length;total+=length;offset+=length;
            if(bytes-synced>=BYTES_PER_SECOND){
                current.getFD().sync();synced=bytes;
            }
            if(bytes==SEGMENT_BYTES)seal();
        }
    }

    private void open()throws IOException{
        VoiceTakeStore.requireFreeSpace(directory.getUsableSpace());
        String name=String.format(Locale.ROOT,"%04d",segment++);
        partial=new File(directory,name+".part");finished=new File(directory,name+".wav");
        if(partial.exists()||finished.exists())throw new IOException("Duplicate audio segment");
        current=new RandomAccessFile(partial,"rw");
        writeHeader(current,0);current.seek(44);bytes=0;synced=0;
    }

    private void seal()throws IOException{
        if(current==null)return;
        RandomAccessFile f=current;current=null;
        try{writeHeader(f,bytes);f.getFD().sync();}finally{f.close();}
        if(!partial.renameTo(finished))throw new IOException("Unable to seal audio");
    }

    @Override public void close()throws IOException{seal();}

    static File[] recover(File directory)throws IOException{
        for(File partial:list(directory)){
            if(!partial.getName().endsWith(".part"))continue;
            try(RandomAccessFile f=new RandomAccessFile(partial,"rw")){
                long length=f.length();
                // A crash during header creation leaves no recoverable PCM.
                // Keep the incomplete file intact and allow earlier sealed segments to play.
                if(length<44)continue;
                long bytes=(length-44)&~1L;
                if(bytes>SEGMENT_BYTES)throw new IOException("Invalid audio length");
                f.setLength(44+bytes);writeHeader(f,(int)bytes);f.getFD().sync();
            }
            File target=new File(directory,partial.getName().replace(".part",".wav"));
            if(target.exists()||!partial.renameTo(target))throw new IOException("Audio recovery conflict");
        }
        return Arrays.stream(list(directory)).filter(f->f.getName().endsWith(".wav")&&f.length()>44)
            .sorted(Comparator.comparing(File::getName)).toArray(File[]::new);
    }

    private static File[] list(File directory)throws IOException{
        File[] files=directory.listFiles(f->f.isFile()&&f.getName().matches("[0-9]{4}\\.(part|wav)"));
        if(files==null)throw new IOException("Audio directory unavailable");
        return files;
    }

    private static void writeHeader(RandomAccessFile f,int bytes)throws IOException{
        f.seek(0);f.writeBytes("RIFF");le32(f,36+bytes);f.writeBytes("WAVEfmt ");le32(f,16);
        le16(f,1);le16(f,1);le32(f,RATE);le32(f,BYTES_PER_SECOND);le16(f,2);le16(f,16);
        f.writeBytes("data");le32(f,bytes);
    }
    private static void le16(RandomAccessFile f,int value)throws IOException{
        f.writeByte(value);f.writeByte(value>>>8);
    }
    private static void le32(RandomAccessFile f,int value)throws IOException{
        le16(f,value);le16(f,value>>>16);
    }
}
