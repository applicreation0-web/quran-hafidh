package com.quransafeguard.hifz.preview;

import android.content.*;
import android.os.*;
import java.io.File;
import org.json.JSONObject;

/** A testable one-shot transport, not a live-recognition dependency. UI thread only.
 * Call cancel on a new recitation before starting any new batch analysis.
 */
final class PhoneticBatchClient implements AutoCloseable {
    interface Callback {void success(JSONObject result);void unavailable(String code);}
    private final Context app;
    private final Handler main=new Handler(Looper.getMainLooper());
    private ServiceConnection connection;
    private Messenger remote;
    private Callback callback;
    private int generation;
    PhoneticBatchClient(Context context){app=context.getApplicationContext();}
    void analyse(File wav,int page,int[] verses,Callback cb){
        cancel();callback=cb;final int request=++generation;
        final Messenger local=new Messenger(new Handler(Looper.getMainLooper(),m->{
            if(request!=generation||m.arg1!=request)return true;
            if(m.what==PhoneticBatchService.RESULT){
                try{JSONObject result=new JSONObject(m.getData().getString("json",""));
                    if(result.optInt("page",-1)!=page)throw new IllegalArgumentException();
                    Callback saved=callback;cancel();
                    if(saved!=null)saved.success(result);
                }catch(Exception bad){failure(request,"invalid_result");}
            }else if(m.what==PhoneticBatchService.ERROR)failure(request,m.getData().getString("code","unavailable"));
            return true;
        }));
        ServiceConnection current=new ServiceConnection(){
            private boolean dispatched;
            @Override public void onServiceConnected(ComponentName name,IBinder b){
                if(request!=generation)return;
                if(dispatched){failure(request,"worker_restarted");return;}
                dispatched=true;remote=new Messenger(b);
                Message msg=Message.obtain(null,PhoneticBatchService.ANALYSE,request,0);msg.replyTo=local;
                Bundle data=new Bundle();data.putString("wav",wav.getAbsolutePath());data.putInt("page",page);
                data.putIntArray("verses",verses.clone());msg.setData(data);
                try{remote.send(msg);}catch(RemoteException e){failure(request,"unavailable");}
            }
            @Override public void onServiceDisconnected(ComponentName name){
                // Allow a result already sent by the short-lived worker to arrive first.
                main.postDelayed(()->failure(request,"worker_exited"),500);
            }
            @Override public void onBindingDied(ComponentName name){main.postDelayed(()->failure(request,"worker_exited"),500);}
            @Override public void onNullBinding(ComponentName name){failure(request,"unavailable");}
        };
        connection=current;
        try{
            if(!app.bindService(new Intent(app,PhoneticBatchService.class),current,Context.BIND_AUTO_CREATE)){
                connection=null;failure(request,"unavailable");return;
            }
        }catch(RuntimeException e){connection=null;failure(request,"unavailable");return;}
        main.postDelayed(()->failure(request,"timeout"),185000);
    }
    private void failure(int request,String code){
        if(request!=generation||callback==null)return;
        Callback saved=callback;cancel();saved.unavailable(code);
    }
    void cancel(){
        generation++;main.removeCallbacksAndMessages(null);callback=null;
        Messenger old=remote;remote=null;
        if(old!=null)try{old.send(Message.obtain(null,PhoneticBatchService.CANCEL));}catch(RemoteException ignored){}
        ServiceConnection c=connection;connection=null;
        if(c!=null)try{app.unbindService(c);}catch(IllegalArgumentException ignored){}
    }
    @Override public void close(){cancel();}
}
