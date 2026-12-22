package app.idlelune;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

/**
 * Servico de primeiro plano que mantem o processo vivo enquanto o app farma.
 * Segura um wake lock parcial ("IdleLune:telas") e mostra notificacao persistente.
 */
public class KeepAliveService extends Service {
    private static final String TAG = "IdleLune";
    public static final String CHANNEL_ID = "farm";
    public static final String EXTRA_PANES = "panes";
    private static final int NOTIF_ID = 1001;
    private static final String WAKE_LOCK_TAG = "IdleLune:telas";

    private PowerManager.WakeLock wakeLock;

    public static void start(Context context, int panes) {
        Intent i = new Intent(context, KeepAliveService.class);
        i.putExtra(EXTRA_PANES, panes);
        context.startForegroundService(i);
    }

    public static void update(Context context, int panes) {
        Intent i = new Intent(context, KeepAliveService.class);
        i.putExtra(EXTRA_PANES, panes);
        context.startService(i);
    }

    @SuppressLint("WakelockTimeout")
    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        // Adquire o wake lock parcial: mantem a CPU acordada para as WebViews/timers.
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG);
            wakeLock.setReferenceCounted(false);
            try {
                // Sem timeout: o servico de primeiro plano pode rodar por dias; o lock e
                // liberado em onDestroy.
                wakeLock.acquire();
            } catch (Exception e) {
                Log.w(TAG, "Falha ao adquirir wake lock", e);
            }
        }
        int panes = getSharedPreferences(Games.PREFS, MODE_PRIVATE)
                .getInt(Games.KEY_PANES, Games.DEFAULT_PANES);
        startForeground(NOTIF_ID, buildNotification(Games.clampPanes(panes)));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        int panes = Games.DEFAULT_PANES;
        if (intent != null) {
            panes = intent.getIntExtra(EXTRA_PANES, Games.DEFAULT_PANES);
        }
        panes = Games.clampPanes(panes);
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIF_ID, buildNotification(panes));
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (Exception ignored) {
            }
        }
        wakeLock = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_LOW);
        ch.setDescription(getString(R.string.channel_desc));
        ch.setShowBadge(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    private Notification buildNotification(int panes) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, piFlags);

        String text = panes == 1
                ? getString(R.string.notif_text_one)
                : getString(R.string.notif_text, panes);

        Notification.Builder b = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(getString(R.string.notif_title))
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_SECRET);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }
}
