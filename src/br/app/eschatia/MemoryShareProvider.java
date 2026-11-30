package br.app.eschatia;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;

public final class MemoryShareProvider extends ContentProvider {
    private static final String AUTHORITY = "br.app.eschatia.memories";
    static final String MIME_TYPE = "text/markdown";

    static Uri uriFor(File file) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
                .appendPath(file.getName()).build();
    }

    @Override public boolean onCreate() {
        return true;
    }

    @Override public String getType(Uri uri) {
        return MIME_TYPE;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = resolve(uri);
        if (!"r".equals(mode) || file == null) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        String[] columns = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}
                : projection;
        MatrixCursor result = new MatrixCursor(columns, 1);
        File file = resolve(uri);
        if (file == null) return result;
        MatrixCursor.RowBuilder row = result.newRow();
        for (String column : columns) {
            switch (column) {
                case OpenableColumns.DISPLAY_NAME:
                    row.add(file.getName());
                    break;
                case OpenableColumns.SIZE:
                    row.add(file.length());
                    break;
                default:
                    row.add(null);
                    break;
            }
        }
        return result;
    }

    private File resolve(Uri uri) {
        List<String> segments = uri.getPathSegments();
        if (segments.size() != 1) return null;
        String name = segments.get(0);
        if (!name.matches("[a-z0-9-]+\\.md")) return null;
        File directory = new File(getContext().getFilesDir(), MemoryStore.DIRECTORY);
        try {
            File file = new File(directory, name).getCanonicalFile();
            return directory.getCanonicalFile().equals(file.getParentFile()) && file.isFile()
                    ? file : null;
        } catch (IOException error) {
            return null;
        }
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }

    @Override public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
