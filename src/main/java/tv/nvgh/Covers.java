package tv.nvgh;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static tv.nvgh.Td.q;

/** UI-thread subscriptions. A slot covers both the download and the subsequent decode. */
final class Covers {
    interface Result { void show(Bitmap bitmap); }
    private static final int LIMIT = 3;
    private final Main a;
    private final ExecutorService decoder = Executors.newSingleThreadExecutor(r -> new Thread(() -> {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        r.run();
    }, "cover-decoder"));
    private final LruCache<Integer,Bitmap> cache = new LruCache<Integer,Bitmap>(
            (int) Math.min(12L << 20, Runtime.getRuntime().maxMemory() / 12)) {
        @Override protected int sizeOf(Integer id, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private final HashMap<Integer,Job> jobs = new HashMap<>();
    private final ArrayDeque<Job> queue = new ArrayDeque<>();
    private int active;
    private boolean paused, closed;

    private static final class Job {
        final int id;
        final ArrayList<ImageView> targets = new ArrayList<>();
        String path;
        boolean downloading, requested;
        volatile boolean cancelled;
        Job(Video v) { id = v.thumbnail; path = v.localThumbnail; }
    }

    Covers(Main activity) { a = activity; }

    void bind(ImageView image, Video video) {
        int id = video.thumbnail;
        if (id == 0 || closed) return;
        Bitmap hit = cache.get(id);
        if (hit != null) { image.setImageBitmap(hit); return; }
        Job job = jobs.get(id);
        if (job == null) {
            job = new Job(video);
            jobs.put(id, job);
            queue.add(job);
        }
        job.targets.add(image);
        image.setTag(job);
        pump();
    }

    void unbind(ImageView image) {
        image.setImageDrawable(null);
        Job job = (Job) image.getTag();
        if (job == null) return;
        image.setTag(null);
        job.targets.remove(image);
        if (!job.targets.isEmpty()) return;
        job.cancelled = true;
        jobs.remove(job.id);
        if (!queue.remove(job)) {
            active--;
            if (job.downloading)
                a.td.send(q("cancelDownloadFile","file_id",job.id,"only_if_pending",false), null);
        }
    }

    void pause(boolean value) {
        paused = value;
        if (!value) pump();
    }

    void pump() {
        while (!closed && !paused && a.player == null && active < LIMIT && !queue.isEmpty()) {
            Job job = queue.remove();
            active++;
            if (!job.path.isEmpty()) {
                decode(job.path, a.px(216), a.px(121), job, bitmap -> {
                    if (bitmap == null && !job.requested) {
                        // TDLib may have evicted a previously complete file.
                        job.path = "";
                        active--;
                        queue.addFirst(job);
                        pump();
                    } else finish(job, bitmap);
                });
            } else {
                job.requested = job.downloading = true;
                a.td.send(q("downloadFile","file_id",job.id,"priority",2,"synchronous",true), file -> {
                    if (closed || job.cancelled) return;
                    job.downloading = false;
                    job.path = Video.localPath(file);
                    if (job.path.isEmpty()) { finish(job, null); return; }
                    active--;
                    queue.addFirst(job);
                    pump();
                });
            }
        }
    }

    private void finish(Job job, Bitmap bitmap) {
        jobs.remove(job.id);
        active--;
        if (bitmap != null) cache.put(job.id, bitmap);
        for (ImageView image : job.targets) {
            image.setTag(null);
            if (bitmap != null) image.setImageBitmap(bitmap);
        }
        pump();
    }

    void decode(String path, int width, int height, Result callback) {
        decode(path, width, height, null, callback);
    }

    private void decode(String path, int width, int height, Job job, Result callback) {
        if (closed) return;
        decoder.execute(() -> {
            if (job != null && job.cancelled) return;
            Bitmap bitmap = read(path, width, height);
            a.runOnUiThread(() -> {
                if (!closed && (job == null || !job.cancelled)) callback.show(bitmap);
            });
        });
    }

    private static Bitmap read(String path, int width, int height) {
        try (FileInputStream input = new FileInputStream(path)) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(input, null, opts);
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null;
            opts.inSampleSize = ImageSampling.sample(opts.outWidth, opts.outHeight, width, height);
            opts.inJustDecodeBounds = false;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            input.getChannel().position(0);
            return BitmapFactory.decodeStream(input, null, opts);
        } catch (IOException | IllegalArgumentException ignored) {
            return null;
        }
    }

    void trim() { cache.evictAll(); }
    void close() {
        closed = true;
        decoder.shutdownNow();
        trim();
    }
}
