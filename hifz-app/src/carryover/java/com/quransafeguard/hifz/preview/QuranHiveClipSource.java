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
    private static HttpURLConnection connect(String address, String range) throws IOException {
        URL url = new URL(address);
        for (int redirects=0; redirects<4; redirects++) {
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
            int code;
            try { code=c.getResponseCode(); }
            catch(IOException failed) {c.disconnect();throw failed;}
            if(code==301 || code==302 || code==303 || code==307 || code==308){
                String next=c.getHeaderField("Location");c.disconnect();
                if(next==null)throw new IOException("Missing audio redirect");
                url=new URL(url,next);
            }else return c;
        }
        throw new IOException("Too many redirects for audio");
    }

    static byte[] download(QuranHiveWordReference ref) throws IOException {
        if(ref.offset<0){
            String path=ref.offset==-2?"fixes/"+ref.clip:ref.clip;
            HttpURLConnection c=connect(ROOT+path,null);
            try {
                if(c.getResponseCode()!=200)throw new IOException("Word clip unavailable");
                try(InputStream in=c.getInputStream()){
                    byte[] data=readAtMost(in,MAX_CLIP);
                    if(!ref.validClip(data))throw new IOException("Invalid standalone audio");
                    return data;
                }
            }finally{c.disconnect();}
        }
        if(ref.compressed<=0||ref.compressed>MAX_CLIP||ref.size<=0||ref.size>MAX_CLIP)
            throw new IOException("Invalid audio index sizes");
        long end=ref.offset+ref.compressed+4095L;
        if(ref.offset<0||end>=ARCHIVE_SIZE)throw new IOException("Invalid audio index position");
        HttpURLConnection c=connect(ROOT+ARCHIVE+"?download=true&range_probe="+ref.offset+"-"+end,
            "bytes="+ref.offset+"-"+end);
        try {
            if(c.getResponseCode()!=206 || !("bytes "+ref.offset+"-"+end+"/"+ARCHIVE_SIZE)
                    .equals(c.getHeaderField("Content-Range")))
                throw new IOException("Audio host did not honor the byte range");
            try(InputStream in=c.getInputStream()){
                int len=ref.compressed+4096;
                byte[] data=readAtMost(in,len);
                if(data.length!=len)throw new IOException("Truncated audio range");
                return ref.fromZipEntry(data);
            }
        }finally{c.disconnect();}
    }

}
