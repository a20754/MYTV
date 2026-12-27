package pt.minhatv.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/** Atualização publicada no painel. O Android pede sempre a confirmação de quem usa. */
final class Updater {
    private static boolean offered;

    static void check(Activity a, JSONObject config) {
        JSONObject u = config.optJSONObject("update");
        if (offered || u == null || a.isFinishing()) return;
        try {
            if (u.optInt("code") <= a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionCode) return;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return;
        }
        offered = true;
        new AlertDialog.Builder(a).setTitle("Há uma nova versão")
                .setPositiveButton("Atualizar", (d, w) -> install(a, u))
                .setNegativeButton("Mais tarde", null).show();
    }

    private static void install(Activity a, JSONObject u) {
        Ui.toast(a, "A descarregar a atualização…");
        Ui.background(a, () -> {
            String url = u.getString("url");
            if (!url.startsWith("https://")) throw new Exception("A atualização tem de vir por HTTPS");
            PackageInstaller installer = a.getPackageManager().getPackageInstaller();
            int id = installer.createSession(new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL));
            try (PackageInstaller.Session session = installer.openSession(id)) {
                MessageDigest sha = MessageDigest.getInstance("SHA-256");
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                try (InputStream in = c.getInputStream(); OutputStream out = session.openWrite("apk", 0, -1)) {
                    byte[] buffer = new byte[65536];
                    for (int n; (n = in.read(buffer)) > 0; ) {
                        out.write(buffer, 0, n);
                        sha.update(buffer, 0, n);
                    }
                    session.fsync(out);
                }
                StringBuilder hex = new StringBuilder();
                for (byte b : sha.digest()) hex.append(String.format("%02x", b & 0xff));
                if (!hex.toString().equals(u.optString("sha256"))) {
                    session.abandon();
                    throw new Exception("O ficheiro descarregado está incompleto");
                }
                int flags = PendingIntent.FLAG_UPDATE_CURRENT
                        | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                session.commit(PendingIntent.getBroadcast(a, id,
                        new Intent(a, InstallReceiver.class), flags).getIntentSender());
            }
            return true;
        }, ok -> { }, e -> {
            offered = false;
            Ui.toast(a, "Não foi possível atualizar: " + e.getMessage());
        });
    }
}
