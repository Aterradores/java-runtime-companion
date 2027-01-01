package dev.javaruntime.api;

/**
 * Live, read-only view. Cache this instance, not a copy of its values.
 * Timestamps use System.nanoTime(), and the GC timestamp marks the end.
 */
public final class RuntimePressureSnapshot {
    public static final int NOMINAL = 0, ELEVATED = 1, CRITICAL = 2;
    public static final int GC = 1, SAFEPOINT = 2, CPU_SAT = 4, IO_WAIT = 8, JIT_CODE_CACHE = 16;

    private volatile long lastGcPauseNs;
    private volatile long lastGcTimestampNs;
    private volatile long gcSequence;
    private volatile int codeCachePressurePct = -1;
    private volatile int serverTickMsptMicros;
    private volatile int clientFrameP99Micros;
    private volatile int hitchBudgetState;
    private volatile int dominantCauseMask;

    private RuntimePressureSnapshot() {}

    public long gcSequence() { return gcSequence; }
    public long lastGcPauseNs() { return lastGcPauseNs; }
    public long lastGcTimestampNs() { return lastGcTimestampNs; }
    public int codeCachePressurePct() { return codeCachePressurePct; }
    public int serverTickMsptMicros() { return serverTickMsptMicros; }
    public int clientFrameP99Micros() { return clientFrameP99Micros; }
    public int hitchBudgetState() { return hitchBudgetState; }
    public int dominantCauseMask() { return dominantCauseMask; }

    /** Call after reading both fields. On failure, keep the last valid pair. */
    public boolean isGcStable(long before) {
        return (before & 1L) == 0 && gcSequence == before;
    }

    /** Single writer. A consumer of a view cannot create a writer for it. */
    public static final class Publisher {
        private final RuntimePressureSnapshot view = new RuntimePressureSnapshot();

        public RuntimePressureSnapshot snapshot() { return view; }

        public void gc(long pauseNs, long endNs) {
            long seq = view.gcSequence;
            view.gcSequence = seq + 1;
            view.lastGcPauseNs = pauseNs;
            view.lastGcTimestampNs = endNs;
            view.gcSequence = seq + 2;
        }

        public void metrics(int pressure, int tickMicros, int frameP99Micros, int state, int mask) {
            view.codeCachePressurePct = pressure;
            view.serverTickMsptMicros = tickMicros;
            view.clientFrameP99Micros = frameP99Micros;
            view.dominantCauseMask = mask;
            view.hitchBudgetState = state;
        }
    }
}
