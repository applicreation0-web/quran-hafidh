package com.quransafeguard.hifz.preview;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/** Public, version-pinned isolated word audio. No recording or credentials are transferred. */
final class QuranHiveWordReference {
    private static final String ROOT =
        "https://huggingface.co/datasets/quranhive/quran_word_by_word_audio/resolve/"
        + "8577ea2d867ee70602c31c592bba5b17c5427830/";
    private static final String ARCHIVE = "qh-quran-word-audio-files.zip";
    private static final long ARCHIVE_SIZE = 1571986326L;
    static final int MAX_CLIP = 262144;

    final String text, clip;
    final long offset, crc;
    final int compressed, size, method, scope;
    final QuranHiveWordReference following;

    QuranHiveWordReference(int surah, int ayah, int index, String text, long offset,
            int compressed, int size, int method, long crc) {
        this(String.format(Locale.ROOT,"%03d_%03d_%03d.mp3",surah,ayah,index),text,offset,
            compressed,size,method,crc,0,null);
    }

    private QuranHiveWordReference(String clip,String text,long offset,int compressed,
            int size,int method,long crc,int scope,QuranHiveWordReference following) {
        this.clip=clip;
        this.text=text;
        this.offset=offset;
        this.compressed=compressed;
        this.size=size;
        this.method=method;
        this.crc=crc;
        this.scope=scope;
        this.following=following;
    }

    static QuranHiveWordReference parse(String text,int scope,String spec,
            QuranHiveWordReference next) throws IOException {
        String[] parts=spec.split(",",-1);
        if(parts.length!=6||!parts[0].matches("[0-9]{3}_[0-9]{3}_[0-9]{3}\\.mp3")
                ||scope<0||scope>3||text.isEmpty())throw new IOException("Malformed word reference");
        try{
            return new QuranHiveWordReference(parts[0],text,Long.parseLong(parts[1]),
                Integer.parseInt(parts[2]),Integer.parseInt(parts[3]),Integer.parseInt(parts[4]),
                Long.parseLong(parts[5]),scope,next);
        }catch(NumberFormatException e){throw new IOException("Malformed word reference",e);}
    }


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

    private static byte[] readAtMost(InputStream in, int max) throws IOException {
        ByteArrayOutputStream data=new ByteArrayOutputStream(Math.min(max,16384));
        byte[] buffer=new byte[4096];
        int n;
        while((n=in.read(buffer))!=-1) {
            if(n>max-data.size())throw new IOException("Audio resource too large");
            data.write(buffer,0,n);
        }
        return data.toByteArray();
    }

    byte[] download() throws IOException {
        if(offset<0){
            String path=offset==-2?"fixes/"+clip:clip;
            HttpURLConnection c=connect(ROOT+path,null);
            try {
                if(c.getResponseCode()!=200)throw new IOException("Word clip unavailable");
                try(InputStream in=c.getInputStream()){
                    byte[] data=readAtMost(in,MAX_CLIP);
                    if(!validClip(data))throw new IOException("Invalid standalone audio");
                    return data;
                }
            }finally{c.disconnect();}
        }
        if(compressed<=0||compressed>MAX_CLIP||size<=0||size>MAX_CLIP)
            throw new IOException("Invalid audio index sizes");
        long end=offset+compressed+4095L;
        if(offset<0||end>=ARCHIVE_SIZE)throw new IOException("Invalid audio index position");
        HttpURLConnection c=connect(ROOT+ARCHIVE+"?download=true&range_probe="+offset+"-"+end,
            "bytes="+offset+"-"+end);
        try {
            if(c.getResponseCode()!=206 || !("bytes "+offset+"-"+end+"/"+ARCHIVE_SIZE)
                    .equals(c.getHeaderField("Content-Range")))
                throw new IOException("Audio host did not honor the byte range");
            try(InputStream in=c.getInputStream()){
                int len=compressed+4096;
                byte[] data=readAtMost(in,len);
                if(data.length!=len)throw new IOException("Truncated audio range");
                return fromZipEntry(data);
            }
        }finally{c.disconnect();}
    }

