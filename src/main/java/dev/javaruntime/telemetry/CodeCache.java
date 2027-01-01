package dev.javaruntime.telemetry;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.util.ArrayList;
import java.util.List;

/** Read only by the daemon. The most occupied segment controls the alert. */
public final class CodeCache {
    private final List<MemoryPoolMXBean> pools = new ArrayList<>();

    public CodeCache() {
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            switch (pool.getName()) {
                case "CodeHeap 'non-nmethods'", "CodeHeap 'profiled nmethods'",
                     "CodeHeap 'non-profiled nmethods'", "Code Cache" -> pools.add(pool);
            }
        }
    }

    public record Usage(double percent, String details) {
        public int pressure() { return (int) percent; }
    }

    public Usage sample() {
        StringBuilder text = new StringBuilder();
        double worst = -1;
        for (MemoryPoolMXBean pool : pools) {
            var usage = pool.getUsage();
            if (usage == null || usage.getMax() <= 0) continue;
            double pct = 100.0 * usage.getUsed() / usage.getMax();
            worst = Math.max(worst, pct);
            if (!text.isEmpty()) text.append(" · ");
            text.append(pool.getName()).append(' ').append((int) pct).append('%');
        }
        return new Usage(worst, text.isEmpty() ? "sin datos" : text.toString());
    }
}
