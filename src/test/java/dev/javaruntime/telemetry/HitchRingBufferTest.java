package dev.javaruntime.telemetry;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

class HitchRingBufferTest {
    @Test
    void validatesCapacityAndRefusesOverwrite() {
        for (int n : new int[]{Integer.MIN_VALUE, -1, 0, 1, 3, 4095})
            assertThrows(IllegalArgumentException.class, () -> new HitchRingBuffer(n));
        var q = new HitchRingBuffer(2);
        var s = new HitchRingBuffer.Sample();
        assertFalse(q.poll(s));
        assertTrue(q.offer((byte) 1, 1, 50, 44));
        assertTrue(q.offer((byte) 2, 2, 51, -1));
        assertFalse(q.offer((byte) 3, 3, 52, 48));
        assertTrue(q.poll(s));
        assertEquals(1, s.endNs);
        assertTrue(q.offer((byte) 3, 3, 52, 48));
        assertTrue(q.poll(s));
        assertEquals(-1, s.cpuNs);
        assertTrue(q.poll(s));
        assertEquals(3, s.endNs);
        assertFalse(q.poll(s));
    }

    @Test @Timeout(20)
    void transfersOneMillionInOrderAcrossCursorWrap() throws InterruptedException {
        var q = new HitchRingBuffer(128);
        q.published = q.consumed = Long.MAX_VALUE - 333;
        var s = new HitchRingBuffer.Sample();
        var stop = new AtomicBoolean();
        int count = 1_000_000;
        Thread producer = Thread.ofPlatform().daemon().start(() -> {
            for (int i = 0; i < count; ++i) {
                while (!q.offer((byte) i, i, i * 1000L + 3, i * 31L)) {
                    if (stop.get()) return;
                    Thread.onSpinWait();
                }
            }
        });
        try {
            for (int i = 0; i < count; ++i) {
                while (!q.poll(s)) {
                    if (Thread.interrupted()) throw new InterruptedException();
                    Thread.onSpinWait();
                }
                if (s.type != (byte) i || s.endNs != i || s.wallNs != i * 1000L + 3
                        || s.micros != i || s.cpuNs != i * 31L) fail("Corrupt slot " + i);
            }
        } finally {
            stop.set(true);
            producer.join();
        }
        assertFalse(q.poll(s));
        assertEquals(q.published, q.consumed);
    }
}
