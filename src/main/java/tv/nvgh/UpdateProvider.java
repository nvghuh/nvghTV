package tv.nvgh;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

/** A one-file, read-only URI for Android's installer. No directory paths are accepted. */
public final class UpdateProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://tv.nvgh.update/nvghTV.apk");
    static final String MIME = "application/vnd.android.package-archive";
    static File file(Context c) { return new File(c.getCacheDir(),"nvghTV.apk"); }
    public boolean onCreate() { return true; }
    public String getType(Uri uri) { return URI.equals(uri) ? MIME : null; }

    public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
        if (!URI.equals(uri) || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file(getContext()),ParcelFileDescriptor.MODE_READ_ONLY);
    }

    public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order) {
        if (!URI.equals(uri)) return null;
        File apk=file(getContext());
        if (projection==null) projection=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor cursor=new MatrixCursor(projection,1);
        MatrixCursor.RowBuilder row=cursor.newRow();
        for (String column:projection) {
            if (OpenableColumns.DISPLAY_NAME.equals(column)) row.add(apk.getName());
            else if (OpenableColumns.SIZE.equals(column)) row.add(apk.length());
            else row.add(null);
        }
        return cursor;
    }

    public Uri insert(Uri uri,ContentValues values) { throw new UnsupportedOperationException(); }
    public int delete(Uri uri,String s,String[] args) { throw new UnsupportedOperationException(); }
    public int update(Uri uri,ContentValues v,String s,String[] args) { throw new UnsupportedOperationException(); }
}
