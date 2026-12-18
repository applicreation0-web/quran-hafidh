package com.quransafeguard.hifz.preview;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** App-private, disposable reference clips; no microphone data ever enters this store. */
final class QuranHiveWordStore {
    private static QuranHiveWordStore shared;
    private static final long CACHE_LIMIT=32L*1024*1024;
    private final Context app;
    private final Map<Integer,Map<Long,QuranHiveWordReference>> chapters =
        new LinkedHashMap<Integer,Map<Long,QuranHiveWordReference>>(8,0.75f,true){
            @Override protected boolean removeEldestEntry(Map.Entry<Integer,Map<Long,QuranHiveWordReference>> e){
                return size()>4;
            }
        };

    private QuranHiveWordStore(Context c) { app=c.getApplicationContext(); }

    static synchronized QuranHiveWordStore shared(Context c){
        if(shared==null)shared=new QuranHiveWordStore(c);
        return shared;
    }

    private static long key(int ayah,int index){return ((long)ayah<<32)|index;}

    synchronized QuranHiveWordReference lookup(RecitationJournal.Word word) throws IOException {
        if(word.surah<1||word.surah>114||word.ayah<1||word.index<1)return null;
        Map<Long,QuranHiveWordReference> chapter=chapters.get(word.surah);
        if(chapter==null){
            String path=String.format(Locale.ROOT,"quranhive/%03d.qhw",word.surah);
            chapter=new LinkedHashMap<>();
            try(BufferedReader in=new BufferedReader(new InputStreamReader(new GZIPInputStream(
                    app.getAssets().open(path)),StandardCharsets.UTF_8))){
                String line;
                while((line=in.readLine())!=null){
                    String[] f=line.split("\t",-1);
                    if(f.length!=5&&f.length!=6)throw new IOException("Malformed word index");
                    int ayah=Integer.parseInt(f[0]),index=Integer.parseInt(f[1]),scope=Integer.parseInt(f[3]);
                    if((scope==2)!=(f.length==6))throw new IOException("Malformed word sequence");
                    QuranHiveWordReference next=f.length==6?QuranHiveWordReference.parse(f[2],0,f[5],null):null;
                    QuranHiveWordReference ref=QuranHiveWordReference.parse(f[2],scope,f[4],next);
                    if(chapter.put(key(ayah,index),ref)!=null)throw new IOException("Duplicate word reference");
                }
            }catch(NumberFormatException e){throw new IOException("Malformed word index",e);}
            chapters.put(word.surah,chapter);
        }
        // Never translate an index between two editions or seek an approximate segment.
        return chapter.get(key(word.ayah,word.index));
    }

    File cacheDir(){return new File(app.getCacheDir(),"quranhive-word-8577ea2");}

    File playable(QuranHiveWordReference ref,QuranHiveAudioRequest request) throws IOException {
        request.checkActive();
        File dir=cacheDir();
        if(!dir.isDirectory()&&!dir.mkdirs()&&!dir.isDirectory())throw new IOException("Word cache unavailable");
        File target=new File(dir,ref.clip);
        if(cachedClipIsValid(target,ref)){
            request.checkActive();
            target.setLastModified(System.currentTimeMillis());return target;
        }
        byte[] clip=ref.download(request);
        request.checkActive();
        File tmp=File.createTempFile("clip-",".tmp",dir);
        try{
            try(FileOutputStream out=new FileOutputStream(tmp)){out.write(clip);}
            publish(dir,target,tmp,ref,request);
        }finally{tmp.delete();}
        request.checkActive();
        return target;
    }

    private static boolean cachedClipIsValid(File target,QuranHiveWordReference ref) throws IOException {
        long size=target.length();
        if(size<=0||size>QuranHiveWordReference.MAX_CLIP)return false;
        byte[] data=new byte[(int)size];
        int pos=0;
        try(FileInputStream in=new FileInputStream(target)){
            int n;
            while(pos<data.length&&(n=in.read(data,pos,data.length-pos))>0)pos+=n;
        }catch(java.io.FileNotFoundException evicted){return false;}
        return pos==data.length&&ref.validClip(data);
    }

    private static synchronized void publish(File dir,File target,File tmp,QuranHiveWordReference ref,
            QuranHiveAudioRequest request) throws IOException {
        request.checkActive();
        // Copy into unique temporaries outside this lock. Publish only validated
        // bytes atomically; simultaneous requests never expose a partial clip.
        if(!tmp.renameTo(target)&&!cachedClipIsValid(target,ref))throw new IOException("Word cache write failed");
        trim(dir,target);
    }

    private static void trim(File dir, File keep) {
        File[] files=dir.listFiles(f->f.isFile()&&f.getName().endsWith(".mp3"));
        if(files==null)return;
        long total=0;
        for(File f:files)total+=f.length();
        if(total<=CACHE_LIMIT)return;
        Arrays.sort(files,Comparator.comparingLong(File::lastModified));
        for(File f:files){
            if(total<=CACHE_LIMIT)break;
            if(!f.equals(keep)){long length=f.length();if(f.delete())total-=length;}
        }
    }
}
