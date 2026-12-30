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
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.io.IOException;
import java.util.Locale;

public final class DownloadService extends Service {
    private static final String CHANNEL = "transfers";
    private static final String CANCEL = "cancel";
    private static final int ACTIVE = 10;
    private static final int FINISHED = 11;
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;

    record Status(boolean running, int message, int percent, Uri saved) {}
    private static final Status IDLE = new Status(false, 0, -1, null);
    private static final Status STARTING = new Status(true, R.string.preparing, -1, null);
    private static final MutableLiveData<Status> STATUS = new MutableLiveData<>(IDLE);

    private final Handler main = new Handler(Looper.getMainLooper());
    private NotificationManager notifications;
    private Thread worker;
    private boolean stopping;

    static LiveData<Status> status() {
        return STATUS;
    }

    static void dismiss() {
        if (!STATUS.getValue().running()) STATUS.setValue(IDLE);
    }

    static void start(Context context, String url, int quality) {
        if (STATUS.getValue().running()) return;
        STATUS.setValue(STARTING);
        try {
            context.startForegroundService(new Intent(context, DownloadService.class)
                    .putExtra("url", url).putExtra("quality", quality));
        } catch (IllegalStateException | SecurityException e) {
            STATUS.setValue(new Status(false, R.string.service_error, -1, null));
        }
    }

    static Intent cancel(Context context) {
        return new Intent(context, DownloadService.class).setAction(CANCEL);
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
                getString(R.string.downloads), NotificationManager.IMPORTANCE_LOW));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (CANCEL.equals(intent.getAction())) {
            if (worker == null) stopSelf();
            else {
                stopping = true;
                STATUS.setValue(new Status(true, R.string.cancelling, -1, null));
                worker.interrupt();
            }
            return START_NOT_STICKY;
        }
        if (worker != null) return START_NOT_STICKY;

        stopping = false;
        notifications.cancel(FINISHED);
        startForeground(ACTIVE, notification(STARTING));
        String url = intent.getStringExtra("url");
        int quality = intent.getIntExtra("quality", 720);
        worker = new Thread(() -> {
            try {
                Uri saved = new VideoEngine(this, this::onProgress).download(url, quality);
                main.post(() -> finish(new Status(false, R.string.saved, 100, saved)));
            } catch (Exception e) {
                int message = errorMessage(e);
                main.post(() -> finish(stopping || e instanceof InterruptedException
                        ? IDLE : new Status(false, message, -1, null)));
            }
        }, "ClipHafen download");
        worker.start();
        return START_NOT_STICKY;
    }

    private void onProgress(int message, int percent) {
        main.post(() -> {
            if (stopping || worker == null) return;
            Status progress = new Status(true, message, percent, null);
            if (progress.equals(STATUS.getValue())) return;
            STATUS.setValue(progress);
            if (mayNotify()) notifications.notify(ACTIVE, notification(progress));
        });
    }

    private void finish(Status result) {
        if (worker == null) return;
        worker = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        STATUS.setValue(result);
        if (result != IDLE && mayNotify()) notifications.notify(FINISHED, notification(result));
        stopSelf();
    }

    private boolean mayNotify() {
        return Build.VERSION.SDK_INT < 33 ||
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private Notification notification(Status status) {
        Intent open = new Intent(this, MainActivity.class);
        String message = getString(status.message());
        if (status.percent() >= 0 && status.running()) message += " · " + status.percent() + " %";
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(message)
                .setContentIntent(PendingIntent.getActivity(this, 0, open, FLAGS))
                .setOnlyAlertOnce(true)
                .setOngoing(status.running())
                .setAutoCancel(!status.running());
        if (status.running()) {
            builder.setProgress(100, Math.max(0, status.percent()), status.percent() < 0)
                    .addAction(new Notification.Action.Builder(null, getString(R.string.cancel),
                            PendingIntent.getService(this, 1, cancel(this), FLAGS)).build());
        }
        return builder.build();
    }

    private static int errorMessage(Exception e) {
        String text = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
        if (text.contains("no space") || text.contains("enospc")) return R.string.storage_full;
        if (text.contains("private video") || text.contains("sign in") || text.contains("403")
                || text.contains("unavailable") || text.contains("members-only")) return R.string.restricted;
        if (text.contains("timed out") || text.contains("network") || text.contains("resolve")
                || text.contains("connection") || text.contains("getaddrinfo")) return R.string.network_error;
        if (text.contains("requested format") || text.contains("no complete mp4")) return R.string.no_format;
        if (e instanceof IOException) return R.string.storage_error;
        return R.string.download_error;
    }

    @Override public void onTimeout(int startId, int fgsType) {
        if (worker != null) worker.interrupt();
        finish(new Status(false, R.string.timeout, -1, null));
    }

    @Override public void onDestroy() {
        if (worker != null) {
            worker.interrupt();
            worker = null;
            STATUS.setValue(IDLE);
        }
        super.onDestroy();
    }
}
