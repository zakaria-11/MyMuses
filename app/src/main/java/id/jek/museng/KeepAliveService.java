package id.jek.museng;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * Optional "keep alive" foreground service. Android/OEM battery savers
 * kill background processes aggressively (especially on low-RAM phones);
 * a visible foreground service makes the process much harder to kill so
 * warm account tabs and running Muse sessions survive in the background.
 * It does no polling and holds no wake lock: cost is just the notification.
 */
public class KeepAliveService extends Service {

    public static final String ACTION_STOP = "id.jek.museng.KEEPALIVE_STOP";

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.createNotificationChannel(new NotificationChannel(
                    "museng_keepalive", "Jaga tetap hidup",
                    NotificationManager.IMPORTANCE_LOW));
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 9, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, "museng_keepalive")
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("My Muses menjaga sesi tetap hidup")
                .setContentText("Tab akun dan otomasi tetap jalan di latar")
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(43, notification,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(43, notification);
            }
        } catch (Throwable t) {
            try {
                startForeground(43, notification);
            } catch (Throwable ignored) { }
        }
        return START_STICKY;
    }
}
