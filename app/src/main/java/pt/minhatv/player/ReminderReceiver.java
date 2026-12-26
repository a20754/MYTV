package pt.minhatv.player;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String text = i.getStringExtra("title") + " · " + i.getStringExtra("channel");
        NotificationManager n = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        n.notify(text.hashCode(), Notices.build(c, "Vai começar", text, false));
        // Nas TVs as notificações quase não se veem: mostra também um aviso no ecrã.
        Toast.makeText(c, "Vai começar: " + text, Toast.LENGTH_LONG).show();
    }
}
