package de.madtreasures.cliphafen;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.InputStream;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okio.Buffer;
import okio.Okio;

@RunWith(AndroidJUnit4.class)
public class VideoEngineTest {
    /** A one-second DASH fixture made from FFmpeg testsrc2 and anullsrc. */
    @Test public void savesBothTracksAndListsTheFinishedVideo() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Context test = InstrumentationRegistry.getInstrumentation().getContext();
        try (MockWebServer server = new MockWebServer()) {
            for (String name : new String[]{"clip.mpd", "init-stream0.m4s", "chunk-stream0-00001.m4s",
                    "init-stream1.m4s", "chunk-stream1-00001.m4s"}) {
                try (InputStream stream = test.getAssets().open("dash/" + name)) {
                    Buffer body = new Buffer();
                    body.writeAll(Okio.source(stream));
                    server.enqueue(new MockResponse().setBody(body).setHeader("Content-Type",
                            name.endsWith("mpd") ? "application/dash+xml" : "application/octet-stream"));
                }
            }
            AtomicBoolean progress = new AtomicBoolean();
            VideoEngine engine = new VideoEngine(context, (message, percent, title) -> {
                if (percent > 0) progress.set(true);
            });
            Uri uri = engine.download(server.url("/clip.mpd").toString(), 720);
            MediaExtractor extractor = new MediaExtractor();
            try {
                assertTrue(progress.get());
                assertTrue(VideoStore.recent(context.getContentResolver()).stream()
                        .anyMatch(video -> video.uri().equals(uri) && video.bytes() > 0));
                extractor.setDataSource(context, uri, null);
                boolean video = false, audio = false;
                for (int index = 0; index < extractor.getTrackCount(); index++) {
                    String mime = Objects.requireNonNull(
                            extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME));
                    video |= mime.startsWith("video/");
                    audio |= mime.startsWith("audio/");
                }
                assertTrue(video && audio);
            } finally {
                extractor.release();
                context.getContentResolver().delete(uri, null, null);
            }
        }
    }
}
