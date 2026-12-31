package de.madtreasures.cliphafen;

import com.yausername.youtubedl_android.YoutubeDLRequest;
import java.io.File;
import java.nio.file.Files;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class GuestSessionTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void excludesAccountStateAndMalformedValues() {
        assertEquals("", GuestSession.filtered("SID=never; LOGIN_INFO=never; other=123; PREF=x\nfake"));
        assertEquals("", GuestSession.filtered(null));
        assertEquals(".youtube.com\tTRUE\t/\tTRUE\t0\tPREF\tx=y\n",
                GuestSession.filtered("PREF=x=y; PREF=duplicate; SID=private"));
    }

    @Test public void bindsGuestAttemptToOneExactVideo() throws Exception {
        String url = "https://www.youtube.com/watch?v=abc_DEf-123";
        YoutubeDLRequest request = new YoutubeDLRequest(url);
        assertTrue(GuestSession.prepare(url, "PREF=example; SID=secret"));
        assertFalse(GuestSession.applyOnce("other", tmp.getRoot(), request));
        assertTrue(GuestSession.applyOnce(url, tmp.getRoot(), request));
        assertFalse(GuestSession.applyOnce(url, tmp.getRoot(), request));
        String file = new String(Files.readAllBytes(new File(request.getOption("--cookies")).toPath()), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(file.contains("example"));
        assertFalse(file.contains("secret"));
    }

    @Test public void rejectionStopsBatchAndDoesNotLaunchAnotherCheck() {
        DownloadFailure result = DownloadFailure.classify(new DownloadFailure.GuestRejected());
        assertTrue(result.pauseWaiting());
        assertEquals(R.string.guest_rejected, result.message());
    }
}
