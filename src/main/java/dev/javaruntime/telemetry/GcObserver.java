package dev.javaruntime.telemetry;

import com.sun.management.GarbageCollectionNotificationInfo;
import com.sun.management.GcInfo;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import javax.management.ListenerNotFoundException;
import javax.management.Notification;
import javax.management.NotificationEmitter;
import javax.management.NotificationListener;
import javax.management.openmbean.CompositeData;

/** No JMX payload escapes the notification callback. No JVM options are changed. */
final class GcObserver implements NotificationListener, AutoCloseable {
    private final List<NotificationEmitter> emitters = new ArrayList<>();
    private final HitchRingBuffer events;
    private final Thread worker;
    private final long bootNs;
    private volatile long missed;

    GcObserver(HitchRingBuffer events, Thread worker) {
        this.events = events;
        this.worker = worker;
        var runtime = ManagementFactory.getRuntimeMXBean();
        long start = System.nanoTime();
        long uptimeMs = runtime.getUptime();
        bootNs = start + (System.nanoTime() - start) / 2 - uptimeMs * 1_000_000L;
    }

    void register() {
        for (var gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            // A concurrent cycle is not a stop-the-world pause (notably ZGC Cycles).
            if (gc.getName().contains("Cycles") || gc.getName().contains("Concurrent")) continue;
            if (gc instanceof NotificationEmitter emitter) {
                try {
                    emitter.addNotificationListener(this, null, null);
                    emitters.add(emitter);
                } catch (RuntimeException ignored) {
                    missed++;
                }
            }
        }
    }

    @Override
    public void handleNotification(Notification notification, Object handback) {
        if (!GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION.equals(notification.getType())
                || !(notification.getUserData() instanceof CompositeData data)) return;
        GcInfo info = GarbageCollectionNotificationInfo.from(data).getGcInfo();
        enqueue(bootNs + info.getEndTime() * 1_000_000L, info.getDuration() * 1_000_000L);
    }

    // JMX is allowed to use multiple dispatchers. Serialize only this producer side.
    private synchronized void enqueue(long end, long pause) {
        if (!events.offer((byte) 0, end, pause, -1)) missed++;
        LockSupport.unpark(worker);
    }

    int listeners() { return emitters.size(); }
    long missed() { return missed; }

    @Override
    public void close() {
        for (var emitter : emitters) {
            try {
                emitter.removeNotificationListener(this);
            } catch (ListenerNotFoundException ignored) {
                // Already detached by the VM.
            }
        }
    }
}
