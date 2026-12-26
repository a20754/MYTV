package pt.minhatv.player;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

final class Notices {
    private Notices() {}

    @SuppressWarnings("deprecation")
    static Notification build(Context c, String title, String text, boolean ongoing) {
        Notification.Builder b = new Notification.Builder(c)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE));
        if (Build.VERSION.SDK_INT >= 26) {
            // Canal de notificações (obrigatório desde o Android 8).
            try {
                Class<?> type = Class.forName("android.app.NotificationChannel");
                Object channel = type.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance("minhatv", "Avisos", 3);
                NotificationManager.class.getMethod("createNotificationChannel", type)
                        .invoke(c.getSystemService(Context.NOTIFICATION_SERVICE), channel);
                Notification.Builder.class.getMethod("setChannelId", String.class).invoke(b, "minhatv");
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        return b.build();
    }
}
