package app.idlelune;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

/**
 * Notificacoes locais dos alertas de saude, com canal proprio e limite de frequencia
 * (cooldown) por tipo para nao virar spam.
 */
final class AlertCenter {
    private static final String TAG = "IdleLune";
    public static final String CHANNEL_ID = "alerts";
    private static final int ID_TEMP = 2001;
    private static final int ID_CHARGE = 2002;
    private static final int ID_PANE_BASE = 2100;
    private static final int ID_LOAD_FAIL = 2200;

    private final Context context;
    private final NotificationManager nm;
    private long lastTempAt;
    private long lastChargeAt;
    private long lastLoadFailAt;
    private final long[] lastPaneAt = new long[Games.MAX_PANES];

    AlertCenter(Context ctx) {
        context = ctx.getApplicationContext();
        nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    void notifyHot(String detail) {
        if (!due(lastTempAt, WatchdogPolicy.TEMP_ALERT_COOLDOWN_MS)) return;
        lastTempAt = SystemClock.elapsedRealtime();
        notify(ID_TEMP, context.getString(R.string.alert_title_hot),
                context.getString(R.string.alert_hot_text, detail));
    }

    void notifyChargeStalled() {
        if (!due(lastChargeAt, WatchdogPolicy.TEMP_ALERT_COOLDOWN_MS)) return;
        lastChargeAt = SystemClock.elapsedRealtime();
        notify(ID_CHARGE, context.getString(R.string.alert_title_charge),
                context.getString(R.string.alert_charge_text));
    }

    void notifyPaneUnresponsive(int idx, String paneName) {
        if (idx < 0 || idx >= lastPaneAt.length) return;
        if (!due(lastPaneAt[idx], WatchdogPolicy.ALERT_COOLDOWN_MS)) return;
        lastPaneAt[idx] = SystemClock.elapsedRealtime();
        notify(ID_PANE_BASE + idx, context.getString(R.string.alert_title_pane),
                context.getString(R.string.alert_pane_unresponsive, paneName));
    }

    void notifyPaneLoadFailed(String paneName) {
        if (!due(lastLoadFailAt, WatchdogPolicy.ALERT_COOLDOWN_MS)) return;
        lastLoadFailAt = SystemClock.elapsedRealtime();
        notify(ID_LOAD_FAIL, context.getString(R.string.alert_title_load),
                context.getString(R.string.alert_pane_load_failed, paneName));
    }

    private static boolean due(long lastAt, long cooldownMs) {
        if (lastAt <= 0L) return true;
        return SystemClock.elapsedRealtime() - lastAt >= cooldownMs;
    }

    private void notify(int id, String title, String text) {
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            ensureChannel();
            Intent open = new Intent(context, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(context, 3000, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = new Notification.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_STATUS)
                    .setVisibility(Notification.VISIBILITY_PRIVATE);
            nm.notify(id, b.build());
        } catch (Exception e) {
            Log.w(TAG, "Falha ao notificar alerta", e);
        }
    }

    private void ensureChannel() {
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.alert_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription(context.getString(R.string.alert_channel_desc));
        nm.createNotificationChannel(ch);
    }
}