    byte[] fromZipEntry(byte[] range) throws IOException {
        if(range.length<30)throw new IOException("Truncated ZIP entry");
        ByteBuffer h=ByteBuffer.wrap(range).order(ByteOrder.LITTLE_ENDIAN);
        if(h.getInt(0)!=0x04034b50 || (h.getShort(6)&1)!=0 || h.getShort(8)!=method)
            throw new IOException("Unexpected ZIP entry");
        int name=Short.toUnsignedInt(h.getShort(26)), extra=Short.toUnsignedInt(h.getShort(28));
        int start=30+name+extra;
        if(start>range.length || compressed>range.length-start ||
                !("qh-quran-word-audio-files/"+clip).equals(new String(range,30,name,StandardCharsets.US_ASCII)))
            throw new IOException("Word address mismatch");
        byte[] data;
        if(method==0)data=Arrays.copyOfRange(range,start,start+compressed);
        else if(method==8){
            Inflater inflater=new Inflater(true);
            try(InputStream in=new InflaterInputStream(new ByteArrayInputStream(range,start,compressed),inflater)){
                data=readAtMost(in,size);
            }finally{inflater.end();}
        }else throw new IOException("Unsupported ZIP method");
        if(!validClip(data))throw new IOException("Invalid word data or CRC");
        return data;
    }

    private String standaloneHash(){
        switch(clip){
            case "001_001_001.mp3": return "c826fe7a5153144287a7e663a7f95f656618007c675cfca9199c7f581e93dc0a";
            case "001_001_002.mp3": return "3ea10f7a5b963fe29fa989145a4a1538c28d1750d86b8b5868b5fc90e72870f3";
            case "001_001_003.mp3": return "e6af6cbda95d2bf452f786867b3ec087572b4fe0d1d36579cbca05144e9c2f8e";
            case "001_001_004.mp3": return "970dbe63fa745a60b2bf9d9d41cc54c94769a9ab9428103c66965b3b7c160e20";
            case "002_281_008.mp3": return "48b4e41ef8a35acc27cbc20d7a160a3f99ca687d3e1250e57bc0b631d8713af6";
            case "003_152_032.mp3": return "04ba60ddb57f1926240da74076bea4a79b39c9179acb5b5bed60cdbcea01009c";
            case "003_161_014.mp3": return "48b4e41ef8a35acc27cbc20d7a160a3f99ca687d3e1250e57bc0b631d8713af6";
            case "019_077_006.mp3": return "22b7f5551515db0a3a39226b68c7310452a0ff10f7423293164b31c35d39eaf4";
            case "019_097_004.mp3": return "e90ed74c06a9437f903743472bbc85c0fc01b88dc91e7c89c4ecbb621e0f3f98";
            case "055_014_005.mp3": return "9eca4cdafed3037d870e245c1632ae222cebb0c0ef8059b2d740f408788a833b";
            default:return "";
        }
    }

    boolean validClip(byte[] data){
        if(data.length<8 || data.length>MAX_CLIP)return false;
        if(!((data[0]=='I'&&data[1]=='D'&&data[2]=='3')
                || ((data[0]&255)==255 && (data[1]&224)==224)))return false;
        if(offset<0){
            String expected=standaloneHash();
            if(expected.length()!=64)return false;
            try {
                byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(data);
                for(int i=0;i<digest.length;i++){
                    if((digest[i]&255)!=Integer.parseInt(expected.substring(2*i,2*i+2),16))return false;
                }
                return true;
            }catch(java.security.NoSuchAlgorithmException unavailable){return false;}
        }
        CRC32 sum=new CRC32();
        sum.update(data);
        return data.length==size && sum.getValue()==crc;
    }
}
