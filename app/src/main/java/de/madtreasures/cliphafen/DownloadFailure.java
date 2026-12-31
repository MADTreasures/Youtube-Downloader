package de.madtreasures.cliphafen;

import java.io.IOException;
import java.util.Locale;
import java.util.regex.Pattern;

/** Interpret the final error locally. Never show or store raw logs, URLs or credentials. */
record DownloadFailure(int message, boolean pauseWaiting) {
    private static final Pattern ANSI = Pattern.compile("\u001b\\[[0-9;]*m");
    private static final Pattern SERVER_ERROR = Pattern.compile("\\bhttp(?: error)? 5\\d\\d\\b");

    private static DownloadFailure single(int message) {
        return new DownloadFailure(message, false);
    }

    static final class GuestRejected extends Exception {}

    static DownloadFailure classify(Exception error) {
        if (error instanceof GuestRejected) return new DownloadFailure(R.string.guest_rejected, true);
        // The library includes earlier warnings and retries in the same exception as the failure.
        String output = ANSI.matcher(String.valueOf(error.getMessage())).replaceAll("")
                .toLowerCase(Locale.ROOT);
        String text = output;
        for (String line : output.split("[\\r\\n]+")) {
            if (line.trim().startsWith("error:")) text = line;
        }
        if (text.contains("no space") || text.contains("enospc")) return single(R.string.storage_full);
        if (text.contains("not a bot") || text.contains("not a robot") || text.contains("captcha")
                || text.contains("unusual traffic") || text.contains("google.com/sorry/")) {
            return new DownloadFailure(R.string.verification_required, true);
        }
        if (text.contains("http error 429") || text.contains("http 429")
                || text.contains("too many requests")) {
            return new DownloadFailure(R.string.too_many_requests, true);
        }
        if (text.contains("rate-limited") || text.contains("rate limit exceeded")) {
            return new DownloadFailure(R.string.rate_limited, true);
        }
        if (text.contains("tunnel connection failed") || text.contains("proxyerror")) {
            return single(R.string.network_error);
        }
        if (text.contains("http error 403") || text.contains("http 403") || text.contains("403 forbidden")) {
            return new DownloadFailure(R.string.forbidden, true);
        }
        if (SERVER_ERROR.matcher(text).find() || text.contains("service unavailable")) {
            return single(R.string.server_error);
        }
        if (text.contains("confirm your age") || text.contains("age-restricted")
                || text.contains("age-verification")) return single(R.string.age_restricted);
        if (text.contains("private video") || text.contains("video is private")) return single(R.string.private_video);
        if (text.contains("members-only") || text.contains("join this channel")) return single(R.string.members_only);
        if (text.contains("in your country") || text.contains("in your region")) return single(R.string.region_restricted);
        if (text.contains("sign in") || text.contains("login required")) return single(R.string.login_required);
        if (text.contains("requested format") || text.contains("no complete mp4")
                || text.contains("no video formats")) return single(R.string.no_format);
        if (text.contains("timed out") || text.contains("network") || text.contains("resolve")
                || text.contains("connection") || text.contains("getaddrinfo")) return single(R.string.network_error);
        if (text.contains("video unavailable") || text.contains("video is unavailable")
                || text.contains("video has been removed") || text.contains("video is not available")
                || text.contains("video is no longer available")) return single(R.string.video_unavailable);
        return single(error instanceof IOException ? R.string.storage_error : R.string.download_error);
    }
}
