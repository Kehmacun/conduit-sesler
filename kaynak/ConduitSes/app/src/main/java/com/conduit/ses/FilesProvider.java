package com.conduit.ses;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;

/**
 * Uygulamanın dışarı verdiği dosyaları (ör. paylaşılan klasör paketi) diğer uygulamalara salt okunur açar.
 * Sadece önbellekteki "out" klasörü; başka hiçbir dosya verilmez. androidx gerektirmemek için elle yazıldı.
 */
public class FilesProvider extends ContentProvider {
    static final String AUTH = "com.conduit.ses.files";

    static Uri uriFor(File f) {
        return new Uri.Builder().scheme("content").authority(AUTH)
                .appendPath(f.getParentFile().getName()).appendPath(f.getName()).build();
    }

    private File fileFor(Uri u) throws FileNotFoundException {
        List<String> seg = u.getPathSegments();
        if (seg.size() != 2) throw new FileNotFoundException();
        try {
            File root = MainActivity.outRoot(getContext()).getCanonicalFile();
            File f = new File(new File(root, seg.get(0)), seg.get(1)).getCanonicalFile();
            if (!f.getPath().startsWith(root.getPath() + File.separator) || !f.isFile()) throw new FileNotFoundException();
            return f;
        } catch (java.io.IOException e) {
            throw new FileNotFoundException();
        }
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && !mode.equals("r")) throw new FileNotFoundException("salt okunur");
        return ParcelFileDescriptor.open(fileFor(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] proj, String sel, String[] args, String sort) {
        File f;
        try { f = fileFor(uri); } catch (FileNotFoundException e) { return null; }
        if (proj == null) proj = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(proj, 1);
        Object[] row = new Object[proj.length];
        for (int i = 0; i < proj.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(proj[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(proj[i])) row[i] = f.length();
        }
        c.addRow(row);
        return c;
    }

    @Override
    public String getType(Uri uri) {
        String n = uri.getLastPathSegment();
        int d = n == null ? -1 : n.lastIndexOf('.');
        String m = d < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(n.substring(d + 1).toLowerCase());
        return m == null ? "application/octet-stream" : m;
    }

    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
