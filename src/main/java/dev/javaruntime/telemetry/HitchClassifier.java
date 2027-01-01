package dev.javaruntime.telemetry;

import static dev.javaruntime.api.RuntimePressureSnapshot.*;

/** Durations are positive, intervals are half open. Work with differences, not absolute deadlines. */
public final class HitchClassifier {
    private HitchClassifier() {}

    public static boolean overlaps(long endNs, long wallNs, long gcEndNs, long gcPauseNs) {
        if (gcPauseNs <= 0 || wallNs <= 0) return false;
        long age = endNs - gcEndNs;
        return age < wallNs && age > -gcPauseNs;
    }

    public static int classify(long wallNs, long cpuNs, boolean gcOverlap, int pressurePct) {
        int mask = gcOverlap ? GC : 0;
        if (pressurePct >= 85) mask |= JIT_CODE_CACHE;
        if (cpuNs >= 0 && wallNs > 0) {
            double ratio = (double) cpuNs / wallNs;
            if (ratio >= 0.85) mask |= CPU_SAT;
            else if (ratio < 0.50) mask |= IO_WAIT;
        }
        return mask;
    }

    public static String describe(int mask) {
        if (mask == 0) return "sin evidencia";
        StringBuilder text = new StringBuilder();
        if ((mask & GC) != 0) text.append("GC ");
        if ((mask & SAFEPOINT) != 0) text.append("SAFEPOINT ");
        if ((mask & CPU_SAT) != 0) text.append("CPU_SAT ");
        if ((mask & IO_WAIT) != 0) text.append("IO_WAIT/stall ");
        if ((mask & JIT_CODE_CACHE) != 0) text.append("JIT_CODE_CACHE ");
        return text.toString().trim();
    }
}
