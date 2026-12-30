package tv.nvgh;

import android.media.MediaDataSource;
import java.io.*;
import java.util.Map;
import java.util.TreeMap;
import org.json.JSONObject;
import static tv.nvgh.Td.q;

/** A single TDLib download at a time, kept ahead of the decoder.
 * TDLib owns the sparse file on disk. StreamFile holds at most 64 KiB. */
final class Stream extends MediaDataSource {
    private static final long ALIGN = 512 * 1024, MIB = 1024 * 1024;
    private static final long TIMEOUT_MS = 40000;
    private final Td td;
    private final Td.Reply watcher = this::progress;
    private final int file;
    private final long size, ahead;
    private final TreeMap<Long,Long> available = new TreeMap<>();
    private boolean closed;
    private String path = "";
    private StreamFile input;
    private long position, requestId, serial, start, end;
    private long rangeStart, rangeEnd;
    private int failures;
    private volatile long buffered;

    Stream(Td td, int file, long size, int seconds) {
        this.td = td;
        this.file = file;
        this.size = size;
        // Roughly 18s at the video's average bitrate, bounded for low-storage TVs.
        ahead = seconds > 0 ? Math.max(4*MIB, Math.min(16*MIB, size/seconds*18)) : 8*MIB;
        td.fileListener = watcher;
    }

    @Override public long getSize() { return size; }
    float bufferedFraction() { return size > 0 ? (float)buffered/size : 0; }

    private long validUntil(long offset) {
        if (offset >= rangeStart && offset < rangeEnd) return rangeEnd;
        Map.Entry<Long,Long> range = available.floorEntry(offset);
        if (range == null || range.getValue() <= offset) return offset;
        rangeStart = range.getKey();
        rangeEnd = range.getValue();
        return rangeEnd;
    }

    private void mark(long first, long last) {
        if (first >= rangeStart && last <= rangeEnd) return;
        Map.Entry<Long,Long> previous = available.floorEntry(first);
        if (previous != null && previous.getValue() >= first) {
            first = previous.getKey();
            last = Math.max(last, previous.getValue());
        }
        Map.Entry<Long,Long> next;
        while ((next = available.higherEntry(first)) != null && next.getKey() <= last) {
            last = Math.max(last, next.getValue());
            available.remove(next.getKey());
        }
        available.put(first, last);
        rangeStart = first;
        rangeEnd = last;
    }

    // downloaded_size can include holes after seeks. Only a continuous prefix
    // starting at download_offset is safe, even if the sparse file looks full.
    private synchronized void progress(JSONObject f) {
        if (closed || f == null || f.optInt("id") != file) return;
        JSONObject local = f.optJSONObject("local");
        if (local == null || local.optString("path").isEmpty()) return;
        boolean complete = local.optBoolean("is_downloading_completed");
        long first = complete ? 0 : local.optLong("download_offset");
        long last = complete ? size : Math.min(size, first + local.optLong("downloaded_prefix_size"));
        path = local.optString("path");
        if (first < 0 || last <= first) return;
        mark(first, last);
        buffered = validUntil(position);
        notifyAll();
    }

    private synchronized void received(long token, JSONObject f) {
        if (closed || serial != token) return;
        requestId = 0;
        progress(f);
        if (validUntil(start) < end) {
            failures++;
        } else {
            failures = 0;
            pump();
        }
        notifyAll();
    }

    private void pump() {
        long frontier = validUntil(position);
        buffered = frontier;
        if (closed || frontier >= size || frontier - position >= ahead) return;
        if (failures > 0 && frontier > position) return;
        if (requestId != 0) {
            if (start <= frontier && frontier <= end) return;
            // A seek or MP4 index probe took us away from the previous window.
            // A different TDLib offset supersedes that request.
            td.forget(requestId);
        }
        long token = ++serial;
        start = frontier / ALIGN * ALIGN;
        // Fast first read after open/seek, then larger requests while playing.
        long chunk = frontier == position ? ALIGN : (frontier-position < 2*MIB ? MIB : 2*MIB);
        end = Math.min(size, start + chunk);
        requestId = td.request(q("downloadFile", "file_id", file, "priority", 32,
                "offset", start, "limit", end-start, "synchronous", true),
                f -> received(token, f));
    }

    @Override public synchronized int readAt(long pos, byte[] buf, int off, int len) throws IOException {
        if (closed || pos >= size) return -1;
        if (len == 0) return 0;
        if (pos < 0) throw new IOException("Negative file offset");
        if (pos != position) failures = 0;
        position = pos;
        long deadline = System.nanoTime()/1000000 + TIMEOUT_MS;
        while (!closed && validUntil(pos) == pos) {
            long left = deadline - System.nanoTime()/1000000;
            if (left <= 0 || failures >= 2) throw new IOException("Video range unavailable");
            pump();
            try { wait(left); }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException();
            }
        }
        if (closed) return -1;
        if (input == null) input = new StreamFile(new RandomAccessFile(path, "r"));
        int n = input.read(pos, buf, off, len, validUntil(pos));
        if (n <= 0) throw new EOFException("Incomplete video range");
        position = pos + n;
        pump();
        return n;
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        notifyAll();
        if (td.fileListener == watcher) {
            td.fileListener = null;
            td.send(q("cancelDownloadFile", "file_id", file, "only_if_pending", false), null);
            td.send(q("deleteFile", "file_id", file), null);
        }
        if (requestId != 0) td.forget(requestId);
        try { if (input != null) input.close(); } catch (IOException ignored) {}
    }
}
