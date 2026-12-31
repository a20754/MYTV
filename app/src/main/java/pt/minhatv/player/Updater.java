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

/**
 * Atualização publicada no painel. Com "force": true, a app só deixa atualizar ou sair.
 * O Android pode pedir a confirmação de quem usa antes de instalar.
 */
final class Updater {
    private static boolean offered;

    private static boolean downloading;
    private static AlertDialog forced;

    static void check(Activity a, JSONObject config) {
        JSONObject u = config.optJSONObject("update");
        boolean newer = false;
        try {
            newer = u != null && u.optInt("code")
                    > a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionCode;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            // a própria app existe sempre
        }
        boolean force = newer && (u.optBoolean("force") || u.optInt("force") == 1);
        // O painel deixou de obrigar (ou retirou a atualização): liberta a app.
        if (!force && forced != null) {
            forced.dismiss();
            forced = null;
        }
        if (!newer || a.isFinishing()) return;
        if (force) {
            if (downloading || forced != null && forced.isShowing() && forced.getOwnerActivity() == a) return;
            forced = new AlertDialog.Builder(a).setTitle("Atualização obrigatória")
                    .setMessage("Para continuar a usar a app, instale a nova versão.")
                    .setCancelable(false)
                    .setPositiveButton("Atualizar", (d, w) -> install(a, u))
                    .setNegativeButton("Sair", (d, w) -> a.finishAffinity())
                    .create();
            forced.setOwnerActivity(a);
            forced.show();
            return;
        }
        if (offered) return;
        offered = true;
        new AlertDialog.Builder(a).setTitle("Há uma nova versão")
                .setPositiveButton("Atualizar", (d, w) -> install(a, u))
                .setNegativeButton("Mais tarde", null).show();
    }

    private static void install(Activity a, JSONObject u) {
        if (downloading) return;
        downloading = true;
        Ui.toast(a, "A descarregar a atualização…");
        Ui.background(a, () -> {
            String url = u.getString("url");
            if (!url.startsWith("https://")) throw new Exception("A atualização tem de vir por HTTPS");
            PackageInstaller installer = a.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            // Android 12 ou superior: atualizar-se a si própria pode dispensar a confirmação.
            if (Build.VERSION.SDK_INT >= 31) {
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
            }
            int id = installer.createSession(params);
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
        }, ok -> downloading = false, e -> {
            downloading = false;
            offered = false;
            Ui.toast(a, "Não foi possível atualizar: " + e.getMessage());
            check(a, new Store(a).config()); // se for obrigatória, volta a pedir
        });
    }
}
