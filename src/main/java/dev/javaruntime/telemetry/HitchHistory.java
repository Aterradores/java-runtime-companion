package dev.javaruntime.telemetry;

import dev.javaruntime.api.RuntimePressureSnapshot;
import java.util.Arrays;
import java.util.List;

import static dev.javaruntime.api.RuntimePressureSnapshot.*;
import static dev.javaruntime.telemetry.HitchProducer.*;

/** Only the daemon mutates this history. No locks on either game producer. */
final class HitchHistory {
    private static final int LIMIT = 20;
    static final long RECENT_NS = 5_000_000_000L;
    private final RuntimePressureSnapshot.Publisher publisher;
    private final Hitch[] latest = new Hitch[LIMIT];
    private int size;
    private final long[] gcEnd = new long[256], gcPause = new long[256];
    private int gcNext, gcCount;
    private final int[] frames = new int[300], sorted = new int[frames.length];
    private int frameNext, frameCount;
    private final long[] ticks = new long[100];
    private int tickNext, tickCount;
    private long tickSum;

    private static final class Hitch {
        long end, wall, cpu;
        int mask;
        boolean frame;
    }

    HitchHistory(RuntimePressureSnapshot.Publisher publisher) {
        this.publisher = publisher;
        for (int i = 0; i < LIMIT; ++i) latest[i] = new Hitch();
    }

    void accept(HitchRingBuffer.Sample s, int pressure) {
        if (s.type == RESET) {
            tickCount = tickNext = 0;
            tickSum = 0;
            return;
        }
        boolean frame = (s.type & FRAME) != 0;
        if (frame) {
            frames[frameNext] = s.micros;
            if (frameCount < frames.length) ++frameCount;
            if (++frameNext == frames.length) frameNext = 0;
        } else {
            if (tickCount == ticks.length) tickSum -= ticks[tickNext];
            else ++tickCount;
            ticks[tickNext] = s.wallNs;
            tickSum += s.wallNs;
            if (++tickNext == ticks.length) tickNext = 0;
        }
        if ((s.type & HITCH) != 0) add(s, pressure, frame);
    }

    // The two producer queues can be drained in a different order from real time.
    private synchronized void add(HitchRingBuffer.Sample s, int pressure, boolean frame) {
        int pos = 0;
        while (pos < size && s.endNs - latest[pos].end < 0) ++pos;
        if (pos == LIMIT) return;
        if (size < LIMIT) ++size;
        Hitch h = latest[size - 1];
        System.arraycopy(latest, pos, latest, pos + 1, size - pos - 1);
        latest[pos] = h;
        h.frame = frame;
        h.end = s.endNs;
        h.wall = s.wallNs;
        h.cpu = s.cpuNs;
        boolean overlap = false;
        for (int i = 0; i < gcCount && !overlap; i++) {
            overlap = HitchClassifier.overlaps(h.end, h.wall, gcEnd[i], gcPause[i]);
        }
        h.mask = HitchClassifier.classify(h.wall, h.cpu, overlap, pressure);
    }

    /** A notification can arrive after the game thread already published a hitch. */
    synchronized void gc(long end, long duration) {
        if (gcCount == 0 || end - publisher.snapshot().lastGcTimestampNs() >= 0) {
            publisher.gc(duration, end);
        }
        gcEnd[gcNext] = end;
        gcPause[gcNext] = duration;
        if (++gcNext == gcEnd.length) gcNext = 0;
        if (gcCount < gcEnd.length) ++gcCount;
        for (int i = 0; i < size; ++i) {
            Hitch h = latest[i];
            if (HitchClassifier.overlaps(h.end, h.wall, end, duration)) h.mask |= GC;
        }
    }

    void publish(long now, int pressure) {
        int p99 = 0;
        if (frameCount != 0) {
            System.arraycopy(frames, 0, sorted, 0, frameCount);
            Arrays.sort(sorted, 0, frameCount);
            p99 = sorted[(frameCount * 99 - 1) / 100];
        }
        int mspt = tickCount == 0 ? 0 : (int) Math.min(Integer.MAX_VALUE, tickSum / tickCount / 1_000);
        int state = pressure >= 95 ? CRITICAL : pressure >= 85 ? ELEVATED : NOMINAL;
        int mask = pressure >= 85 ? JIT_CODE_CACHE : 0;
        long worst = 0;
        int recent = 0;
        for (int i = 0; i < size; i++) {
            Hitch h = latest[i];
            if (now - h.end >= RECENT_NS) break;
            if (++recent >= 3 || h.wall >= (h.frame ? FRAME_LIMIT_NS : TICK_LIMIT_NS) * 2) state = CRITICAL;
            else state = Math.max(state, ELEVATED);
            if (h.wall > worst) {
                worst = h.wall;
                mask = h.mask;
            }
        }
        publisher.metrics(pressure, mspt, p99, state, mask);
    }

    // Only command execution formats text, never the hot path.
    synchronized void appendTo(List<String> output, long now) {
        output.add("Últimos tirones (" + size + "/" + LIMIT + "), más reciente primero");
        for (int i = 0; i < size; ++i) {
            Hitch h = latest[i];
            String cpu = h.cpu < 0 ? "n/d" : Math.round(100.0 * h.cpu / h.wall) + "%";
            output.add((h.frame ? "Frame " : "Tick ") + h.wall / 1_000_000.0 + " ms · hace "
                    + Math.max(0, now - h.end) / 1_000_000L + " ms · CPU " + cpu + " · "
                    + HitchClassifier.describe(h.mask));
        }
    }
}
