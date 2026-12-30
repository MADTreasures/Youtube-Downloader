package de.madtreasures.cliphafen;

import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only canonical single-video URLs ever reach the download engine. */
final class VideoLink {
    private static final List<String> HOSTS = Arrays.asList("youtube.com", "www.youtube.com",
            "m.youtube.com", "music.youtube.com", "youtube-nocookie.com", "www.youtube-nocookie.com");
    private static final Pattern LINK = Pattern.compile("(?i)(?:^|[\\s,;<(])"
            + "((?:https?://)?(?:(?:www|m|music)\\.)?(?:youtube(?:-nocookie)?\\.com|youtu\\.be)/[^\\s,;>]+)");
    private static final Pattern VIDEO_ID = Pattern.compile("[a-zA-Z0-9_-]{11}");
    private static final String BASE = "https://www.youtube.com/watch?v=";

    static List<String> parse(CharSequence text) {
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        if (text != null) {
            Matcher links = LINK.matcher(text);
            while (links.find()) {
                String link = links.group(1).replaceFirst("[.!)]+$", "");
                try {
                    URI uri = URI.create(link.contains("://") ? link : "https://" + link);
                    String id = getId(uri);
                    if (id != null && VIDEO_ID.matcher(id).matches()) unique.add(BASE + id);
                } catch (IllegalArgumentException ignored) {
                    // Skip malformed links without losing valid entries later in the text.
                }
            }
        }
        return new ArrayList<>(unique);
    }

    static String shortUrl(String url) {
        return url.replace(BASE, "youtu.be/");
    }

    private static String getId(URI uri) {
        if (uri.getHost() == null || uri.getPort() != -1 || uri.getUserInfo() != null) return null;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getRawPath();
        if (host.equals("youtu.be") || host.equals("www.youtu.be")) {
            return path.substring(1).replaceFirst("/$", "");
        }
        if (!HOSTS.contains(host)) return null;
        if (path.equals("/watch") && uri.getRawQuery() != null) {
            for (String field : uri.getRawQuery().split("&")) {
                if (field.startsWith("v=")) return field.substring(2);
            }
        }
        String[] parts = path.split("/");
        if (parts.length == 3 && Arrays.asList("shorts", "embed", "live", "v").contains(parts[1])) {
            return parts[2];
        }
        return null;
    }
}
