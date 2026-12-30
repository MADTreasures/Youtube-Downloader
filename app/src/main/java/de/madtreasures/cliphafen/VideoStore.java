package de.madtreasures.cliphafen;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.MediaStore.Downloads;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Scoped storage. The media provider resolves duplicate names without overwriting files. */
final class VideoStore {
    private static final Uri COLLECTION = Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    private static final String DIRECTORY = Environment.DIRECTORY_DOWNLOADS + "/YouTube Downloader/";
    private static final String LEGACY_DIRECTORY = Environment.DIRECTORY_DOWNLOADS + "/ClipHafen/";

    record Video(Uri uri, String name, long bytes) {}

    static Uri publish(ContentResolver resolver, File file) throws IOException, InterruptedException {
        ContentValues values = new ContentValues();
        values.put(Downloads.DISPLAY_NAME, file.getName());
        values.put(Downloads.MIME_TYPE, "video/mp4");
        values.put(Downloads.RELATIVE_PATH, DIRECTORY);
        values.put(Downloads.IS_PENDING, 1);
        Uri uri = resolver.insert(COLLECTION, values);
        if (uri == null) throw new IOException("MediaStore insert failed");
        boolean published = false;
        try {
            try (FileInputStream source = new FileInputStream(file);
                 OutputStream target = resolver.openOutputStream(uri)) {
                if (target == null) throw new IOException("MediaStore output unavailable");
                byte[] buffer = new byte[128 * 1024];
                int count;
                while ((count = source.read(buffer)) != -1) {
                    if (Thread.interrupted()) throw new InterruptedException();
                    target.write(buffer, 0, count);
                }
            }
            values.clear();
            values.put(Downloads.IS_PENDING, 0);
            if (Thread.interrupted()) throw new InterruptedException();
            if (resolver.update(uri, values, null, null) != 1) throw new IOException("Publish failed");
            published = true;
            return uri;
        } finally {
            if (!published) resolver.delete(uri, null, null);
        }
    }

    static List<Video> recent(ContentResolver resolver) {
        List<Video> items = new ArrayList<>();
        String[] columns = {Downloads._ID, Downloads.DISPLAY_NAME, Downloads.SIZE};
        String filter = Downloads.RELATIVE_PATH + " IN (?, ?) AND " + Downloads.IS_PENDING + " = 0";
        try (Cursor cursor = resolver.query(COLLECTION, columns, filter,
                new String[]{DIRECTORY, LEGACY_DIRECTORY}, Downloads.DATE_ADDED + " DESC, " + Downloads._ID + " DESC")) {
            while (cursor != null && items.size() < 12 && cursor.moveToNext()) {
                Uri uri = ContentUris.withAppendedId(COLLECTION, cursor.getLong(0));
                items.add(new Video(uri, cursor.getString(1), cursor.getLong(2)));
            }
        }
        return items;
    }
}
