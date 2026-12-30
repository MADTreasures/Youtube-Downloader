package de.madtreasures.cliphafen;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import de.madtreasures.cliphafen.DownloadQueue.Item;
import de.madtreasures.cliphafen.DownloadQueue.Phase;
import de.madtreasures.cliphafen.DownloadQueue.Snapshot;

public final class DownloadService extends Service {
    private static final String CHANNEL = "transfers";
    private static final String CANCEL = "cancel";
    private static final int ACTIVE = 10;
    private static final int FINISHED = 11;
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
    private static final MutableLiveData<Snapshot> STATUS = new MutableLiveData<>(Snapshot.EMPTY);

    private final Handler main = new Handler(Looper.getMainLooper());
    private NotificationManager notifications;
    private DownloadQueue queue;
    private boolean foreground;
    private int lastStart;
    private String lastNotification;

    static LiveData<Snapshot> status() { return STATUS; }

    static void enqueue(Context context, List<String> urls, int quality) {
        context.startForegroundService(new Intent(context, DownloadService.class)
                .putStringArrayListExtra("urls", new ArrayList<>(urls)).putExtra("quality", quality));
    }

    static Intent cancel(Context context, String url) {
        return new Intent(context, DownloadService.class).setAction(CANCEL).putExtra("url", url);
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
                getString(R.string.downloads), NotificationManager.IMPORTANCE_LOW));
        queue = new DownloadQueue(main::post,
                (url, quality, progress) -> new VideoEngine(this, progress).download(url, quality),
                DownloadService::errorMessage, this::onState, STATUS.getValue());
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        lastStart = startId;
        if (CANCEL.equals(intent.getAction())) {
            queue.cancel(intent.getStringExtra("url"));
            return START_NOT_STICKY;
        }
        if (!foreground) {
            notifications.cancel(FINISHED);
            startForeground(ACTIVE, notification(getString(R.string.preparing), true, 0, 0));
            foreground = true;
        }
        List<String> urls = intent.getStringArrayListExtra("urls");
        queue.add(urls == null ? Collections.emptyList() : urls, intent.getIntExtra("quality", 720));
        return START_NOT_STICKY;
    }

    private void onState(Snapshot snapshot) {
        STATUS.setValue(snapshot);
        int remaining = snapshot.remaining();
        int done = snapshot.saved() + snapshot.failures();
        if (remaining > 0) {
            String text = getString(R.string.notification_progress, done, done + remaining);
            if (!text.equals(lastNotification) && mayNotify()) {
                notifications.notify(ACTIVE, notification(text, true, done, done + remaining));
                lastNotification = text;
            }
            return;
        }
        if (foreground) {
            foreground = false;
            lastNotification = null;
            stopForeground(STOP_FOREGROUND_REMOVE);
            if (mayNotify() && done != 0) {
                String text = getString(R.string.notification_done, snapshot.saved());
                if (snapshot.failures() > 0) text += getString(R.string.notification_errors, snapshot.failures());
                notifications.notify(FINISHED, notification(text, false, 0, 0));
            }
        }
        stopSelfResult(lastStart);
    }

    private boolean mayNotify() {
        return Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private Notification notification(String text, boolean running, int done, int total) {
        Intent open = new Intent(this, MainActivity.class);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(text)
                .setContentIntent(PendingIntent.getActivity(this, 0, open, FLAGS))
                .setOnlyAlertOnce(true)
                .setOngoing(running)
                .setAutoCancel(!running);
        if (running) {
            builder.setProgress(total, done, total <= 1)
                    .addAction(new Notification.Action.Builder(null, getString(R.string.cancel_all),
                            PendingIntent.getService(this, 1, cancel(this, null), FLAGS)).build());
        }
        return builder.build();
    }

    private static int errorMessage(Exception e) {
        String text = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
        if (text.contains("no space") || text.contains("enospc")) return R.string.storage_full;
        if (text.contains("requested format") || text.contains("no complete mp4")) return R.string.no_format;
        if (text.contains("private video") || text.contains("sign in") || text.contains("403")
                || text.contains("unavailable") || text.contains("members-only")) return R.string.restricted;
        if (text.contains("timed out") || text.contains("network") || text.contains("resolve")
                || text.contains("connection") || text.contains("getaddrinfo")) return R.string.network_error;
        if (e instanceof IOException) return R.string.storage_error;
        return R.string.download_error;
    }

    @Override public void onTimeout(int startId, int fgsType) {
        queue.close();
        Snapshot current = STATUS.getValue();
        List<Item> failures = new ArrayList<>();
        for (Item item : current.items()) {
            failures.add(item.phase() == Phase.FAILED ? item : new Item(item.url(), item.quality(),
                    Phase.FAILED, R.string.timeout, -1, item.title()));
        }
        onState(new Snapshot(failures, current.saved(), current.cancelled()));
    }

    @Override public void onDestroy() {
        queue.close();
        if (foreground) STATUS.setValue(Snapshot.EMPTY);
        super.onDestroy();
    }
}
