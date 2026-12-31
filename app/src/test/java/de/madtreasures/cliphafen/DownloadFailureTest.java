package de.madtreasures.cliphafen;

import static org.junit.Assert.assertEquals;

import java.io.IOException;
import org.junit.Test;

public class DownloadFailureTest {
    private static void check(String log, int message, boolean pause) {
        assertEquals(new DownloadFailure(message, pause), DownloadFailure.classify(new Exception(log)));
    }

    @Test public void verificationAndRateLimitsStopPendingTransfers() {
        check("ERROR: [youtube] id: Sign in to confirm you're not a bot", R.string.verification_required, true);
        check("ERROR: Video unavailable. YouTube is requiring a captcha challenge before playback",
                R.string.verification_required, true);
        check("ERROR: [youtube] The current session has been rate-limited by YouTube for up to an hour.",
                R.string.rate_limited, true);
        check("ERROR: HTTP Error 429: Too Many Requests", R.string.too_many_requests, true);
        check("ERROR: unable to download video data: HTTP Error 403: Forbidden", R.string.forbidden, true);
        check("ERROR: unusual traffic from your computer network", R.string.verification_required, true);
    }

    @Test public void unrelatedWarningsAndVideoIdsDoNotOverrideFinalFailure() {
        check("WARNING: HTTP Error 403: Forbidden\nWARNING: some formats unavailable\n"
                + "\u001b[0;31mERROR:\u001b[0m [youtube] 403abcdef01: Connection timed out", R.string.network_error, false);
        check("ERROR: HTTP Error 403\nERROR: HTTP Error 503: Service Unavailable", R.string.server_error, false);
        check("ERROR: Tunnel connection failed: 403 Forbidden", R.string.network_error, false);
        check("ERROR: [youtube] 403abcdef01: Requested format is not available", R.string.no_format, false);
        check("ERROR: [youtube] 403abcdef01: Unknown issue", R.string.download_error, false);
    }

    @Test public void individualVideosHaveSeparateMessages() {
        check("ERROR: Sign in to confirm your age", R.string.age_restricted, false);
        check("ERROR: Private video. Sign in if you have access", R.string.private_video, false);
        check("ERROR: Video unavailable. Join this channel", R.string.members_only, false);
        check("ERROR: This video is unavailable in your country", R.string.region_restricted, false);
        check("ERROR: Sign in to watch this video", R.string.login_required, false);
        check("ERROR: [youtube] id: Video unavailable", R.string.video_unavailable, false);
        check("No space left on device", R.string.storage_full, false);
        assertEquals(R.string.storage_error, DownloadFailure.classify(new IOException("MediaStore output unavailable")).message());
    }
}
