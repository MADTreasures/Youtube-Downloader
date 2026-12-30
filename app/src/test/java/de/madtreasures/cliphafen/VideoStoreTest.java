package de.madtreasures.cliphafen;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class VideoStoreTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private ContentResolver resolver;
    private StoreProvider provider;
    private File source;

    @Before public void setup() throws IOException {
        provider = Robolectric.setupContentProvider(StoreProvider.class, "media");
        provider.destination = temp.newFile();
        resolver = RuntimeEnvironment.getApplication().getContentResolver();
        source = temp.newFile("Ein Test.mp4");
        Files.write(source.toPath(), new byte[]{1, 2, 3, 4});
    }

    @Test public void publishesOnlyAfterCopyAndListsDownload() throws Exception {
        Uri video = VideoStore.publish(resolver, source);
        assertTrue(provider.published);
        assertFalse(provider.deleted);
        assertArrayEquals(Files.readAllBytes(source.toPath()), Files.readAllBytes(provider.destination.toPath()));
        assertEquals(video, VideoStore.recent(resolver).get(0).uri());
    }

    @Test public void failedWriteRemovesPendingEntry() {
        Uri directory = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Uri pending = ContentUris.withAppendedId(directory, 17);
        // Robolectric substitutes an output sink for FileNotFoundException.
        // Throw during the actual copy to model a full storage volume.
        shadowOf(resolver).registerOutputStream(pending, new OutputStream() {
            @Override public void write(int value) throws IOException {
                throw new IOException("No space left on device");
            }
        });
        assertThrows(IOException.class, () -> VideoStore.publish(resolver, source));
        assertFalse(provider.published);
        assertTrue(provider.deleted);
    }

    public static class StoreProvider extends ContentProvider {
        File destination;
        boolean published, deleted;

        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) { return "video/mp4"; }

        @Override public Uri insert(Uri uri, ContentValues values) {
            assertEquals("Download/YouTube Downloader/", values.getAsString(MediaStore.Downloads.RELATIVE_PATH));
            assertEquals("video/mp4", values.getAsString(MediaStore.Downloads.MIME_TYPE));
            assertEquals("1", values.getAsString(MediaStore.Downloads.IS_PENDING));
            return ContentUris.withAppendedId(uri, 17);
        }

        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            return ParcelFileDescriptor.open(destination, ParcelFileDescriptor.MODE_WRITE_ONLY);
        }

        @Override public int update(Uri uri, ContentValues values, String selection, String[] args) {
            assertEquals("0", values.getAsString(MediaStore.Downloads.IS_PENDING));
            assertEquals(4L, destination.length());
            published = true;
            return 1;
        }

        @Override public int delete(Uri uri, String selection, String[] args) {
            deleted = true;
            return 1;
        }

        @Override public Cursor query(Uri uri, String[] columns, String selection, String[] args, String sort) {
            MatrixCursor rows = new MatrixCursor(columns);
            if (published && !deleted) rows.addRow(new Object[]{17L, "Ein Test.mp4", 4L});
            return rows;
        }
    }
}
