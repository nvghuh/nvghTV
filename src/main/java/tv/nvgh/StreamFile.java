package tv.nvgh;

import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Coalesce small extractor reads without crossing a hole in the TDLib file. */
final class StreamFile implements Closeable {
    private static final int BLOCK = 64 * 1024;
    private final RandomAccessFile input;
    private long cursor, begin, end;
    private byte[] block;

    StreamFile(RandomAccessFile input) { this.input = input; }

    int read(long pos, byte[] dst, int off, int len, long verifiedEnd) throws IOException {
        int count = (int)Math.min(len, verifiedEnd - pos);
        if (count <= 0) return 0;
        if (pos >= begin && pos + count <= end) {
            System.arraycopy(block, (int)(pos - begin), dst, off, count);
            return count;
        }
        if (cursor != pos) input.seek(pos);
        cursor = pos;
        if (count >= BLOCK) {
            int n = input.read(dst, off, count);
            if (n > 0) cursor += n;
            return n;
        }
        if (block == null) block = new byte[BLOCK];
        int n = input.read(block, 0, (int)Math.min(BLOCK, verifiedEnd - pos));
        if (n <= 0) return n;
        begin = pos;
        end = cursor = pos + n;
        count = Math.min(count, n);
        System.arraycopy(block, 0, dst, off, count);
        return count;
    }

    @Override public void close() throws IOException {
        block = null;
        input.close();
    }
}
