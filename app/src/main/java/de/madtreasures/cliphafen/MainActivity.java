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

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends ComponentActivity {
    private final ExecutorService storage = Executors.newSingleThreadExecutor();
    private EditText link;
    private Button paste;
    private Button download;
    private RadioGroup qualities;
    private ProgressBar progress;
    private TextView feedback;
    private LinearLayout recent;
    private SpannableString downloadLabel;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        setupWindow();
        link = findViewById(R.id.link);
        paste = findViewById(R.id.paste);
        download = findViewById(R.id.download);
        qualities = findViewById(R.id.qualities);
        progress = findViewById(R.id.progress);
        feedback = findViewById(R.id.feedback);
        recent = findViewById(R.id.recent);
        downloadLabel = new SpannableString("\uFFFC  " + getString(R.string.download));
        downloadLabel.setSpan(new ImageSpan(this, R.drawable.ic_download, ImageSpan.ALIGN_CENTER),
                0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        link.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void afterTextChanged(Editable s) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                boolean empty = s.length() == 0;
                paste.setText(empty ? getString(R.string.paste) : "✕");
                paste.setContentDescription(getString(empty ? R.string.paste : R.string.clear));
                if (!running()) {
                    feedback.setVisibility(View.GONE);
                    DownloadService.dismiss();
                }
            }
        });
        paste.setOnClickListener(v -> {
            if (link.length() > 0) link.setText("");
            else pasteLink();
        });
        download.setOnClickListener(v -> {
            if (running()) startService(DownloadService.cancel(this));
            else startDownload();
        });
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
        View header = findViewById(R.id.brand_bar);
        View content = findViewById(R.id.content);
        float density = getResources().getDisplayMetrics().density;
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.screen), (screen, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            header.setPadding(header.getPaddingLeft(), bars.top + Math.round(8 * density),
                    header.getPaddingRight(), header.getPaddingBottom());
            int side = Math.max(0, (screen.getWidth() - Math.round(540 * density)) / 2);
            screen.setPadding(Math.max(side, bars.left), 0, Math.max(side, bars.right), 0);
            content.setPadding(0, 0, 0, bars.bottom + Math.round(24 * density));
            return insets;
        });
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShare(intent);
    }

    private void handleShare(Intent intent) {
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            String video = text == null ? null : VideoLink.fromText(text.toString());
            if (running()) {
                Toast.makeText(this, R.string.already_running, Toast.LENGTH_LONG).show();
                return;
            }
            link.setText(video == null ? "" : video);
            if (video == null) showFeedback(R.string.invalid, true);
        }
    }

    private void pasteLink() {
        ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
        if (clip != null && clip.getItemCount() > 0) {
            CharSequence text = clip.getItemAt(0).getText();
            String video = text == null ? null : VideoLink.fromText(text.toString());
            if (video != null) {
                link.setText(video);
                return;
            }
        }
        showFeedback(R.string.no_clip, true);
    }

    private boolean running() {
        return DownloadService.status().getValue().running();
    }

    private void startDownload() {
        String video = VideoLink.fromText(link.getText().toString());
        if (video == null) {
            showFeedback(R.string.invalid, true);
            return;
        }
        link.clearFocus();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(link.getWindowToken(), 0);
        int choice = qualities.getCheckedRadioButtonId();
        int resolution = choice == R.id.low ? 360 : choice == R.id.high ? 1080 : 720;
        DownloadService.start(this, video, resolution);

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED && !getPreferences(0).getBoolean("asked", false)) {
            getPreferences(0).edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private void showFeedback(int message, boolean error) {
        feedback.setVisibility(View.VISIBLE);
        feedback.setTextColor(getColor(error ? R.color.error : R.color.teal_dark));
        feedback.setText(message);
    }

    private void render(DownloadService.Status status) {
        link.setEnabled(!status.running());
        paste.setEnabled(!status.running());
        for (int i = 0; i < qualities.getChildCount(); i++) {
            qualities.getChildAt(i).setEnabled(!status.running());
        }
        download.setText(status.running() ? getString(R.string.cancel) : downloadLabel);
        download.setEnabled(status.message() != R.string.cancelling);
        progress.setVisibility(status.running() ? View.VISIBLE : View.GONE);
        progress.setIndeterminate(status.percent() < 0);
        progress.setProgress(status.percent());
        if (status.message() == 0) {
            if (!feedback.getText().toString().equals(getString(R.string.invalid))) {
                feedback.setVisibility(View.GONE);
            }
        }
        else {
            showFeedback(status.message(), !status.running() && status.saved() == null);
            if (status.running() && status.percent() >= 0) feedback.append("  " + status.percent() + " %");
        }
        if (status.saved() != null) refreshVideos();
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
