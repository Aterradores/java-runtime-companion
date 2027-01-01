package dev.javaruntime.stability;

import java.util.WeakHashMap;
import java.util.concurrent.ForkJoinWorkerThread;

/** Only workers returned by Util's Main factory are eligible. No task wrapping or pool replacement. */
public final class BackgroundWorkers {
    public static final BackgroundWorkers INSTANCE = new BackgroundWorkers();
    static final int LOW = Thread.MIN_PRIORITY + 1;
    private final WeakHashMap<ForkJoinWorkerThread, Boolean> workers = new WeakHashMap<>();
    private boolean integrated, hot;
    private long openedAt;
    private int lowered, restored, denied;

    BackgroundWorkers() {}

    /** Factory path, including workers created before Fabric's main entrypoint. */
    public synchronized void register(String poolName, ForkJoinWorkerThread worker) {
        if (!"Main".equals(poolName) || worker == null || workers.containsKey(worker)) return;
        workers.put(worker, hot && change(worker, Thread.NORM_PRIORITY, LOW));
    }

    public synchronized void openWorld(long now) {
        openedAt = now;
        integrated = true;
    }

    public synchronized void closeWorld() {
        integrated = false;
        setHot(false);
    }

    /** Called by the daemon on hitches and at 1 Hz. No calls on the render or tick paths. */
    public synchronized void update(long now, long frameHitchEnd, long recentNs) {
        long age = now - frameHitchEnd;
        setHot(integrated && frameHitchEnd - openedAt >= 0 && age >= 0 && age < recentNs);
    }

    private void setHot(boolean next) {
        if (next == hot) return;
        hot = next;
        for (var entry : workers.entrySet()) {
            var worker = entry.getKey();
            if (worker == null) continue;
            if (next) {
                entry.setValue(change(worker, Thread.NORM_PRIORITY, LOW));
            } else if (entry.getValue()) {
                change(worker, LOW, Thread.NORM_PRIORITY);
                entry.setValue(false);
            }
        }
    }

    // Respect an external priority and only undo a change that we still own.
    private boolean change(ForkJoinWorkerThread worker, int expected, int target) {
        if (worker.getState() == Thread.State.TERMINATED || worker.getPriority() != expected) return false;
        try {
            worker.setPriority(target);
            if (worker.getPriority() == target) {
                if (target == LOW) lowered++;
                else restored++;
                return true;
            }
        } catch (SecurityException unavailable) {
            // A host may deny priority changes. Never retry through native calls.
        }
        denied++;
        return false;
    }

    public synchronized String status() {
        int live = 0, low = 0;
        for (var e : workers.entrySet()) {
            var worker = e.getKey();
            if (worker == null || !worker.isAlive()) continue;
            live++;
            if (e.getValue() && worker.getPriority() == LOW) low++;
        }
        return "Worker-Main · vivos=" + live + " prioridadJVM2=" + low + " reducciones=" + lowered
                + " restauraciones=" + restored + " fallos=" + denied;
    }
}
