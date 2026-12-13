package com.quransafeguard.audioaudit;

import android.app.Activity;
import android.os.Bundle;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.os.SystemClock;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.ByteBuffer;
import java.util.Arrays;

public final class HaafidhAudioProbe extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        new Thread(this::runProbe, "Hussary audio audit").start();
    }

    private void runProbe() {
        File directory = getExternalFilesDir(null);
        File input = new File(getCacheDir(), "source.mp3");
        try (PrintStream report = new PrintStream(new File(directory,"result.tsv"))) {
            String[] tracks = getAssets().list("recordings");
            Arrays.sort(tracks);
            if(tracks.length!=200)throw new IllegalStateException("Expected 200 recording fingerprints");
            int passed=0;
            for(String name:tracks) {
                try (InputStream bytes=getAssets().open("recordings/"+name)) {
                    try(OutputStream destination=Files.newOutputStream(input.toPath())) {
                        byte[] buffer=new byte[65536];
                        for(int n;(n=bytes.read(buffer))>=0;)destination.write(buffer,0,n);
                    }
                    check(input,name,report);
                    passed++;
                } catch(Exception failure) {
                    report.println("FAIL\t"+name+"\t"+failure);
                }
                report.flush();
            }
            report.println("ANDROID_DECODE_TOTAL\t"+passed+"\t"+tracks.length);
        } catch(Exception failure) {
            android.util.Log.e("HaafidhAudioProbe","Android audit aborted",failure);
        }
    }

    private static void check(File file,String name,PrintStream report) throws Exception {
        MediaPlayer player = new MediaPlayer();
        int preparedMillis;
        try {
            player.setDataSource(file.getAbsolutePath());
            player.prepare();
            preparedMillis=player.getDuration();
            if(preparedMillis<=0)throw new IllegalStateException("MediaPlayer no duration");
        } finally {
            player.release();
        }
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(file.getAbsolutePath());
            MediaFormat format=extractor.getTrackFormat(0);
            String mime=format.getString(MediaFormat.KEY_MIME);
            if(mime==null||!mime.startsWith("audio/"))throw new IllegalStateException("No Android audio track");
            extractor.selectTrack(0);
            codec=MediaCodec.createDecoderByType(mime);
            codec.configure(format,null,null,0);
            codec.start();
            long deadline=SystemClock.elapsedRealtime()+60000;
            boolean inputEnded=false,outputEnded=false;
            long decodedBytes=0,lastTime=-1,startTime=-1,maxGap=0;
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            while(!outputEnded&&SystemClock.elapsedRealtime()<deadline) {
                if(!inputEnded) {
                    int index=codec.dequeueInputBuffer(10000);
                    if(index>=0) {
                        ByteBuffer input=codec.getInputBuffer(index);
                        input.clear();
                        int size=extractor.readSampleData(input,0);
                        if(size<0) {
                            codec.queueInputBuffer(index,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEnded=true;
                        } else {
                            codec.queueInputBuffer(index,0,size,extractor.getSampleTime(),0);
                            extractor.advance();
                        }
                    }
                }
                int index=codec.dequeueOutputBuffer(info,10000);
                if(index>=0) {
                    outputEnded=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    if(info.size>0) {
                        if(startTime<0)startTime=info.presentationTimeUs;
                        if(lastTime>=0) {
                            if(info.presentationTimeUs<lastTime)throw new IllegalStateException("Unexpected timestamp reversal");
                            maxGap=Math.max(maxGap,info.presentationTimeUs-lastTime);
                        }
                        decodedBytes+=info.size;
                        lastTime=info.presentationTimeUs;
                    }
                    codec.releaseOutputBuffer(index,false);
                }
            }
            if(!outputEnded||decodedBytes==0)throw new IllegalStateException("Decoder did not reach end of stream");
            long elapsedMillis=(lastTime-startTime)/1000;
            if(maxGap>250000||preparedMillis-elapsedMillis>Math.max(160,preparedMillis/20))
                throw new IllegalStateException("Noncontinuous decoded duration: "+elapsedMillis+"/"+preparedMillis+" gap "+maxGap);
            report.println("PASS\t"+name+"\t"+preparedMillis+"\t"+elapsedMillis+"\t"+maxGap);
        } finally {
            if(codec!=null)codec.release();
            extractor.release();
        }
    }
}
