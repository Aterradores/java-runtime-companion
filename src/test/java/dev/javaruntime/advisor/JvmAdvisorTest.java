package dev.javaruntime.advisor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class JvmAdvisorTest {
    @TempDir Path dir;

    @Test
    void fourCoreClientEightGiB() throws IOException {
        var facts = new JvmFacts("25.0.5.1+2", "ZGC", 7000, 240, 4, 8, 8192, 100, true, true, false);
        var advisor = new JvmAdvisor(facts);
        assertEquals(5657, advisor.heapCeilingMiB());
        assertEquals(List.of("-XX:+UseG1GC", "-Xms1536m", "-Xmx5657m",
                "-XX:ReservedCodeCacheSize=512m"), advisor.arguments(52));
        String report = String.join("\n", advisor.report(52));
        assertTrue(report.contains("ZGC generacional"));
        assertTrue(report.contains("<384"));
        assertTrue(report.contains("Xmx supera"));
        Path args = advisor.export(dir, 52);
        assertEquals(dir.resolve("java-runtime-companion/recommended.args"), args);
        assertEquals(advisor.arguments(52), Files.readAllLines(args));
        assertFalse(Files.exists(dir.resolve("launcher.cfg")));
    }

    @Test
    void eightCoreDedicatedSixteenGiB() throws IOException {
        var facts = new JvmFacts("25", "G1GC", 14_000, 512, 8, 16, 16_384, 80, false, false, true);
        var advisor = new JvmAdvisor(facts);
        assertEquals(12_112, advisor.heapCeilingMiB());
        assertEquals(List.of("-XX:+UseG1GC", "-Xms2048m", "-Xmx12112m", "-XX:ReservedCodeCacheSize=768m"),
                Files.readAllLines(advisor.export(dir, 85)));
        assertEquals("-XX:ReservedCodeCacheSize=512m", advisor.arguments(80).getLast());
        assertTrue(advisor.report(80.1).toString().contains("encima del 80"));
        assertFalse(advisor.report(80).toString().contains("encima del 80"));
        assertTrue(advisor.report(80).toString().contains("SoftMaxHeapSize"));
        assertFalse(advisor.arguments(90).toString().contains("SoftMaxHeapSize"));
    }

    @Test
    void zgcAtEightGiBAndKnownCoreCount() {
        var sufficient = new JvmAdvisor(new JvmFacts("25", "ZGC", 8192, 384, 8, 16, 16384, 10, false, false, false));
        assertTrue(sufficient.arguments(40).contains("-XX:+UseZGC"));
        assertFalse(sufficient.report(40).toString().contains("Compara con G1"));
        var smallCpu = new JvmAdvisor(new JvmFacts("25", "ZGC", 8192, 384, 4, 8, 16384, 10, true, true, false));
        assertTrue(smallCpu.arguments(40).contains("-XX:+UseG1GC"));
        assertFalse(smallCpu.report(40).toString().contains("<384"));
        var smallHeap = new JvmAdvisor(new JvmFacts("25", "ZGC", 8191, 384, 8, 16, 16384, 10, true, false, false));
        assertTrue(smallHeap.arguments(40).contains("-XX:+UseG1GC"));
    }

    @Test
    void hostTopologyAndPackDetection() throws IOException {
        Path cpu = dir.resolve("cpuinfo");
        assertEquals(-1, JvmFacts.physicalCores(cpu));
        Files.writeString(cpu, "physical id : 0\ncore id : 1\n\nphysical id : 0\ncore id : 1\n\n"
                + "core id : 1\nphysical id : 1\n");
        assertEquals(2, JvmFacts.physicalCores(cpu));
        Files.writeString(dir.resolve("options.txt"), "resourcePacks:[\"vanilla\"]\n");
        assertFalse(JvmFacts.heavyAssets(dir, dir, true));
        Files.writeString(dir.resolve("iris.properties"), "enableShaders=true\nshaderPack=test.zip\n");
        assertTrue(JvmFacts.heavyAssets(dir, dir, true));
        Files.writeString(dir.resolve("options.txt"), "resourcePacks:[\"vanilla\",\"file/Patrix.zip\"]\n");
        assertTrue(JvmFacts.heavyAssets(dir, dir, false));
        JvmFacts local = JvmFacts.detect(10, false, dir, dir, false);
        assertTrue(local.heapMiB() > 0 && local.codeCacheMiB() > 0);
        assertEquals(System.getProperty("java.runtime.version"), local.jdk());
        assertFalse(local.shadersOrPacks());
    }

    @Test
    void refusesRedirectedOutputAndUnusableMemoryBudget() throws IOException {
        var advisor = new JvmAdvisor(new JvmFacts("25", "G1GC", 2048, 240, -1, 8, -1, 15, false, false, false));
        assertTrue(advisor.arguments(50).contains("-Xmx2048m"));
        var other = Files.writeString(dir.resolve("other"), "unchanged");
        Files.createDirectories(dir.resolve("java-runtime-companion"));
        Files.createSymbolicLink(dir.resolve("java-runtime-companion/recommended.args"), other);
        assertThrows(IOException.class, () -> advisor.export(dir, 50));
        assertEquals("unchanged", Files.readString(other));
        var tiny = new JvmAdvisor(new JvmFacts("25", "G1GC", 1024, 512, 2, 2, 1024, 300, true, false, false));
        assertThrows(IllegalStateException.class, () -> tiny.arguments(80));
    }
}
