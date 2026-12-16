package com.quransafeguard.hifz.preview;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/** Keeps an already-started Carryover recitation eligible when the screen locks.
 * The existing controller owns the only recorder. The service never opens one. */
public final class RecitationForegroundService extends Service {
    private static final String CHANNEL = "recitation_microphone";
    private static final String STOP = "com.quransafeguard.hifz.STOP_RECITATION";
    private static final int NOTICE = 7501;
    private static Runnable requested;
    private static Runnable foreground;
    private PowerManager.WakeLock wakeLock;

    static boolean request(Context context, Runnable stopCapture) {
        if (requested == stopCapture) return true;
        if (requested != null) return false;
        requested = stopCapture;
        try {
            context.startForegroundService(new Intent(context, RecitationForegroundService.class));
            return true;
        } catch (RuntimeException unavailable) {
            requested = null;
            return false;
        }
    }

    static boolean isForeground(Runnable stopCapture) {
        return requested == stopCapture && foreground == stopCapture;
    }

    static void release(Context context, Runnable stopCapture) {
        if (requested != stopCapture) return;
        requested = null;
        foreground = null;
        context.stopService(new Intent(context, RecitationForegroundService.class));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            Runnable stop = requested;
            if (stop != null) stop.run();
            else stopSelf();
            return START_NOT_STICKY;
        }
        if (requested == null) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        try {
            NotificationManager notifications = getSystemService(NotificationManager.class);
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
                getString(R.string.voice_microphone), NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop = PendingIntent.getService(this, NOTICE,
                new Intent(this, RecitationForegroundService.class).setAction(STOP),
                PendingIntent.FLAG_IMMUTABLE);
            Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_ui_voice_mic)
                .setContentTitle(getString(R.string.voice_microphone))
                .setContentText(getString(R.string.voice_screen_recitation))
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, getString(R.string.voice_finish), stop).build())
                .build();
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(NOTICE, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(NOTICE, notification);
            }
            if (wakeLock == null) {
                PowerManager power = getSystemService(PowerManager.class);
                wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Haafidh:Recitation");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire();
            }
            foreground = requested;
        } catch (RuntimeException unavailable) {
            requested = null;
            foreground = null;
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        foreground = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
