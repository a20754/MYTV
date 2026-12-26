package pt.minhatv.player;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Capas e logótipos, com cache em memória. */
final class Img {
    private static final ExecutorService IO = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
            return b.getByteCount();
        }
    };

    static void load(ImageView view, String url) {
        view.setTag(url);
        view.setImageBitmap(url.isEmpty() ? null : CACHE.get(url));
        if (url.isEmpty() || CACHE.get(url) != null) return;
        IO.execute(() -> {
            if (!url.equals(view.getTag())) return;
            try {
                URLConnection c = new URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 2;
                try (InputStream in = c.getInputStream()) {
                    Bitmap b = BitmapFactory.decodeStream(in, null, o);
                    if (b == null) return;
                    CACHE.put(url, b);
                    view.post(() -> {
                        if (url.equals(view.getTag())) view.setImageBitmap(b);
                    });
                }
            } catch (Exception ignored) {
                // sem imagem
            }
        });
    }
}
