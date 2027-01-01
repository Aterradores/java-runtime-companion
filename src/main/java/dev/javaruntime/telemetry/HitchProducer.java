package dev.javaruntime.telemetry;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.locks.LockSupport;

/** One instance per producer thread. No deferred callbacks, boxing or per-sample objects. */
public final class HitchProducer {
    public static final long FRAME_LIMIT_NS = 45_000_000L, TICK_LIMIT_NS = 60_000_000L;
    static final byte FRAME = 1, TICK = 2, HITCH = 4, RESET = 8;
    private final ThreadMXBean threads;
    private final Thread worker;
    private final HitchRingBuffer queue;
    private final byte kind;
    private final long limitNs;
    private boolean started;
    private long wallStart, cpuStart;
    private volatile long dropped;

    HitchProducer(HitchRingBuffer queue, Thread worker, boolean client) {
        this.queue = queue;
        this.worker = worker;
        kind = client ? FRAME : TICK;
        limitNs = client ? FRAME_LIMIT_NS : TICK_LIMIT_NS;
        ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        threads = bean.isCurrentThreadCpuTimeSupported() && bean.isThreadCpuTimeEnabled() ? bean : null;
    }

    private long cpu() {
        return threads == null ? -1 : threads.getCurrentThreadCpuTime();
    }

    /** One boundary closes the previous frame and opens the next. */
    public void frameBoundary() {
        long now = System.nanoTime();
        long consumed = cpu();
        if (started) record(now, consumed);
        wallStart = now;
        cpuStart = consumed;
        started = true;
    }

    public void startTick() {
        wallStart = System.nanoTime();
        cpuStart = cpu();
        started = true;
    }

    public void endTick() {
        if (!started) return;
        started = false;
        record(System.nanoTime(), cpu());
    }

    private void record(long end, long consumed) {
        long elapsed = end - wallStart;
        if (elapsed <= 0) return;
        long cpuNs = cpuStart < 0 || consumed < cpuStart ? -1 : consumed - cpuStart;
        submit(end, elapsed, cpuNs);
    }

    void submit(long end, long elapsed, long cpuNs) {
        boolean hitch = elapsed > limitNs;
        byte type = hitch ? (byte) (kind | HITCH) : kind;
        if (!queue.offer(type, end, elapsed, cpuNs)) {
            dropped++;
            hitch = true;
        }
        if (hitch) LockSupport.unpark(worker);
    }

    public void reset() {
        started = false;
        if (!queue.offer(RESET, 0, 0, -1)) dropped++;
        LockSupport.unpark(worker);
    }

    public long dropped() { return dropped; }
    public boolean hasCpuTime() { return threads != null; }
}
