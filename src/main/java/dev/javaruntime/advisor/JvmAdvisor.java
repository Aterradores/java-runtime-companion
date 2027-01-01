package dev.javaruntime.advisor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/** Advice only. The generated arguments are for a future JVM. */
public final class JvmAdvisor {
    private final JvmFacts facts;

    public JvmAdvisor(JvmFacts facts) {
        this.facts = facts;
    }

    public long heapCeilingMiB() {
        if (facts.hostMiB() <= 0) return -1;
        return Math.max(0, Math.floorDiv((facts.hostMiB() - 600) * 100 - facts.mods() * 350L, 128));
    }

    private boolean smallCache() {
        return facts.shadersOrPacks() && facts.codeCacheMiB() > 0 && facts.codeCacheMiB() < 384;
    }

    private boolean constrainedZgc(long heap) {
        return facts.gc().equals("ZGC") &&
                (heap < 8192 || (facts.physicalCores() > 0 && facts.physicalCores() <= 4));
    }

    public List<String> report(double pressure) {
        var out = new ArrayList<String>();
        long cap = heapCeilingMiB();
        out.add("JRT · " + (facts.client() ? "cliente" : "servidor dedicado") + " · JDK " + facts.jdk()
                + " · " + facts.gc() + " · " + facts.mods() + " mods");
        out.add("CPU física/lógica " + known(facts.physicalCores()) + "/" + facts.logicalCores()
                + " · RAM " + known(facts.hostMiB()) + " MiB · Xmx " + facts.heapMiB()
                + " MiB · techo estimado " + known(cap) + " MiB");
        out.add("ReservedCodeCacheSize " + known(facts.codeCacheMiB()) + " MiB"
                + (facts.shadersOrPacks() ? " · shaders/paquetes detectados" : ""));
        if (pressure > 80) out.add("CodeCache por encima del 80 %. Revisa el segmento y amplía la reserva al reiniciar.");
        if (smallCache()) out.add("Shaders/paquetes con CodeCache <384 MiB. Prueba una reserva de 512 MiB.");
        if (facts.explicitSoftMax() && facts.gc().equals("G1GC")) {
            out.add("G1 en JDK 25 ignora SoftMaxHeapSize. Retira ese parámetro del perfil.");
        }
        if (constrainedZgc(facts.heapMiB())) {
            out.add("ZGC generacional con menos de 8 GiB de heap o hasta 4 núcleos físicos. Compara con G1.");
        }
        if (cap >= 0 && facts.heapMiB() > cap) {
            out.add("Xmx supera el techo estimado para dejar margen nativo. Reduce el heap o la carga de mods.");
        }
        return out;
    }

    private static String known(long n) {
        return n < 0 ? "n/d" : Long.toString(n);
    }

    public List<String> arguments(double pressure) {
        long cap = heapCeilingMiB();
        long heap = cap < 0 ? facts.heapMiB() : Math.min(cap, facts.heapMiB());
        if (heap <= 0) throw new IllegalStateException("Sin margen estimado para un heap viable");
        var flags = new ArrayList<String>();
        if (facts.gc().equals("G1GC") || constrainedZgc(heap)) flags.add("-XX:+UseG1GC");
        else if (facts.gc().equals("ZGC")) flags.add("-XX:+UseZGC");
        flags.add("-Xms" + Math.min(heap, facts.client() ? 1536L : 2048L) + "m");
        flags.add("-Xmx" + heap + "m");
        long cache = facts.codeCacheMiB();
        if (pressure > 80) cache = Math.max(cache, Math.min(2048, Math.max(512, (cache * 3 + 1) / 2)));
        if (smallCache()) cache = Math.max(cache, 512);
        if (cache > 0) flags.add("-XX:ReservedCodeCacheSize=" + cache + "m");
        return List.copyOf(flags);
    }

    public Path export(Path configDir, double pressure) throws IOException {
        List<String> flags = arguments(pressure);
        Path folder = configDir.resolve("java-runtime-companion");
        if (Files.isSymbolicLink(folder)) throw new IOException("El directorio de destino es un enlace simbólico");
        Files.createDirectories(folder);
        Path target = folder.resolve("recommended.args");
        Files.write(target, flags, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        return target;
    }
}
