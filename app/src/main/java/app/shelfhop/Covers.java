package app.shelfhop;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Loads cover pictures from Amazon's image server, with a small memory and disk cache. */
final class Covers {
    private final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
            return b.getByteCount();
        }
    };
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final File dir;

    Covers(Context c) {
        dir = new File(c.getCacheDir(), "covers");
        dir.mkdirs();
    }

    void load(ImageView view, String url) {
        view.setTag(url);
        if (url == null || url.isEmpty()) {
            view.setImageDrawable(null);
            return;
        }
        Bitmap hit = memory.get(url);
        if (hit != null) {
            view.setImageBitmap(hit);
            return;
        }
        view.setImageDrawable(null);
        pool.execute(() -> {
            Bitmap b = fetch(url);
            if (b == null) return;
            memory.put(url, b);
            main.post(() -> {
                if (url.equals(view.getTag())) view.setImageBitmap(b);
            });
        });
    }

    private Bitmap fetch(String url) {
        File f = new File(dir, Integer.toHexString(url.hashCode()) + ".jpg");
        try {
            if (f.exists()) {
                Bitmap b = BitmapFactory.decodeFile(f.getPath());
                if (b != null) return b;
            }
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            byte[] data;
            try {
                if (c.getResponseCode() != 200) return null;
                data = Http.readAll(c.getInputStream(), 4 * 1024 * 1024);
            } finally {
                c.disconnect();
            }
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(data);
            }
            return BitmapFactory.decodeByteArray(data, 0, data.length);
        } catch (Exception e) {
            return null;
        }
    }

    void clearDisk() {
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) f.delete();
    }
}
