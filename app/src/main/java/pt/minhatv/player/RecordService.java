package pt.minhatv.player;

import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Grava um canal para um ficheiro, mesmo com a app em segundo plano. */
public class RecordService extends Service {
    static volatile String current; // nome do ficheiro em gravação
    private static volatile boolean stop;

    static File folder(Context c) {
        File f = c.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        return f != null ? f : c.getFilesDir();
    }

    static void requestStop() {
        stop = true;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        if (i == null || current != null) return START_NOT_STICKY;
        final String url = i.getStringExtra("url");
        final String name = i.getStringExtra("name");
        final int minutes = i.getIntExtra("minutes", 60);
        String safe = name.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        current = (safe.isEmpty() ? "canal" : safe) + " "
                + new SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.ROOT).format(new Date()) + ".ts";
        stop = false;
        startForeground(1, Notices.build(this, "A gravar", name, true));
        final PowerManager.WakeLock lock = ((PowerManager) getSystemService(POWER_SERVICE))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "minhatv:gravar");
        lock.acquire(minutes * 60000L + 60000);
        final File out = new File(folder(this), current);
        new Thread(() -> {
            String result;
            try {
                record(url, out, System.currentTimeMillis() + minutes * 60000L);
                result = "Gravação terminada: " + name;
            } catch (Exception e) {
                result = "A gravação falhou: " + e.getMessage();
            }
            if (out.length() == 0) out.delete();
            if (lock.isHeld()) lock.release();
            final String message = result;
            new Handler(Looper.getMainLooper()).post(() -> {
                current = null;
                stopForeground(true);
                ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                        .notify(2, Notices.build(this, "Gravação", message, false));
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                stopSelf();
            });
        }).start();
        return START_NOT_STICKY;
    }

    private static HttpURLConnection open(String url) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", "Lavf53.32.100");
            int code = c.getResponseCode();
            if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                url = new URL(c.getURL(), c.getHeaderField("Location")).toString();
                c.disconnect();
                continue;
            }
            if (code >= 400) throw new IOException("o servidor respondeu " + code);
            return c;
        }
        throw new IOException("demasiados redirecionamentos");
    }

    private void record(String url, File file, long end) throws IOException {
        byte[] buf = new byte[65536];
        int failures = 0;
        try (OutputStream out = new FileOutputStream(file)) {
            while (!stop && System.currentTimeMillis() < end) {
                boolean received = false;
                HttpURLConnection c = null;
                try {
                    c = open(url);
                    try (InputStream in = c.getInputStream()) {
                        int n;
                        while (!stop && System.currentTimeMillis() < end && (n = in.read(buf)) > 0) {
                            if (!received && new String(buf, 0, Math.min(n, 7), "US-ASCII").startsWith("#EXTM3U")) {
                                throw new UnsupportedOperationException("este canal usa HLS, que não dá para gravar");
                            }
                            received = true;
                            out.write(buf, 0, n);
                            if (file.getParentFile().getUsableSpace() < 200_000_000L) {
                                throw new UnsupportedOperationException("o aparelho está sem espaço");
                            }
                        }
                    }
                } catch (UnsupportedOperationException e) {
                    throw new IOException(e.getMessage());
                } catch (IOException e) {
                    if (failures >= 4) throw e;
                } finally {
                    if (c != null) c.disconnect();
                }
                // A ligação caiu antes do fim: tenta de novo, com um limite.
                failures = received ? 0 : failures + 1;
                if (failures >= 5) throw new IOException("o canal não envia dados");
                if (!stop && System.currentTimeMillis() < end) {
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
