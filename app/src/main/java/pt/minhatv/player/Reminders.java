package pt.minhatv.player;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/** Avisos 5 minutos antes de um programa. */
final class Reminders {
    private Reminders() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("lembretes", Context.MODE_PRIVATE);
    }

    private static JSONArray load(Context c) {
        try {
            return new JSONArray(prefs(c).getString("list", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static String id(String channel, long start) {
        return channel + "@" + start;
    }

    static boolean has(Context c, String channel, long start) {
        JSONArray a = load(c);
        for (int i = 0; i < a.length(); i++) {
            if (a.optJSONObject(i).optString("id").equals(id(channel, start))) return true;
        }
        return false;
    }

    /** Liga ou desliga o lembrete. Devolve true se ficou ligado. */
    static boolean toggle(Context c, String channel, Program p) throws Exception {
        String id = id(channel, p.start);
        JSONArray a = load(c), out = new JSONArray();
        boolean removed = false;
        long now = System.currentTimeMillis() / 1000;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            if (o.optString("id").equals(id)) {
                removed = true;
                manager(c).cancel(pending(c, o));
            } else if (o.optLong("start") > now) {
                out.put(o);
            }
        }
        if (!removed) {
            out.put(new JSONObject().put("id", id).put("channel", channel).put("title", p.title).put("start", p.start));
        }
        prefs(c).edit().putString("list", out.toString()).apply();
        schedule(c);
        return !removed;
    }

    static String[] list(Context c) {
        JSONArray a = load(c);
        java.util.List<String> out = new java.util.ArrayList<>();
        java.text.DateFormat f = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ROOT);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            long start = o.optLong("start") * 1000;
            if (start > System.currentTimeMillis()) {
                out.add(f.format(new java.util.Date(start)) + "  " + o.optString("channel") + " - " + o.optString("title"));
            }
        }
        java.util.Collections.sort(out);
        return out.toArray(new String[0]);
    }

    static void schedule(Context c) {
        JSONArray a = load(c);
        long now = System.currentTimeMillis();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            long start = o.optLong("start") * 1000;
            if (start <= now) continue;
            manager(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, Math.max(now + 1000, start - 300000), pending(c, o));
        }
    }

    private static AlarmManager manager(Context c) {
        return (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
    }

    private static PendingIntent pending(Context c, JSONObject o) {
        Intent i = new Intent(c, ReminderReceiver.class)
                .putExtra("title", o.optString("title"))
                .putExtra("channel", o.optString("channel"));
        return PendingIntent.getBroadcast(c, o.optString("id").hashCode(), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
