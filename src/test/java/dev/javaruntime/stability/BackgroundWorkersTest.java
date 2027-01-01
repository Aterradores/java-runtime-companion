package dev.javaruntime.stability;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BackgroundWorkersTest {
    private static ForkJoinWorkerThread worker(ForkJoinPool pool) {
        var thread = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
        thread.setPriority(Thread.NORM_PRIORITY);
        return thread;
    }

    @Test void onlyMainWorkersDuringRecentInWorldHitchesAndRestoreAtExpiry() {
        try (var pool = new ForkJoinPool(2)) {
            var policy = new BackgroundWorkers();
            var main = worker(pool);
            var other = worker(pool);
            policy.register("Main", main);
            policy.register("IO", other);
            policy.update(90, 85, 20);
            assertEquals(Thread.NORM_PRIORITY, main.getPriority());
            policy.openWorld(100);
            policy.update(104, 99, 20);
            assertEquals(Thread.NORM_PRIORITY, main.getPriority());
            policy.update(110, 111, 20);
            assertEquals(Thread.NORM_PRIORITY, main.getPriority());
            policy.update(110, 110, 20);
            assertEquals(Thread.MIN_PRIORITY + 1, main.getPriority());
            assertEquals(Thread.NORM_PRIORITY, other.getPriority());
            var late = worker(pool);
            policy.register("Main", late);
            assertEquals(BackgroundWorkers.LOW, late.getPriority());
            policy.update(129, 110, 20);
            assertEquals(BackgroundWorkers.LOW, main.getPriority());
            policy.update(130, 110, 20);
            assertEquals(Thread.NORM_PRIORITY, main.getPriority());
            assertEquals(Thread.NORM_PRIORITY, late.getPriority());
            assertTrue(policy.status().contains("reducciones=2 restauraciones=2 fallos=0"));
        }
    }

    @Test void stopRestoresOnlyOwnedPrioritiesEvenAcrossClockWrap() {
        try (var pool = new ForkJoinPool(2)) {
            var policy = new BackgroundWorkers();
            long start = Long.MAX_VALUE - 10;
            var main = worker(pool);
            var external = worker(pool);
            var changed = worker(pool);
            external.setPriority(4);
            policy.register("Main", main);
            policy.register("Main", external);
            policy.register("Main", changed);
            policy.openWorld(start);
            policy.update(start + 16, start + 9, 20);
            assertEquals(BackgroundWorkers.LOW, main.getPriority());
            assertEquals(4, external.getPriority());
            changed.setPriority(3);
            policy.closeWorld();
            policy.update(start + 17, start + 9, 20);
            assertEquals(Thread.NORM_PRIORITY, main.getPriority());
            assertEquals(3, changed.getPriority());
            assertEquals(4, external.getPriority());
            policy.openWorld(start + 18);
            policy.update(start + 20, start + 9, 20);
            assertEquals(Thread.NORM_PRIORITY, main.getPriority());
        }
    }
}
