package de.madtreasures.cliphafen;

import com.yausername.youtubedl_android.YoutubeDLRequest;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Only first-party guest preferences and visitor state from this app's own WebView. */
final class GuestSession {
    private static final Set<String> GUEST = new HashSet<>(Arrays.asList(
            "VISITOR_INFO1_LIVE", "VISITOR_PRIVACY_METADATA", "YSC", "PREF", "SOCS", "CONSENT"));
    private static String video;
    private static String guest;
    private static long issued;

    static String filtered(String header) {
        if (header == null) return "";
        StringBuilder rows = new StringBuilder();
        Set<String> seen = new HashSet<>();
        for (String part : header.split(";")) {
            int sep = part.indexOf('=');
            if (sep < 1) continue;
            String name = part.substring(0, sep).trim();
            String value = part.substring(sep + 1);
            if (GUEST.contains(name) && value.matches("[!-~]{1,4096}") && seen.add(name)) {
                rows.append(".youtube.com\tTRUE\t/\tTRUE\t0\t").append(name).append('\t').append(value).append('\n');
            }
        }
        return rows.toString();
    }

    static synchronized boolean prepare(String url, String header) {
        clear();
        String state = filtered(header);
        if (state.isEmpty()) return false;
        video = url;
        guest = state;
        issued = System.nanoTime();
        return true;
    }

    static synchronized void clear() {
        video = null;
        guest = null;
    }

    static synchronized boolean applyOnce(String url, File work, YoutubeDLRequest request) throws IOException {
        if (!url.equals(video)) return false;
        String rows = guest;
        clear();
        if (System.nanoTime() - issued > TimeUnit.MINUTES.toNanos(2)) return false;
        File jar = new File(work, "guest.txt");
        Files.write(jar.toPath(), ("# Netscape HTTP Cookie File\n" + rows).getBytes(StandardCharsets.UTF_8));
        request.addOption("--cookies", jar.getAbsolutePath());
        return true;
    }
}
