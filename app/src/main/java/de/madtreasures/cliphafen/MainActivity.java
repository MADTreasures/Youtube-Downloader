package de.madtreasures.cliphafen;

import android.Manifest;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.format.Formatter;
import android.text.style.ImageSpan;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.Lifecycle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.madtreasures.cliphafen.DownloadQueue.Item;
import de.madtreasures.cliphafen.DownloadQueue.Phase;
import de.madtreasures.cliphafen.DownloadQueue.Snapshot;

public final class MainActivity extends ComponentActivity {
    private final ExecutorService storage = Executors.newSingleThreadExecutor();
    private EditText link;
    private Button download;
    private RadioGroup qualities;
    private TextView count;
    private TextView feedback;
    private LinearLayout queue;
    private LinearLayout recent;
    private List<String> links = Collections.emptyList();
    private int savedCount;
    private String runningUrl;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        setupWindow();
        link = findViewById(R.id.link);
        count = findViewById(R.id.count);
        download = findViewById(R.id.download);
        qualities = findViewById(R.id.qualities);
        feedback = findViewById(R.id.feedback);
        recent = findViewById(R.id.recent);
        queue = findViewById(R.id.queue);
        link.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void afterTextChanged(Editable s) {}
            public void onTextChanged(CharSequence s, int start, int before, int length) {
                updateSelection(s);
            }
        });
        updateSelection(link.getText());
        link.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN &&
                    (v.canScrollVertically(1) || v.canScrollVertically(-1))) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
            }
            return false;
        });
        findViewById(R.id.paste).setOnClickListener(v -> {
            StringBuilder text = new StringBuilder();
            collectClip(text, getSystemService(ClipboardManager.class).getPrimaryClip());
            appendLinks(text, R.string.no_clip);
        });
        findViewById(R.id.clear).setOnClickListener(v -> link.setText(""));
        findViewById(R.id.cancel_all).setOnClickListener(v -> cancel(null));
        download.setOnClickListener(v -> startDownloads());
        findViewById(R.id.show_all).setOnClickListener(v ->
                open(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)));
        findViewById(R.id.info).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.info).setMessage(R.string.info_body)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(R.string.source, (dialog, which) -> open(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/MADTreasures/Youtube-Downloader")))).show());

        DownloadService.status().observe(this, this::render);
        if (saved == null) handleShare(getIntent());
    }

    private void setupWindow() {
        float density = getResources().getDisplayMetrics().density;
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.screen), (screen, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            int width = getResources().getDisplayMetrics().widthPixels;
            int side = Math.max(0, (width - Math.round(560 * density)) / 2);
            screen.setPadding(Math.max(side, bars.left), bars.top, Math.max(side, bars.right),
                    bars.bottom + Math.round(24 * density));
            return insets;
        });
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShare(intent);
    }

    private void handleShare(Intent intent) {
        StringBuilder text = new StringBuilder();
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            CharSequence value = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (value != null) text.append(value);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction())) {
            List<CharSequence> values = intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT);
            if (values != null) for (CharSequence value : values) text.append(value).append('\n');
        } else return;
        collectClip(text, intent.getClipData());
        appendLinks(text, R.string.invalid);
        findViewById(R.id.screen).scrollTo(0, 0);
    }

    private static void collectClip(StringBuilder text, ClipData clip) {
        if (clip == null) return;
        for (int i = 0; i < clip.getItemCount(); i++) {
            CharSequence value = clip.getItemAt(i).getText();
            if (value != null) text.append('\n').append(value);
        }
    }

    private void appendLinks(CharSequence text, int error) {
        List<String> incoming = VideoLink.parse(text);
        if (incoming.isEmpty()) {
            showFeedback(error);
            return;
        }
        LinkedHashSet<String> all = new LinkedHashSet<>(links);
        if (!all.addAll(incoming)) {
            Toast.makeText(this, R.string.already_added, Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder combined = new StringBuilder();
        for (String url : all) {
            if (combined.length() > 0) combined.append('\n');
            combined.append("https://").append(VideoLink.shortUrl(url));
        }
        if (combined.length() > 32768) {
            showFeedback(R.string.input_full);
            return;
        }
        link.setText(combined);
        link.setSelection(link.length());
    }

    private void updateSelection(CharSequence text) {
        feedback.setVisibility(View.GONE);
        links = VideoLink.parse(text);
        int n = links.size();
        findViewById(R.id.clear).setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
        count.setText(text.length() == 0 ? getString(R.string.hint_lines)
                : getResources().getQuantityString(R.plurals.recognized, n, n));
        count.setTextColor(getColor(n > 0 ? R.color.accent : R.color.subtle));
        String caption = n == 0 ? getString(R.string.download)
                : getResources().getQuantityString(R.plurals.start_batch, n, n);
        SpannableString label = new SpannableString("\uFFFC  " + caption);
        label.setSpan(new ImageSpan(this, R.drawable.ic_download, ImageSpan.ALIGN_CENTER),
                0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        download.setText(label);
    }

    private void startDownloads() {
        if (links.isEmpty()) {
            showFeedback(R.string.invalid);
            return;
        }
        List<String> pending = new ArrayList<>(links);
        for (Item item : DownloadService.status().getValue().items()) {
            if (!item.phase().retryable()) pending.remove(item.url());
        }
        if (pending.isEmpty()) {
            showFeedback(R.string.already_running);
            return;
        }
        int choice = qualities.getCheckedRadioButtonId();
        int resolution = choice == R.id.smallest ? 0 : choice == R.id.low ? 360 : choice == R.id.high ? 1080 : 720;
        if (!enqueue(pending, resolution)) return;
        link.clearFocus();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(link.getWindowToken(), 0);
        link.setText("");
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED && !getPreferences(0).getBoolean("asked", false)) {
            getPreferences(0).edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private boolean enqueue(List<String> urls, int quality) {
        try {
            DownloadService.enqueue(this, urls, quality);
            return true;
        } catch (IllegalStateException | SecurityException e) {
            showFeedback(R.string.service_error);
            return false;
        }
    }

    private void cancel(String url) {
        try {
            startService(DownloadService.cancel(this, url));
        } catch (IllegalStateException | SecurityException e) {
            showFeedback(R.string.service_error);
        }
    }

    private void showFeedback(int message) {
        feedback.setVisibility(View.VISIBLE);
        feedback.setText(message);
    }

    void render(Snapshot snapshot) {
        findViewById(R.id.queue_header).setVisibility(snapshot.items().isEmpty() ? View.GONE : View.VISIBLE);
        findViewById(R.id.cancel_all).setVisibility(snapshot.remaining() > 1 ? View.VISIBLE : View.GONE);
        // Open only on a new verification failure while this screen is in the foreground.
        // Returning from the browser, rotating or restoring an old failure must not open it again.
        String previous = runningUrl;
        runningUrl = null;
        Item verification = null;
        int index = 0;
        for (Item item : snapshot.items()) {
            if (item.phase() == Phase.RUNNING) runningUrl = item.url();
            if (item.phase() == Phase.FAILED && item.message() == R.string.verification_required
                    && item.url().equals(previous)) verification = item;
            View row = queue.getChildAt(index++);
            if (row == null) {
                row = getLayoutInflater().inflate(R.layout.queue_item, queue, false);
                queue.addView(row);
            }
            if (!item.equals(row.getTag())) bindItem(row, item);
        }
        if (index < queue.getChildCount()) queue.removeViews(index, queue.getChildCount() - index);
        if (snapshot.saved() > savedCount) refreshVideos();
        savedCount = snapshot.saved();
        if (verification != null && getLifecycle().getCurrentState() == Lifecycle.State.RESUMED) {
            checkInBrowser(verification);
        }
    }

    private void checkInBrowser(Item item) {
        if (!VideoLink.parse(item.url()).equals(Collections.singletonList(item.url()))) return;
        open(new Intent(this, GuestActivity.class).setData(Uri.parse(item.url()))
                .putExtra("quality", item.quality()));
    }

    private void sendToDrive(Uri uri) {
        Intent share = new Intent(Intent.ACTION_SEND).setType("video/mp4")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        share.setClipData(ClipData.newRawUri("MP4", uri));
        Toast.makeText(this, R.string.drive_hint, Toast.LENGTH_LONG).show();
        try {
            startActivity(share.setPackage("com.google.android.apps.docs"));
        } catch (ActivityNotFoundException | SecurityException e) {
            open(Intent.createChooser(share.setPackage(null), getString(R.string.drive)));
        }
    }

    private void bindItem(View row, Item item) {
        row.setTag(item);
        TextView title = row.findViewById(R.id.title);
        TextView status = row.findViewById(R.id.status);
        TextView percent = row.findViewById(R.id.percent);
        ProgressBar bar = row.findViewById(R.id.progress);
        View cancel = row.findViewById(R.id.cancel);
        View retry = row.findViewById(R.id.retry);
        boolean failed = item.phase() == Phase.FAILED;
        boolean active = item.phase() == Phase.RUNNING;
        String label = switch (item.phase()) {
            case WAITING -> item.delay() > 0 ? getString(R.string.delay, item.delay()) : getString(R.string.waiting);
            case STOPPING -> getString(R.string.cancelling);
            case PAUSED -> getString(R.string.paused);
            case FAILED, RUNNING -> getString(item.message() == 0 ? R.string.preparing : item.message());
        };
        title.setText(item.title());
        status.setText(item.quality() == 0 ? getString(R.string.small_status, label)
                : getString(R.string.transfer_status, item.quality(), label));
        status.setTextColor(getColor(failed ? R.color.error : R.color.subtle));
        percent.setVisibility(item.percent() < 0 ? View.GONE : View.VISIBLE);
        if (item.percent() >= 0) percent.setText(getString(R.string.transfer_percent, item.percent()));
        bar.setVisibility(active ? View.VISIBLE : View.GONE);
        bar.setIndeterminate(item.percent() < 0);
        bar.setProgress(Math.max(0, item.percent()));
        cancel.setContentDescription(getString(item.phase().retryable() ? R.string.dismiss_item : R.string.cancel_item, item.title()));
        cancel.setEnabled(item.phase() != Phase.STOPPING);
        cancel.setOnClickListener(v -> cancel(item.url()));
        retry.setVisibility(item.phase().retryable() ? View.VISIBLE : View.GONE);
        retry.setContentDescription(getString(R.string.retry_item, item.title()));
        retry.setOnClickListener(v -> enqueue(Collections.singletonList(item.url()), item.quality()));
        View browser = row.findViewById(R.id.check_browser);
        browser.setVisibility(failed ? View.VISIBLE : View.GONE);
        browser.setOnClickListener(v -> checkInBrowser(item));
    }

    @Override protected void onStart() {
        super.onStart();
        refreshVideos();
    }

    private void refreshVideos() {
        storage.execute(() -> {
            try {
                List<VideoStore.Video> videos = VideoStore.recent(getContentResolver());
                runOnUiThread(() -> showVideos(videos));
            } catch (RuntimeException e) {
                runOnUiThread(() -> Toast.makeText(this, R.string.storage_error, Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void showVideos(List<VideoStore.Video> videos) {
        if (isDestroyed()) return;
        recent.removeAllViews();
        findViewById(R.id.empty).setVisibility(videos.isEmpty() ? View.VISIBLE : View.GONE);
        for (VideoStore.Video video : videos) {
            View row = getLayoutInflater().inflate(R.layout.video_item, recent, false);
            TextView title = row.findViewById(R.id.name);
            title.setText(video.name().replaceFirst(" \\[[a-zA-Z0-9_-]{11}\\]( \\(\\d+\\))?\\.mp4$", "$1"));
            TextView size = row.findViewById(R.id.size);
            size.setText(Formatter.formatFileSize(this, video.bytes()));
            row.findViewById(R.id.to_drive).setOnClickListener(v -> sendToDrive(video.uri()));
            row.setOnClickListener(v -> open(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(video.uri(), "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)));
            recent.addView(row);
        }
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.open_error, Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onDestroy() {
        storage.shutdownNow();
        super.onDestroy();
    }
}
