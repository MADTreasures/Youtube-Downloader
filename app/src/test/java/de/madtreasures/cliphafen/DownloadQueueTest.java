package de.madtreasures.cliphafen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.io.IOException;
import java.util.List;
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
        String problem;

        Attempt(String url, int quality, DownloadQueue.Progress progress) {
            this.url = url;
            this.quality = quality;
            this.progress = progress;
        }

        void finish(String problem) {
            this.problem = problem;
            gate.countDown();
        }
    }

    // Real worker threads; the test controls delivery of main-thread callbacks and timer ticks.
    private final BlockingQueue<Runnable> events = new LinkedBlockingQueue<>();
    private final BlockingQueue<Runnable> ticks = new LinkedBlockingQueue<>();
    private final BlockingQueue<Attempt> starts = new LinkedBlockingQueue<>();
    private Snapshot state = Snapshot.EMPTY;
    private final DownloadQueue queue = new DownloadQueue(events::add, (url, quality, progress) -> {
        Attempt attempt = new Attempt(url, quality, progress);
        starts.add(attempt);
        attempt.gate.await();
        if (attempt.problem != null) throw new IOException(attempt.problem);
    }, ticks::add, next -> state = next, Snapshot.EMPTY);

    private static <T> T take(BlockingQueue<T> values) throws InterruptedException {
        T value = values.poll(5, TimeUnit.SECONDS);
        assertNotNull("Expected a callback", value);
        return value;
    }

    private void next() throws InterruptedException { take(events).run(); }

    private Attempt afterPause() throws InterruptedException {
        for (int i = 15; i > 0; i--) {
            assertTrue(starts.isEmpty());
            assertEquals(1, ticks.size());
            assertEquals(i, state.items().stream().filter(item -> item.phase() == Phase.WAITING)
                    .findFirst().orElseThrow().delay());
            take(ticks).run();
        }
        assertTrue(ticks.isEmpty());
        return take(starts);
    }

    @After public void shutdown() { queue.close(); }

    @Test public void sevenLinksRunInOrderWithSixPauses() throws Exception {
        queue.add(List.of("a", "b", "c", "d", "b", "e", "f", "g"), 360);
        assertEquals(7, state.remaining());
        for (String url : List.of("a", "b", "c", "d", "e", "f", "g")) {
            Attempt current = url.equals("a") ? take(starts) : afterPause();
            assertEquals(url, current.url);
            assertEquals(360, current.quality);
            assertEquals(1, state.items().stream().filter(i -> i.phase() == Phase.RUNNING).count());
            current.finish(null);
            next();
        }
        assertEquals(7, state.saved());
        assertTrue(ticks.isEmpty());
        assertTrue(state.items().isEmpty());
    }

    @Test public void appendingDuringDelayDoesNotShortenItOrCreateAnotherTimer() throws Exception {
        queue.add(List.of("a", "b"), 720);
        Attempt a = take(starts);
        a.progress.update(10, 65, "Video A");
        next();
        assertEquals(65, state.items().get(0).percent());
        a.finish(null);
        next();
        queue.add(List.of("b", "c"), 1080);
        Attempt b = afterPause();
        assertEquals("b", b.url);
        assertEquals(720, b.quality);
        b.finish(null);
        next();
        assertEquals(1080, afterPause().quality);
    }

    @Test public void humanCheckStopsAllOtherLinksUntilExplicitRetry() throws Exception {
        queue.add(List.of("a", "b", "c"), 360);
        take(starts).finish("ERROR: [youtube] a: Sign in to confirm you’re not a bot");
        next();
        assertEquals(R.string.verification_required, state.items().get(0).message());
        assertEquals(1, state.failures());
        assertEquals(2, state.paused());
        assertEquals(0, state.remaining());
        assertTrue(ticks.isEmpty());
        assertTrue(starts.isEmpty());
        queue.cancel("c");
        queue.add(List.of("b"), 360);
        assertEquals(1, state.remaining());
        assertEquals("b", afterPause().url);
    }

    @Test public void rateLimitedQueueDoesNotResumeAfterServiceRecreation() throws Exception {
        queue.add(List.of("a", "b"), 720);
        take(starts).finish("ERROR: HTTP Error 429: Too Many Requests");
        next();
        assertTrue(ticks.isEmpty());
        assertEquals(1, state.paused());
        DownloadQueue restored = new DownloadQueue(events::add, (url, quality, progress) -> {
            starts.add(new Attempt(url, quality, progress));
        }, ticks::add, next -> state = next, state);
        try {
            restored.cancel("a");
            assertEquals(0, state.remaining());
            assertEquals(1, state.paused());
            assertTrue(starts.isEmpty());
            restored.add(List.of("b"), 720);
            assertEquals("b", take(starts).url);
            next();
            assertEquals(1, state.saved());
        } finally {
            restored.close();
        }
    }

    @Test public void unavailableVideoDoesNotBlockOtherVideosOrManualRetry() throws Exception {
        queue.add(List.of("a", "b"), 360);
        Attempt a = take(starts);
        a.finish("ERROR: [youtube] a: Private video. Sign in");
        next();
        assertEquals(1, state.failures());
        assertEquals(R.string.private_video, state.items().get(0).message());
        Attempt b = afterPause();
        assertEquals("b", b.url);
        queue.add(List.of("a"), 360);
        b.finish(null);
        next();
        Attempt retry = afterPause();
        assertEquals("a", retry.url);
        a.progress.update(10, 90, "Old result");
        next();
        assertEquals(-1, state.items().get(0).percent());
        retry.finish(null);
        next();
        assertEquals(0, state.failures());
        assertEquals(2, state.saved());
    }

    @Test public void cancellingPendingThenActiveKeepsOnlyRemainingLinks() throws Exception {
        queue.add(List.of("a", "b", "c"), 720);
        take(starts);
        queue.cancel("b");
        queue.cancel("a");
        assertEquals(Phase.STOPPING, state.items().get(0).phase());
        next();
        assertEquals("c", afterPause().url);
        assertEquals(2, state.cancelled());
    }

    @Test public void cancelDuringCountdownDoesNotStartAnotherTransfer() throws Exception {
        queue.add(List.of("a", "b", "c"), 720);
        take(starts).finish(null);
        next();
        take(ticks).run();
        queue.cancel("b");
        assertEquals(14, state.items().get(0).delay());
        queue.cancel(null);
        take(ticks).run();
        assertEquals(2, state.cancelled());
        assertTrue(ticks.isEmpty());
        assertTrue(starts.isEmpty());
        assertTrue(state.items().isEmpty());
    }
}
