package com.quransafeguard.hifz.preview;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.embedding.engine.dart.DartExecutor;
import io.flutter.plugin.common.MethodChannel;

/** Internal, opt-in, single-shot service. Never receives microphone frames or a reveal callback. */
public final class PhoneticBatchService extends Service {
    static final int ANALYSE=1, CANCEL=2, RESULT=3, ERROR=4;
    private static final String MODEL_SHA="31755836528da336a6192121cd7bc82cb41752dddb65566fd000b89c8686da6b";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Messenger binder=new Messenger(new Handler(Looper.getMainLooper(),this::receive));
    private FlutterEngine engine;
    private MethodChannel channel;
    private Messenger reply;
    private boolean busy,closed;
    private int request;
    private File model;
    @Override public IBinder onBind(Intent i){return binder.getBinder();}
    private boolean receive(Message m){
        if(m.what==CANCEL){terminate();return true;}
        if(m.what!=ANALYSE||m.replyTo==null)return false;
        if(busy||closed){send(m.replyTo,ERROR,m.arg1,"busy",null);return true;}
        busy=true;request=m.arg1;reply=m.replyTo;
        final Bundle input=new Bundle(m.getData());
        io.execute(()->{
            try{
                File wav=new File(input.getString("wav","")).getCanonicalFile();
                File cache=getCacheDir().getCanonicalFile();
                if(!wav.getPath().startsWith(cache.getPath()+File.separator)||!wav.isFile()
                        ||wav.length()<=44||wav.length()>32L*1024*1024)throw new IOException("wav");
                int page=input.getInt("page");int[] raw=input.getIntArray("verses");
                if(page<1||page>604||raw==null||raw.length==0||raw.length>200||raw.length%2!=0)throw new IOException("scope");
                List<List<Integer>> verses=new ArrayList<>();
                for(int i=0;i<raw.length;i+=2)verses.add(Arrays.asList(raw[i],raw[i+1]));
                model=prepareModel();
                Map<String,Object> args=new HashMap<>();
                args.put("wav",wav.getPath());args.put("model",model.getPath());
                args.put("page",page);args.put("verses",verses);
                main.post(()->startEngine(args,SystemClock.uptimeMillis()+30000));
            }catch(Exception|LinkageError bad){main.post(()->fail("preparation_failed"));}
        });
        main.postDelayed(()->fail("timeout"),180000);
        return true;
    }
    private File prepareModel()throws Exception{
        File dst=new File(getNoBackupFilesDir(),"phonetic-model-v31.onnx");
        if(dst.isFile()&&MODEL_SHA.equals(digest(dst)))return dst;
        File tmp=File.createTempFile("phonetic-model-",".part",getNoBackupFilesDir());
        try{
            try(InputStream in=getAssets().open("phonetic/model.onnx");FileOutputStream out=new FileOutputStream(tmp)){
                byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.getFD().sync();
            }
            if(!MODEL_SHA.equals(digest(tmp)))throw new IOException("model digest");
            if(!tmp.renameTo(dst))throw new IOException("model rename");
            return dst;
        }finally{tmp.delete();}
    }
    private static String digest(File f)throws Exception{
        MessageDigest d=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(f)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)d.update(b,0,n);}
        StringBuilder hex=new StringBuilder();for(byte v:d.digest())hex.append(String.format(Locale.ROOT,"%02x",v&255));
        return hex.toString();
    }
    private void startEngine(Map<String,Object> args,long deadline){
        if(closed)return;
        try{
            engine=new FlutterEngine(this);
            channel=new MethodChannel(engine.getDartExecutor().getBinaryMessenger(),"haafidh/phonetic_batch_v1");
            engine.getDartExecutor().executeDartEntrypoint(DartExecutor.DartEntrypoint.createDefault());
            ready(args,deadline);
        }catch(Exception|LinkageError e){fail("engine_unavailable");}
    }
    private void ready(Map<String,Object> args,long deadline){
        if(closed)return;
        if(SystemClock.uptimeMillis()>deadline){fail("engine_start_timeout");return;}
        channel.invokeMethod("ready",null,new MethodChannel.Result(){
            @Override public void success(Object r){
                if(closed)return;
                if(!(r instanceof Map)||!Integer.valueOf(1).equals(((Map<?,?>)r).get("protocol"))){fail("protocol");return;}
                channel.invokeMethod("analysePage",args,new MethodChannel.Result(){
                    @Override public void success(Object result){
                        if(closed)return;
                        try{
                            if(!(result instanceof Map))throw new IOException("result");
                            String json=new org.json.JSONObject((Map<?,?>)result).toString();
                            if(json.length()>120000)throw new IOException("result length");
                            send(reply,RESULT,request,null,json);terminate();
                        }catch(Exception e){fail("invalid_result");}
                    }
                    @Override public void error(String code,String message,Object detail){
                        // Preserve only enumerated, non-sensitive worker failure classes.
                        if(code!=null&&code.matches("analysis_(input|initialization|reference|inference|serialization)_(plugin|file|argument|state|other)|invalid_input|invalid_reference|unavailable|busy"))fail(code);
                        else fail("analysis_failed");
                    }
                    @Override public void notImplemented(){fail("protocol");}
                });
            }
            @Override public void error(String code,String message,Object detail){retry(args,deadline);}
            @Override public void notImplemented(){retry(args,deadline);}
        });
    }
    private void retry(Map<String,Object> args,long deadline){if(!closed)main.postDelayed(()->ready(args,deadline),100);}
    private static void send(Messenger receiver,int what,int id,String code,String json){
        if(receiver==null)return;
        try{
            Message m=Message.obtain(null,what,id,0);Bundle b=new Bundle();
            if(code!=null)b.putString("code",code);if(json!=null)b.putString("json",json);
            m.setData(b);receiver.send(m);
        }catch(RemoteException ignored){}
    }
    private void fail(String code){if(!closed){send(reply,ERROR,request,code,null);terminate();}}
    private void terminate(){
        if(closed)return;closed=true;main.removeCallbacksAndMessages(null);io.shutdownNow();
        // Process isolation is the cancellation boundary. Never kill the main reader process.
        if(HifzRecoveryApplication.isPhoneticProcess(this)){
            android.os.Process.killProcess(android.os.Process.myPid());
        }else{
            if(engine!=null)engine.destroy();stopSelf();
        }
    }
    @Override public boolean onUnbind(Intent i){terminate();return false;}
    @Override public void onDestroy(){terminate();super.onDestroy();}
}
