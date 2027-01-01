package dev.javaruntime.telemetry;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

// Separate cursor cache lines without privileged VM annotations.
abstract class FrontPadding { long p0, p1, p2, p3, p4, p5, p6, p7; }
abstract class ProducerCursor extends FrontPadding { long published; }
abstract class MiddlePadding extends ProducerCursor { long p0, p1, p2, p3, p4, p5, p6, p7; }
abstract class ConsumerCursor extends MiddlePadding { long consumed; }
abstract class BackPadding extends ConsumerCursor { long p0, p1, p2, p3, p4, p5, p6, p7; }

/** Bounded SPSC queue. The owner of each cursor is the only thread that writes it. */
public final class HitchRingBuffer extends BackPadding {
    private static final VarHandle WRITE, READ;
    static {
        try {
            var lookup = MethodHandles.lookup();
            WRITE = lookup.findVarHandle(ProducerCursor.class, "published", long.class);
            READ = lookup.findVarHandle(ConsumerCursor.class, "consumed", long.class);
        } catch (ReflectiveOperationException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private final long[] ends, walls, cpus;
    private final int[] micros;
    private final byte[] types;
    private final int mask;

    public HitchRingBuffer(int capacity) {
        if (capacity < 2 || Integer.bitCount(capacity) != 1)
            throw new IllegalArgumentException("Capacity must be a power of two >= 2");
        mask = capacity - 1;
        ends = new long[capacity];
        walls = new long[capacity];
        cpus = new long[capacity];
        micros = new int[capacity];
        types = new byte[capacity];
    }

    public int capacity() { return mask + 1; }

    /** False means full. Never overwrites an unread sample or waits for the consumer. */
    public boolean offer(byte type, long endNs, long wallNs, long cpuNs) {
        long next = published;
        if (next - (long) READ.getAcquire(this) >= types.length) return false;
        int i = (int) next & mask;
        types[i] = type;
        ends[i] = endNs;
        walls[i] = wallNs;
        cpus[i] = cpuNs;
        micros[i] = (int) Math.min(Integer.MAX_VALUE, wallNs / 1_000L);
        WRITE.setRelease(this, next + 1);
        return true;
    }

    /** The consumer owns and reuses out. False leaves out unchanged. */
    public boolean poll(Sample out) {
        long next = consumed;
        if (next == (long) WRITE.getAcquire(this)) return false;
        int i = (int) next & mask;
        out.type = types[i];
        out.endNs = ends[i];
        out.wallNs = walls[i];
        out.cpuNs = cpus[i];
        out.micros = micros[i];
        READ.setRelease(this, next + 1);
        return true;
    }

    public static final class Sample {
        public byte type;
        public long endNs, wallNs, cpuNs;
        public int micros;
    }
}
