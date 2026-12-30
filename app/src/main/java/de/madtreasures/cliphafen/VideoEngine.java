package de.madtreasures.cliphafen;

import android.content.Context;
import android.net.Uri;

import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;

import java.io.File;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import kotlin.Unit;

final class VideoEngine {
    interface Progress {
        void update(int message, int percent);
    }

    private static final Pattern PERCENT = Pattern.compile("^clip:\\s*(\\d+)(?:\\.\\d+)?%");
    private final Context context;
    private final Progress progress;

    VideoEngine(Context context, Progress progress) {
        this.context = context;
        this.progress = progress;
    }

    static String format(int resolution) {
        if (resolution != 360 && resolution != 720 && resolution != 1080) {
            throw new IllegalArgumentException("Unsupported resolution");
        }
        String mp4 = "[ext=mp4][height<=" + resolution + "]";
        // Prefer broadly playable H.264 + AAC. Some videos only have a muxed stream.
        return "bv" + mp4 + "[vcodec^=avc1]+ba[ext=m4a]/b" + mp4
                + "/bv" + mp4 + "+ba[ext=m4a]";
    }

    Uri download(String url, int resolution) throws Exception {
        File working = new File(context.getCacheDir(), "transfer");
        clear(working);
        if (!working.mkdirs()) throw new IOException("No work directory");
        try {
            YoutubeDL loader = YoutubeDL.getInstance();
            // The library extracts its raw resource only once. Reset that copy on APK upgrades.
            File executable = new File(context.getNoBackupFilesDir(),
                    YoutubeDL.baseName + "/" + YoutubeDL.ytdlpDirName + "/" + YoutubeDL.ytdlpBin);
            if (executable.lastModified() < new File(context.getApplicationInfo().sourceDir).lastModified()) {
                if (executable.exists() && !executable.delete()) throw new IOException("Cannot update engine");
            }
            loader.init(context);
            FFmpeg.getInstance().init(context);
            if (Thread.interrupted()) throw new InterruptedException();
            progress.update(R.string.checking, -1);

            YoutubeDLRequest request = new YoutubeDLRequest(url)
                    .addOption("--ignore-config")
                    .addOption("--no-playlist")
                    .addOption("--match-filters", "!is_live")
                    .addOption("--socket-timeout", 20)
                    .addOption("--retries", 3)
                    .addOption("--fragment-retries", 3)
                    .addOption("--abort-on-unavailable-fragments")
                    .addOption("--windows-filenames")
                    .addOption("--no-mtime")
                    .addOption("-f", format(resolution))
                    .addOption("--merge-output-format", "mp4")
                    .addOption("-o", new File(working, "%(title).120B [%(id)s].%(ext)s").getPath())
                    .addOption("--newline")
                    .addOption("--progress-delta", "0.5")
                    .addOption("--progress-template", "download:clip:%(progress._percent_str)s");

            loader.execute(request, null, (percent, eta, line) -> {
                Matcher match = PERCENT.matcher(line);
                if (match.find()) {
                    progress.update(R.string.downloading, Integer.parseInt(match.group(1)));
                } else if (line.startsWith("[Merger]")) {
                    progress.update(R.string.merging, -1);
                }
                return Unit.INSTANCE;
            });

            if (Thread.interrupted()) throw new InterruptedException();
            File[] files = working.listFiles(f -> f.isFile() && f.getName().endsWith(".mp4"));
            if (files == null || files.length != 1 || files[0].length() == 0) {
                throw new IOException("No complete MP4");
            }
            progress.update(R.string.publishing, -1);
            return VideoStore.publish(context.getContentResolver(), files[0]);
        } finally {
            clear(working);
        }
    }

    private static void clear(File dir) {
        File[] files = dir.listFiles();
        if (files != null) for (File file : files) file.delete();
        dir.delete();
    }
}
