package dev.javaruntime.api;

import dev.javaruntime.AllocationCheck;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

class RuntimePressureSnapshotTest {
    private static volatile long sink;

    @Test @Timeout(value = 20, unit = TimeUnit.SECONDS)
    void neverAcceptsTornPairDuringPublication() throws InterruptedException {
        var publisher = new RuntimePressureSnapshot.Publisher();
        var s = publisher.snapshot();
        var ready = new CountDownLatch(1);
        var writer = Thread.ofPlatform().daemon().start(() -> {
            publisher.gc(1, 17);
            ready.countDown();
            for (long i = 2; i <= 1_000_000; i++) publisher.gc(i, i * 17);
        });
        ready.await();
        long accepted = 0;
        do {
            long seq = s.gcSequence();
            long pause = s.lastGcPauseNs();
            long end = s.lastGcTimestampNs();
            if (s.isGcStable(seq)) {
                if (pause * 17 != end || seq != pause * 2) fail("Torn pair at " + seq);
                accepted++;
            }
        } while (writer.isAlive() || accepted == 0);
        writer.join();
        assertTrue(accepted > 0);
        assertEquals(2_000_000, s.gcSequence());
        assertFalse(s.isGcStable(1));
        assertFalse(s.isGcStable(0));
        assertEquals(17_000_000, s.lastGcTimestampNs());
    }

    @Test
    void stableViewAndZeroAllocationOnRead() {
        var pub = new RuntimePressureSnapshot.Publisher();
        var s = pub.snapshot();
        assertSame(s, pub.snapshot());
        pub.gc(5_000_000, 900_000_000);
        pub.metrics(84, 3085, 34500, 1, 4);
        long bytes = AllocationCheck.measure(() -> {
            long sum = 0;
            for (int i = 0; i < 500_000; ++i) {
                long seq = s.gcSequence();
                long pair = s.lastGcPauseNs() + s.lastGcTimestampNs();
                if (s.isGcStable(seq)) sum += pair;
                sum += s.clientFrameP99Micros() + s.serverTickMsptMicros() + s.codeCachePressurePct()
                        + s.dominantCauseMask() + s.hitchBudgetState();
            }
            sink = sum;
        });
        assertTrue(sink > 0);
        assertEquals(0, bytes);
    }
}
