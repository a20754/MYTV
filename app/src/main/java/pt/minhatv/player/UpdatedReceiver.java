package pt.minhatv.player;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Depois de atualizada, a app tenta reabrir sozinha. */
public class UpdatedReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
        if (Build.VERSION.SDK_INT < 29) {
            c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        // A partir do Android 10 o sistema não deixa abrir ecrãs em segundo plano: fica um aviso.
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE))
                .notify(3, Notices.build(c, "Atualização instalada", "Toque para abrir a app", false));
    }
}
