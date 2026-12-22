package app.idlelune;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

/**
 * Best-effort no boot: tenta subir o servico e a activity apos o desbloqueio.
 *
 * Limitacoes do Android: com FBE (criptografia baseada em arquivo) o aparelho so
 * entrega BOOT_COMPLETED depois do primeiro desbloqueio, e desde o Android 10 o
 * sistema pode bloquear a abertura automatica da activity. Se o app nao abrir
 * sozinho, abra-o manualmente: as telas, URLs e perfis continuam salvos.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "IdleLune";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(Games.PREFS, Context.MODE_PRIVATE);
        int panes = Games.clampPanes(prefs.getInt(Games.KEY_PANES, Games.DEFAULT_PANES));
        try {
            KeepAliveService.start(context, panes);
        } catch (Exception e) {
            Log.w(TAG, "Boot: nao consegui iniciar o servico", e);
        }
        try {
            Intent launch = new Intent(context, MainActivity.class);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(launch);
        } catch (Exception e) {
            Log.w(TAG, "Boot: nao consegui abrir a activity", e);
        }
    }
}
