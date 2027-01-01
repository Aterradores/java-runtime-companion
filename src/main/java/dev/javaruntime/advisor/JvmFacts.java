package dev.javaruntime.advisor;

import com.sun.management.HotSpotDiagnosticMXBean;
import com.sun.management.OperatingSystemMXBean;
import com.sun.management.VMOption;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Properties;

/** Cold-path inventory. Unknown host quantities are -1, never guessed from SMT. */
public record JvmFacts(String jdk, String gc, long heapMiB, long codeCacheMiB,
                       int physicalCores, int logicalCores, long hostMiB, int mods,
                       boolean client, boolean shadersOrPacks, boolean explicitSoftMax) {
    private static final long MIB = 1L << 20;

    public static JvmFacts detect(int mods, boolean client, Path game, Path config, boolean iris) {
        var vm = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
        var os = ManagementFactory.getOperatingSystemMXBean();
        long host = os instanceof OperatingSystemMXBean ext ? ext.getTotalMemorySize() / MIB : -1;
        String collector = "desconocido";
        for (String name : new String[]{"G1GC", "ZGC", "ParallelGC", "SerialGC", "ShenandoahGC", "EpsilonGC"}) {
            VMOption enabled = option(vm, "Use" + name);
            if (enabled != null && Boolean.parseBoolean(enabled.getValue())) {
                collector = name;
                break;
            }
        }
        if (collector.equals("desconocido") && !ManagementFactory.getGarbageCollectorMXBeans().isEmpty()) {
            collector = ManagementFactory.getGarbageCollectorMXBeans().getFirst().getName();
        }
        VMOption soft = option(vm, "SoftMaxHeapSize");
        boolean explicit = soft != null && soft.getOrigin() != VMOption.Origin.DEFAULT
                && soft.getOrigin() != VMOption.Origin.ERGONOMIC;
        long heap = size(vm, "MaxHeapSize", Runtime.getRuntime().maxMemory());
        long code = size(vm, "ReservedCodeCacheSize", -1);
        return new JvmFacts(System.getProperty("java.runtime.version"), collector, heap, code,
                physicalCores(Path.of("/proc/cpuinfo")), os.getAvailableProcessors(), host, mods,
                client, client && heavyAssets(game, config, iris), explicit);
    }

    private static VMOption option(HotSpotDiagnosticMXBean vm, String name) {
        if (vm == null) return null;
        try {
            return vm.getVMOption(name);
        } catch (IllegalArgumentException | SecurityException unavailable) {
            return null;
        }
    }

    private static long size(HotSpotDiagnosticMXBean vm, String name, long fallback) {
        VMOption value = option(vm, name);
        long bytes = value == null ? fallback : Long.parseLong(value.getValue());
        return bytes < 0 ? -1 : (bytes + MIB - 1) / MIB;
    }

    public static int physicalCores(Path cpuInfo) {
        var cores = new HashSet<String>();
        String socket = null, core = null;
        try (var reader = Files.newBufferedReader(cpuInfo)) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.isBlank()) {
                    socket = null;
                    core = null;
                    continue;
                }
                int delim = line.indexOf(':');
                if (delim < 0) continue;
                String key = line.substring(0, delim).trim();
                if (key.equals("physical id")) socket = line.substring(delim + 1).trim();
                if (key.equals("core id")) core = line.substring(delim + 1).trim();
                if (socket != null && core != null) cores.add(socket + "/" + core);
            }
        } catch (IOException | SecurityException unavailable) {
            return -1;
        }
        return cores.isEmpty() ? -1 : cores.size();
    }

    static boolean heavyAssets(Path game, Path config, boolean iris) {
        if (iris) {
            Properties p = new Properties();
            try (var reader = Files.newBufferedReader(config.resolve("iris.properties"))) {
                p.load(reader);
                String pack = p.getProperty("shaderPack", "").trim();
                if (Boolean.parseBoolean(p.getProperty("enableShaders", "true"))
                        && !pack.isEmpty() && !pack.equalsIgnoreCase("(off)")) return true;
            } catch (IOException | IllegalArgumentException | SecurityException unavailable) {
                // Fall through to the active resource pack selection.
            }
        }
        try (var reader = Files.newBufferedReader(game.resolve("options.txt"))) {
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.startsWith("resourcePacks:")) return line.contains("\"file/");
            }
        } catch (IOException | SecurityException unavailable) {
            return false;
        }
        return false;
    }
}
