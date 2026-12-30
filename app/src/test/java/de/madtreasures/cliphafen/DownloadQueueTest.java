package de.madtreasures.cliphafen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import de.madtreasures.cliphafen.DownloadQueue.Phase;
import de.madtreasures.cliphafen.DownloadQueue.Snapshot;

public class DownloadQueueTest {
    private static final class Attempt {
        final String url;
        final int quality;
        final DownloadQueue.Progress progress;
        final CountDownLatch gate = new CountDownLatch(1);
        boolean fail;

        Attempt(String url, int quality, DownloadQueue.Progress progress) {
            this.url = url;
            this.quality = quality;
            this.progress = progress;
        }

        void finish(boolean fail) {
            this.fail = fail;
            gate.countDown();
        }
    }

    // The transfers run on real worker threads. The test drives the main event loop explicitly.
    private final BlockingQueue<Runnable> events = new LinkedBlockingQueue<>();
    private final BlockingQueue<Attempt> starts = new LinkedBlockingQueue<>();
    private Snapshot state = Snapshot.EMPTY;
    private final DownloadQueue queue = new DownloadQueue(events::add, (url, quality, progress) -> {
        Attempt attempt = new Attempt(url, quality, progress);
        starts.add(attempt);
        attempt.gate.await();
        if (attempt.fail) throw new IOException();
    }, e -> 42, next -> state = next, Snapshot.EMPTY);

    private static <T> T take(BlockingQueue<T> values) throws InterruptedException {
        T value = values.poll(5, TimeUnit.SECONDS);
        assertNotNull("Expected an event from a transfer thread", value);
        return value;
    }

    private Map<String, Attempt> twoRunning() throws InterruptedException {
        Attempt first = take(starts);
        Attempt second = take(starts);
        return Map.of(first.url, first, second.url, second);
    }

    private void next() throws InterruptedException { take(events).run(); }

    @After public void shutdown() { queue.close(); }

    @Test public void twoRunTogetherAndNewLinksJoinInOrder() throws Exception {
        queue.add(List.of("a", "b", "c", "b"), 720);
        Map<String, Attempt> running = twoRunning();
        queue.add(List.of("a", "d"), 1080);
        assertEquals(4, state.remaining());
        assertEquals(Phase.WAITING, state.items().get(2).phase());
        assertEquals(Phase.WAITING, state.items().get(3).phase());
        assertTrue(starts.isEmpty());
        running.get("b").progress.update(10, 65, "Video B");
        next();
        assertEquals(65, state.items().get(1).percent());
        assertEquals(-1, state.items().get(0).percent());
        running.get("b").finish(false);
        next();
        Attempt third = take(starts);
        assertEquals("c", third.url);
        assertEquals(720, third.quality);
        running.get("a").finish(false);
        next();
        Attempt fourth = take(starts);
        assertEquals("d", fourth.url);
        assertEquals(1080, fourth.quality);
        third.finish(false);
        fourth.finish(false);
        next();
        next();
        assertEquals(4, state.saved());
        assertEquals(0, state.remaining());
    }

    @Test public void failedVideoCanRetryWhileOthersContinue() throws Exception {
        queue.add(List.of("a", "b", "c"), 360);
        Map<String, Attempt> pair = twoRunning();
        pair.get("a").finish(true);
        next();
        assertEquals(1, state.failures());
        assertEquals(42, state.items().get(0).message());
        Attempt third = take(starts);
        assertEquals("c", third.url);
        queue.add(List.of("a"), 360);
        pair.get("b").finish(false);
        next();
        Attempt retry = take(starts);
        assertEquals("a", retry.url);
        pair.get("a").progress.update(10, 90, "Old result");
        next();
        assertEquals(-1, state.items().get(1).percent());
        third.finish(false);
        retry.finish(false);
        next();
        next();
        assertEquals(0, state.failures());
        assertEquals(3, state.saved());
    }

    @Test public void cancellingWaitingAndActiveJobsLeavesOthersAlone() throws Exception {
        queue.add(List.of("a", "b", "c", "d"), 720);
        Map<String, Attempt> running = twoRunning();
        queue.cancel("c");
        queue.cancel("a");
        assertEquals(Phase.STOPPING, state.items().get(0).phase());
        next();
        Attempt last = take(starts);
        assertEquals("d", last.url);
        running.get("b").finish(false);
        last.finish(false);
        next();
        next();
        assertEquals(2, state.saved());
        assertEquals(2, state.cancelled());
        assertEquals(0, state.failures());
    }

    @Test public void cancelAllAlsoDiscardsWaitingJobs() throws Exception {
        queue.add(List.of("a", "b", "c", "d"), 720);
        twoRunning();
        queue.cancel(null);
        next();
        next();
        assertEquals(4, state.cancelled());
        assertTrue(starts.isEmpty());
        assertTrue(state.items().isEmpty());
    }
}
