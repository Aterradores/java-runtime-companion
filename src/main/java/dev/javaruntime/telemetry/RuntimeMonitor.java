package dev.javaruntime.telemetry;

import dev.javaruntime.api.RuntimePressureSnapshot;
import dev.javaruntime.stability.BackgroundWorkers;
import java.util.List;
import java.util.concurrent.locks.LockSupport;

/** One monitor per JVM, shared by the integrated server and its client. */
public final class RuntimeMonitor implements AutoCloseable, Runnable {
    private static final long SECOND = 1_000_000_000L;
    private final RuntimePressureSnapshot.Publisher publisher = new RuntimePressureSnapshot.Publisher();
    private final HitchHistory history = new HitchHistory(publisher);
    private final HitchRingBuffer frames, ticks = new HitchRingBuffer(1024), gc = new HitchRingBuffer(256);
    private final HitchRingBuffer.Sample scratch = new HitchRingBuffer.Sample();
    private final Thread daemon;
    private final HitchProducer client, server;
    private final CodeCache codeCache = new CodeCache();
    private final GcObserver observer;
    private volatile CodeCache.Usage usage;
    private volatile boolean running;
    private final BackgroundWorkers workers;
    private long lastFrameHitch;
    private boolean sawFrameHitch;

    public RuntimeMonitor(boolean hasClient) {
        this(hasClient, null);
    }

    public RuntimeMonitor(boolean hasClient, BackgroundWorkers workers) {
        this.workers = hasClient ? workers : null;
        daemon = Thread.ofPlatform().daemon().priority(Thread.MIN_PRIORITY).name("JRT telemetry").unstarted(this);
        frames = hasClient ? new HitchRingBuffer(8192) : null;
        client = hasClient ? new HitchProducer(frames, daemon, true) : null;
        server = new HitchProducer(ticks, daemon, false);
        observer = new GcObserver(gc, daemon);
        usage = codeCache.sample();
        history.publish(System.nanoTime(), usage.pressure());
    }

    public void start() {
        observer.register();
        running = true;
        daemon.start();
    }

    public RuntimePressureSnapshot snapshot() { return publisher.snapshot(); }
    public HitchProducer frames() { return client; }
    public HitchProducer ticks() { return server; }
    public CodeCache.Usage codeCache() { return usage; }

    private void drain(HitchRingBuffer queue, int pressure) {
        // Bound each pass even if one producer is permanently busy.
        for (int n = queue.capacity(); n > 0 && queue.poll(scratch); --n) {
            history.accept(scratch, pressure);
            if (workers != null && queue == frames && (scratch.type & HitchProducer.HITCH) != 0) {
                lastFrameHitch = scratch.endNs;
                sawFrameHitch = true;
            }
        }
    }

    @Override
    public void run() {
        long lastSample = System.nanoTime();
        while (running) {
            long now = System.nanoTime();
            if (now - lastSample >= SECOND) {
                usage = codeCache.sample();
                lastSample = now;
            }
            int pressure = usage.pressure();
            for (int n = gc.capacity(); n > 0 && gc.poll(scratch); --n) {
                history.gc(scratch.endNs, scratch.wallNs);
            }
            if (frames != null) drain(frames, pressure);
            drain(ticks, pressure);
            long publishedAt = System.nanoTime();
            history.publish(publishedAt, pressure);
            if (workers != null && sawFrameHitch) workers.update(publishedAt, lastFrameHitch, HitchHistory.RECENT_NS);
            long remaining = SECOND - (System.nanoTime() - lastSample);
            if (running && remaining > 0) LockSupport.parkNanos(this, remaining);
        }
    }

    public void appendReport(List<String> output) {
        RuntimePressureSnapshot s = snapshot();
        long now = System.nanoTime();
        long seq = s.gcSequence();
        long pause = s.lastGcPauseNs();
        long end = s.lastGcTimestampNs();
        String last = !s.isGcStable(seq) ? "actualizando" : seq == 0 ? "sin muestras"
                : pause / 1_000_000.0 + " ms hace " + Math.max(0, now - end) / 1_000_000L + " ms";
        output.add("GC · " + last + " · listeners " + observer.listeners() + " · omitidas " + observer.missed());
        output.add("CodeCache · " + usage.details());
        String state = switch (s.hitchBudgetState()) {
            case RuntimePressureSnapshot.CRITICAL -> "CRITICAL";
            case RuntimePressureSnapshot.ELEVATED -> "ELEVATED";
            default -> "NOMINAL";
        };
        output.add(state + " · " + HitchClassifier.describe(s.dominantCauseMask())
                + " · MSPT " + s.serverTickMsptMicros() / 1000.0
                + (client == null ? "" : " · p99 frame " + s.clientFrameP99Micros() / 1000.0 + " ms"));
        output.add("CPU por hilo " + (server.hasCpuTime() ? "disponible" : "n/d")
                + " · muestras perdidas · ticks " + server.dropped()
                + (client == null ? "" : " · frames " + client.dropped()));
        history.appendTo(output, now);
    }

    @Override
    public synchronized void close() {
        if (!running) return;
        running = false;
        if (workers != null) workers.closeWorld();
        observer.close();
        LockSupport.unpark(daemon);
    }
}
