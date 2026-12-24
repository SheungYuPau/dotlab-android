package lab.dotbridge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.Context;
import android.os.Build;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

/** Optional user-started, bounded foreground data transfer. No boot or sticky restart. */
public final class BridgeService extends Service {
    private static final String CHANNEL = "session";
    private Task owned;

    static boolean canNotify(Context app) {
        try {
            NotificationManager manager = app.getSystemService(NotificationManager.class);
            NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
            return manager.areNotificationsEnabled() && channel != null &&
                    channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
        } catch (RuntimeException e) { return false; }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Pilot app = (Pilot)getApplication();
        Task active = app.task;
        if (active == null || !active.background) { stopSelf(startId); return START_NOT_STICKY; }
        if (intent == null || !active.id.equals(intent.getStringExtra("task"))) return START_NOT_STICKY;
        if ("stop".equals(intent.getAction())) {
            app.finishTask(active,"已从通知停止");
            stopSelf();
            return START_NOT_STICKY;
        }
        owned = active;
        try {
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "限时连接",
                NotificationManager.IMPORTANCE_LOW));
            if (!canNotify(this)) throw new SecurityException();
            int immutable = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
            PendingIntent open = PendingIntent.getActivity(this,0,
                new Intent(this,MainActivity.class).setAction(Intent.ACTION_MAIN), immutable);
            PendingIntent stop = PendingIntent.getService(this,1,
                new Intent(this,BridgeService.class).setAction("stop").setIdentifier(active.id)
                    .putExtra("task",active.id), immutable);
            Notification.Builder notice = new Notification.Builder(this,CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("DotLab · 限时任务中")
                .setContentText("点按查看范围或随时停止").setContentIntent(open)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOngoing(true).setDeleteIntent(stop)
                .addAction(new Notification.Action.Builder(null,"立即停止",stop).build());
            if (Build.VERSION.SDK_INT >= 31)
                notice.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
            startForeground(41,notice.build(),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            active.notificationStarted();
            active.start();
        } catch (RuntimeException e) {
            app.finishTask(active,"通知或前台服务不可用，请使用仅前台模式");
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override public void onTaskRemoved(Intent rootIntent) { end(); }
    @Override public void onTimeout(int startId, int type) { end(); }
    private void end() {
        ((Pilot)getApplication()).finishTask(owned,"后台任务已结束");
        stopSelf();
    }
    @Override public void onDestroy() {
        ((Pilot)getApplication()).finishTask(owned,"服务已结束");
        super.onDestroy();
    }
}
