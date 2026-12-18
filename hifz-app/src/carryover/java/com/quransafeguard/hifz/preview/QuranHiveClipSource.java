package com.quransafeguard.hifz.preview;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import static com.quransafeguard.hifz.preview.QuranHiveWordReference.MAX_CLIP;
import static com.quransafeguard.hifz.preview.QuranHiveWordReference.readAtMost;

/** Only the existing online Carryover test build includes the opted-in reference fetch. */
final class QuranHiveClipSource {
    private static final String ROOT =
        "https://huggingface.co/datasets/quranhive/quran_word_by_word_audio/resolve/"
        + "8577ea2d867ee70602c31c592bba5b17c5427830/";
    private static final String ARCHIVE = "qh-quran-word-audio-files.zip";
    private static final long ARCHIVE_SIZE = 1571986326L;
    private static final class ConnectionLease implements AutoCloseable {
        final HttpURLConnection connection;
        private final QuranHiveAudioRequest request;
        private final Runnable disconnect;
        ConnectionLease(HttpURLConnection c,QuranHiveAudioRequest request) throws IOException {
            connection=c;this.request=request;
            var closed=new java.util.concurrent.atomic.AtomicBoolean();
            disconnect=()->{
                if(closed.compareAndSet(false,true))try{c.disconnect();}
                catch(RuntimeException ignored){/* cleanup must not replace the request outcome */}
            };
            request.bind(disconnect);
        }

        @Override public void close(){
            request.unbind(disconnect);
            disconnect.run();
        }
    }

    private static ConnectionLease connect(String address,String range,QuranHiveAudioRequest request) throws IOException {
        URL url = new URL(address);
        for (int redirects=0; redirects<4; redirects++) {
            request.checkActive();
            String host=url.getHost();
            if (!"https".equals(url.getProtocol()) || url.getUserInfo()!=null
                    || url.getPort()!=-1 || !(host.equals("huggingface.co")
                    || host.equals("cdn-lfs.hf.co") || host.endsWith(".cdn.hf.co"))) {
                throw new IOException("Unexpected public audio origin");
            }
            HttpURLConnection c=(HttpURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(6000);
            c.setReadTimeout(6000);
            c.setRequestProperty("Accept-Encoding","identity");
            if(range!=null)c.setRequestProperty("Range",range);
            ConnectionLease lease=new ConnectionLease(c,request);
            try{
                int code=c.getResponseCode();
                request.checkActive();
                if(code!=301&&code!=302&&code!=303&&code!=307&&code!=308)return lease;
                String next=c.getHeaderField("Location");
                if(next==null)throw new IOException("Missing audio redirect");
                url=new URL(url,next);
            }catch(IOException|RuntimeException failed){lease.close();throw failed;}
            lease.close();
        }
        throw new IOException("Too many redirects for audio");
    }

    static byte[] download(QuranHiveWordReference ref,QuranHiveAudioRequest request) throws IOException {
        request.checkActive();
        if(ref.offset<0){
            String path=ref.offset==-2?"fixes/"+ref.clip:ref.clip;
            try(ConnectionLease lease=connect(ROOT+path,null,request)) {
                HttpURLConnection c=lease.connection;
                if(c.getResponseCode()!=200)throw new IOException("Word clip unavailable");
                try(InputStream in=c.getInputStream()){
                    byte[] data=readAtMost(in,MAX_CLIP,request);
                    request.checkActive();
                    if(!ref.validClip(data))throw new IOException("Invalid standalone audio");
                    return data;
                }
            }
        }
        if(ref.compressed<=0||ref.compressed>MAX_CLIP||ref.size<=0||ref.size>MAX_CLIP)
            throw new IOException("Invalid audio index sizes");
        long end=ref.offset+ref.compressed+4095L;
        if(ref.offset<0||end>=ARCHIVE_SIZE)throw new IOException("Invalid audio index position");
        try(ConnectionLease lease=connect(ROOT+ARCHIVE+"?download=true&range_probe="+ref.offset+"-"+end,
                "bytes="+ref.offset+"-"+end,request)) {
            HttpURLConnection c=lease.connection;
            if(c.getResponseCode()!=206 || !("bytes "+ref.offset+"-"+end+"/"+ARCHIVE_SIZE)
                    .equals(c.getHeaderField("Content-Range")))
                throw new IOException("Audio host did not honor the byte range");
            try(InputStream in=c.getInputStream()){
                int len=ref.compressed+4096;
                byte[] data=readAtMost(in,len,request);
                request.checkActive();
                if(data.length!=len)throw new IOException("Truncated audio range");
                return ref.fromZipEntry(data);
            }
        }
    }

}
