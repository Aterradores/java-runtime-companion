package dev.javaruntime.stability;

/** A ceiling on the original Main executor, applied once at construction. */
public final class BackgroundParallelism {
    private BackgroundParallelism() {}

    public static int clamp(int original, String pool, int cap) {
        return cap >= 3 && cap <= 5 && "Main".equals(pool) ? Math.min(original, cap) : original;
    }
}
