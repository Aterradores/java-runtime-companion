package dev.javaruntime;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import static org.junit.jupiter.api.Assertions.*;

public final class AllocationCheck {
    private AllocationCheck() {}

    /** Allocation counters belong to this test thread only. Warm class loading and JIT first. */
    public static long measure(Runnable work) {
        var bean = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        assertNotNull(bean);
        assertTrue(bean.isThreadAllocatedMemorySupported());
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        bean.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 6; ++i) work.run();
        long start = bean.getCurrentThreadAllocatedBytes();
        work.run();
        long end = bean.getCurrentThreadAllocatedBytes();
        assertTrue(start >= 0 && end >= start);
        return end - start;
    }
}
