package com.quransafeguard.hifz.preview;

import android.app.Application;
import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;

/** Recover any interrupted import only in the main Hifz process. */
public final class HifzRecoveryApplication extends Application {
    static boolean isPhoneticProcess(Context c){
        String name=null;
        if(Build.VERSION.SDK_INT>=28)name=Application.getProcessName();
        else{
            ActivityManager am=(ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
            if(am!=null&&am.getRunningAppProcesses()!=null)
                for(ActivityManager.RunningAppProcessInfo p:am.getRunningAppProcesses())
                    if(p.pid==android.os.Process.myPid()){name=p.processName;break;}
            if(name==null)try(java.io.FileInputStream in=new java.io.FileInputStream("/proc/self/cmdline")){
                byte[] bytes=new byte[256];int n=in.read(bytes),end=0;
                while(end<n&&bytes[end]!=0)end++;
                name=new String(bytes,0,end,java.nio.charset.StandardCharsets.UTF_8);
            }catch(Exception ignored){}
        }
        return (c.getPackageName()+":phonetic").equals(name);
    }
    @Override public void onCreate() {
        super.onCreate();
        if(!isPhoneticProcess(this))HifzBackup.recoverIfNecessary(this);
    }
}
