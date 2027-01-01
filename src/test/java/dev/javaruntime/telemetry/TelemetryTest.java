package dev.javaruntime.telemetry;

import dev.javaruntime.AllocationCheck;
import dev.javaruntime.api.RuntimePressureSnapshot;
import java.util.ArrayList;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static dev.javaruntime.api.RuntimePressureSnapshot.*;
import static dev.javaruntime.telemetry.HitchProducer.*;
import static org.junit.jupiter.api.Assertions.*;

class TelemetryTest {
    private static final long MS = 1_000_000L;
    private static volatile long sink;

    @Test
    void thresholdsRollingMetricsAndDelayedGc() {
        var pub = new RuntimePressureSnapshot.Publisher();
        var view = pub.snapshot();
        var history = new HitchHistory(pub);
        var queue = new HitchRingBuffer(8);
        var frame = new HitchProducer(queue, Thread.currentThread(), true);
        var tick = new HitchProducer(queue, Thread.currentThread(), false);
        var s = new HitchRingBuffer.Sample();
        frame.submit(100 * MS, FRAME_LIMIT_NS, 22 * MS);
        tick.submit(200 * MS, TICK_LIMIT_NS, 15 * MS);
        while (queue.poll(s)) {
            assertEquals(0, s.type & HITCH);
            history.accept(s, 10);
        }
        tick.submit(300 * MS, TICK_LIMIT_NS + 1, 58 * MS);
        frame.submit(400 * MS, FRAME_LIMIT_NS + 1, 10 * MS);
        while (queue.poll(s)) {
            assertNotEquals(0, s.type & HITCH);
            history.accept(s, 10);
        }
        history.publish(401 * MS, 10);
        assertEquals(60_000, view.serverTickMsptMicros());
        assertEquals(45_000, view.clientFrameP99Micros());
        assertEquals(ELEVATED, view.hitchBudgetState());
        assertEquals(CPU_SAT, view.dominantCauseMask());
        history.gc(290 * MS, 15 * MS);
        history.gc(230 * MS, MS);
        history.publish(402 * MS, 10);
        assertEquals(290 * MS, view.lastGcTimestampNs());
        assertEquals(GC | CPU_SAT, view.dominantCauseMask());
        history.publish(6_000 * MS, 10);
        assertEquals(NOMINAL, view.hitchBudgetState());
        assertEquals(0, view.dominantCauseMask());
        history.publish(6_000 * MS, 95);
        assertEquals(CRITICAL, view.hitchBudgetState());
        assertEquals(JIT_CODE_CACHE, view.dominantCauseMask());
    }

    @Test
    void rollsWindowsAndSortsOnlyTheNewestTwentyAcrossSources() {
        var pub = new RuntimePressureSnapshot.Publisher();
        var history = new HitchHistory(pub);
        var q = new HitchRingBuffer(1024);
        var s = new HitchRingBuffer.Sample();
        q.offer((byte) (FRAME | HITCH), MS, 500 * MS, 100 * MS);
        q.offer((byte) (TICK | HITCH), MS, 90 * MS, 85 * MS);
        for (int i = 1; i <= 300; i++) {
            q.offer(FRAME, i * MS, i * 1000L, 100);
            q.offer(TICK, i * MS, i * 1000L, 100);
        }
        while (q.poll(s)) history.accept(s, 0);
        history.publish(400 * MS, 0);
        assertEquals(297, pub.snapshot().clientFrameP99Micros());
        assertEquals(250, pub.snapshot().serverTickMsptMicros());
        q.offer(RESET, 0, 0, -1);
        history.gc(1200 * MS, 20 * MS);
        for (int i = 25; i > 0; --i) {
            q.offer((byte) ((i % 2 == 0 ? TICK : FRAME) | HITCH), (1000 + i * 10L) * MS, 70 * MS, 11 * MS);
        }
        while (q.poll(s)) history.accept(s, 0);
        history.publish(1300 * MS, 0);
        assertEquals(70_000, pub.snapshot().serverTickMsptMicros());
        assertEquals(CRITICAL, pub.snapshot().hitchBudgetState());
        var lines = new ArrayList<String>();
        history.appendTo(lines, 1300 * MS);
        assertEquals(21, lines.size());
        assertTrue(lines.get(1).contains("hace 50 ms"));
        assertTrue(lines.get(1).contains("GC"));
        assertTrue(lines.getLast().contains("hace 240 ms"));
        assertFalse(lines.getLast().contains("GC"));
    }

    @Test
    void producersQueueAndClassifierAllocateZeroBytesAfterWarmup() {
        var q = new HitchRingBuffer(8);
        Thread target = Thread.ofPlatform().daemon().unstarted(() -> {});
        var frame = new HitchProducer(q, target, true);
        var tick = new HitchProducer(q, target, false);
        var s = new HitchRingBuffer.Sample();
        frame.frameBoundary();
        long bytes = AllocationCheck.measure(() -> {
            long sum = 0;
            for (int i = 0; i < 30_000; ++i) {
                frame.frameBoundary();
                tick.startTick();
                tick.endTick();
                frame.submit(i, 50 * MS, 10 * MS);
                tick.submit(i, 80 * MS, 79 * MS);
                while (q.poll(s)) sum += HitchClassifier.classify(s.wallNs, s.cpuNs, false, 85);
            }
            sink = sum;
        });
        assertTrue(sink > 0);
        assertEquals(0, frame.dropped() + tick.dropped());
        assertEquals(0, bytes);
    }

    @Test
    void aFullQueueCountsLossesAndRecoversWithoutBlocking() {
        var q = new HitchRingBuffer(2);
        var producer = new HitchProducer(q, Thread.currentThread(), false);
        var sample = new HitchRingBuffer.Sample();
        producer.submit(1, 1, 0);
        producer.submit(2, 1, 0);
        producer.submit(3, 1, 0);
        assertEquals(1, producer.dropped());
        assertTrue(q.poll(sample));
        assertEquals(1, sample.endNs);
        producer.submit(4, 1, 0);
        assertTrue(q.poll(sample));
        assertEquals(2, sample.endNs);
        assertTrue(q.poll(sample));
        assertEquals(4, sample.endNs);
        assertEquals(1, producer.dropped());
    }

    @Test @Timeout(8)
    void actualDaemonPublishesAndStopsOnDedicatedJvm() {
        try (var monitor = new RuntimeMonitor(false)) {
            assertNull(monitor.frames());
            monitor.start();
            monitor.ticks().submit(System.nanoTime(), 125 * MS, 110 * MS);
            long start = System.nanoTime();
            while (monitor.snapshot().serverTickMsptMicros() != 125_000
                    && System.nanoTime() - start < 3_000 * MS) LockSupport.parkNanos(MS);
            assertEquals(125_000, monitor.snapshot().serverTickMsptMicros());
            assertTrue(monitor.codeCache().percent() >= 0);
            var output = new ArrayList<String>();
            monitor.appendReport(output);
            assertTrue(output.getLast().startsWith("Tick "));
            monitor.close();
        }
    }
}
