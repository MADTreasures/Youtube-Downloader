package de.madtreasures.cliphafen;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Queue operations and state transitions run on the service's main thread.
 * Workers only do transfers and post results back to that thread.
 */
final class DownloadQueue {
    static final int INTERVAL_SECONDS = 15;
    enum Phase {
        WAITING, RUNNING, STOPPING, FAILED, PAUSED;

        boolean retryable() { return this == FAILED || this == PAUSED; }
    }
    record Item(String url, int quality, Phase phase, int message, int percent, String title, int delay) {
        Item(String url, int quality, Phase phase, int message, int percent, String title) {
            this(url, quality, phase, message, percent, title, 0);
        }
    }
    record Snapshot(List<Item> items, int saved, int cancelled) {
        static final Snapshot EMPTY = new Snapshot(Collections.emptyList(), 0, 0);

        int remaining() {
            int n = 0;
            for (Item item : items) if (!item.phase.retryable()) n++;
            return n;
        }
        int paused() {
            int n = 0;
            for (Item item : items) if (item.phase == Phase.PAUSED) n++;
            return n;
        }
        int failures() { return items.size() - remaining() - paused(); }
    }

    interface Progress { void update(int message, int percent, String title); }
    interface Transfer { void run(String url, int quality, Progress progress) throws Exception; }

    private static final class Job {
        Item item;
        Thread worker;

        Job(Item item) { this.item = item; }

        void update(Phase phase, int message, int percent, String title) {
            item = new Item(item.url, item.quality, phase, message, percent,
                    title == null ? item.title : title);
        }
    }

    private final Map<String, Job> jobs = new LinkedHashMap<>();
    private final Executor main;
    private final Transfer transfer;
    private final Executor afterSecond;
    private final Consumer<Snapshot> listener;
    private int saved;
    private int cancelled;
    private int delay;
    private boolean tickPending;
    private boolean closed;

    DownloadQueue(Executor main, Transfer transfer, Executor afterSecond,
                  Consumer<Snapshot> listener, Snapshot previous) {
        this.main = main;
        this.transfer = transfer;
        this.afterSecond = afterSecond;
        this.listener = listener;
        for (Item item : previous.items) {
            if (item.phase.retryable()) jobs.put(item.url, new Job(item));
        }
    }

    void add(List<String> urls, int quality) {
        if (closed) return;
        for (String url : urls) {
            Job old = jobs.get(url);
            if (old != null && !old.item.phase.retryable()) continue;
            jobs.remove(url);
            jobs.put(url, new Job(new Item(url, quality, Phase.WAITING, 0, -1,
                    old == null ? VideoLink.shortUrl(url) : old.item.title)));
        }
        schedule();
    }

    /** Null cancels all outstanding work. A failed row can be dismissed separately. */
    void cancel(String url) {
        if (closed) return;
        for (var it = jobs.values().iterator(); it.hasNext();) {
            Job job = it.next();
            if (url != null && !url.equals(job.item.url)) continue;
            switch (job.item.phase) {
                case WAITING -> { cancelled++; it.remove(); }
                case FAILED, PAUSED -> { if (url != null) it.remove(); }
                case RUNNING -> {
                    job.update(Phase.STOPPING, 0, -1, null);
                    job.worker.interrupt();
                }
                case STOPPING -> { }
            }
        }
        schedule();
    }

    void close() {
        closed = true;
        for (Job job : jobs.values()) if (job.worker != null) job.worker.interrupt();
        jobs.clear();
    }

    private void schedule() {
        Job next = null;
        for (Job job : jobs.values()) {
            if (job.worker != null) {
                publish();
                return;
            }
            if (next == null && job.item.phase == Phase.WAITING) next = job;
        }
        if (next != null) {
            if (delay == 0) {
                start(next);
            } else {
                Item item = next.item;
                next.item = new Item(item.url, item.quality, Phase.WAITING, 0, -1, item.title, delay);
                if (!tickPending) {
                    tickPending = true;
                    afterSecond.execute(this::tick);
                }
            }
        }
        publish();
    }

    private void tick() {
        if (closed) return;
        tickPending = false;
        delay--;
        schedule();
    }

    private void start(Job job) {
        job.update(Phase.RUNNING, 0, -1, null);
        Item request = job.item;
        job.worker = new Thread(() -> run(job, request), "Video download");
        job.worker.start();
    }

    private void run(Job job, Item request) {
        try {
            if (Thread.interrupted()) throw new InterruptedException();
            transfer.run(request.url, request.quality, (message, percent, title) ->
                    main.execute(() -> {
                        if (closed || job.item.phase != Phase.RUNNING || jobs.get(request.url) != job) return;
                        Item before = job.item;
                        job.update(Phase.RUNNING, message, percent, title);
                        if (!job.item.equals(before)) publish();
                    }));
            main.execute(() -> finish(job, null));
        } catch (Exception e) {
            main.execute(() -> finish(job, e));
        }
    }

    private void finish(Job job, Exception failure) {
        if (closed || jobs.get(job.item.url) != job) return;
        job.worker = null;
        if (failure == null) {
            saved++;
            jobs.remove(job.item.url);
        } else if (job.item.phase == Phase.STOPPING) {
            cancelled++;
            jobs.remove(job.item.url);
        } else {
            DownloadFailure result = DownloadFailure.classify(failure);
            job.update(Phase.FAILED, result.message(), -1, null);
            if (result.pauseWaiting()) {
                for (Job pending : jobs.values()) {
                    if (pending.item.phase == Phase.WAITING) pending.update(Phase.PAUSED, 0, -1, null);
                }
            }
        }
        delay = INTERVAL_SECONDS;
        schedule();
    }

    private void publish() {
        List<Item> rows = new ArrayList<>(jobs.size());
        for (Job job : jobs.values()) rows.add(job.item);
        listener.accept(new Snapshot(Collections.unmodifiableList(rows), saved, cancelled));
    }
}
