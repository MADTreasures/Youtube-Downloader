package de.madtreasures.cliphafen;

import android.content.Context;
import android.net.Uri;

import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import kotlin.Unit;

final class VideoEngine {
    private static final Pattern PERCENT = Pattern.compile(
            "^video:\\s*(\\d{1,3})(?:\\.\\d+)?%[|]([^|]*)[|](.*)$");
    private static boolean initialized;
    private final Context context;
    private final DownloadQueue.Progress progress;

    VideoEngine(Context context, DownloadQueue.Progress progress) {
        this.context = context;
        this.progress = progress;
    }

    // Reuse local components while keeping each transfer in its own working directory.
    private static synchronized void initialize(Context context) throws Exception {
        if (initialized) return;
        File[] stale = context.getCacheDir().listFiles(file -> file.isDirectory()
                && (file.getName().equals("transfer") || file.getName().startsWith("video-transfer-")));
        if (stale != null) for (File dir : stale) clear(dir);
        File executable = new File(context.getNoBackupFilesDir(),
                YoutubeDL.baseName + "/" + YoutubeDL.ytdlpDirName + "/" + YoutubeDL.ytdlpBin);
        if (executable.lastModified() < new File(context.getApplicationInfo().sourceDir).lastModified()
                && executable.exists() && !executable.delete()) throw new IOException("Cannot update engine");
        YoutubeDL.getInstance().init(context);
        FFmpeg.getInstance().init(context);
        initialized = true;
    }

    static String format(int resolution) {
        if (resolution == 0) return "wv[ext=mp4]+wa[ext=m4a]/w[ext=mp4]";
        if (resolution != 360 && resolution != 720 && resolution != 1080) {
            throw new IllegalArgumentException("Unsupported resolution");
        }
        String mp4 = "[ext=mp4][height<=" + resolution + "]";
        // Prefer broadly playable H.264 + AAC. Some videos only have a muxed stream.
        return "bv" + mp4 + "[vcodec^=avc1]+ba[ext=m4a]/b" + mp4
                + "/bv" + mp4 + "+ba[ext=m4a]";
    }

    Uri download(String url, int resolution) throws Exception {
        initialize(context);
        if (Thread.interrupted()) throw new InterruptedException();
        File working = Files.createTempDirectory(context.getCacheDir().toPath(), "video-transfer-").toFile();
        boolean guest = false;
        try {
            progress.update(R.string.checking, -1, null);
            YoutubeDLRequest request = new YoutubeDLRequest(url)
                    .addOption("--ignore-config")
                    .addOption("--no-playlist")
                    .addOption("--match-filters", "!is_live")
                    .addOption("--socket-timeout", 20)
                    .addOption("--sleep-requests", "0.75")
                    .addOption("--extractor-retries", 0)
                    .addOption("--retries", 1)
                    .addOption("--fragment-retries", 1)
                    .addOption("--retry-sleep", "5")
                    .addOption("--abort-on-unavailable-fragments")
                    .addOption("--windows-filenames")
                    .addOption("--no-mtime")
                    .addOption("-f", format(resolution))
                    .addOption("--merge-output-format", "mp4")
                    .addOption("-o", new File(working, "%(title).120B [%(id)s].%(ext)s").getPath())
                    .addOption("--newline")
                    .addOption("--progress-delta", "0.5")
                    .addOption("--progress-template", "download:video:%(progress._percent_str)s|%(info.vcodec)s|%(info.title).160s");

            guest = GuestSession.applyOnce(url, working, request);
            YoutubeDL.getInstance().execute(request, working.getName(), (percent, eta, line) -> {
                Matcher match = PERCENT.matcher(line);
                if (match.find()) {
                    int message = "none".equals(match.group(2)) ? R.string.audio : R.string.downloading;
                    String title = match.group(3).trim();
                    progress.update(message, Integer.parseInt(match.group(1)),
                            title.isEmpty() || title.equals("NA") ? null : title);
                } else if (line.startsWith("[Merger]")) {
                    progress.update(R.string.merging, -1, null);
                }
                return Unit.INSTANCE;
            });

            if (Thread.interrupted()) throw new InterruptedException();
            File[] files = working.listFiles(f -> f.isFile() && f.getName().endsWith(".mp4"));
            if (files == null || files.length != 1 || files[0].length() == 0) {
                throw new IOException("No complete MP4");
            }
            progress.update(R.string.publishing, -1, null);
            return VideoStore.publish(context.getContentResolver(), files[0]);
        } catch (Exception failure) {
            if (guest && DownloadFailure.classify(failure).message() == R.string.verification_required) {
                throw new DownloadFailure.GuestRejected();
            }
            throw failure;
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
