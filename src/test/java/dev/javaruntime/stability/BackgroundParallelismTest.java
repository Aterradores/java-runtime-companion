package dev.javaruntime.stability;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static dev.javaruntime.stability.StabilityConfig.Policy.*;
import static org.junit.jupiter.api.Assertions.*;

class BackgroundParallelismTest {
    private static final String HOOK = "dev.javaruntime.client.mixin.BackgroundParallelismMixin";
    private static final String UTIL = "net.minecraft.util.Util";

    @Test void autoIsLimitedToTheMeasuredProfile() {
        var cfg = new StabilityConfig(false, false);
        assertEquals(3, cfg.limit(OFF, 4, 8, true, false));
        assertEquals(0, cfg.limit(OFF, 4, 8, true, true));
        assertEquals(0, cfg.limit(OFF, 4, 8, false, false));
        for (int cores : new int[]{-1, 0, 2, 6, 8}) {
            assertEquals(0, cfg.limit(OFF, cores, 8, true, false));
        }
        for (int threads : new int[]{1, 4, 6, 12, 16}) {
            assertEquals(0, cfg.limit(OFF, 4, threads, true, false));
        }
        assertEquals(3, new StabilityConfig(false, true).limit(OFF, -1, 8, false, false));
        assertEquals(0, new StabilityConfig(false, true, 0).limit(OFF, 4, 8, true, false));
    }

    @Test void exclusionsAndExplicitMinecraftPropertyWin() {
        var forced = new StabilityConfig(true, true, 4);
        for (var policy : new StabilityConfig.Policy[]{C2ME, SERVERCORE, DEDICATED, INVALID, CORES, UNKNOWN}) {
            assertEquals(0, forced.limit(policy, 4, 8, true, false));
            assertFalse(new StabilityPlugin(policy, 4).shouldApplyMixin(UTIL, HOOK));
        }
        for (var policy : new StabilityConfig.Policy[]{ENABLED, OFF}) {
            assertEquals(0, forced.limit(policy, 4, 8, true, true));
            assertEquals(4, forced.limit(policy, 4, 8, true, false));
            assertTrue(new StabilityPlugin(policy, 4).shouldApplyMixin(UTIL, HOOK));
            assertFalse(new StabilityPlugin(policy, 0).shouldApplyMixin(UTIL, HOOK));
            assertFalse(new StabilityPlugin(policy, 4).shouldApplyMixin("Other", HOOK));
        }
    }

    @Test void respectsOtherExecutorsAndSmallerLimits() {
        for (int size : new int[]{0, 1, 2, 3, 5, 7, 15}) {
            for (int cap : new int[]{3, 4, 5}) {
                assertEquals(Math.min(size, cap), BackgroundParallelism.clamp(size, "Main", cap));
                assertEquals(size, BackgroundParallelism.clamp(size, "IO", cap));
                assertEquals(size, BackgroundParallelism.clamp(size, "Main", 0));
            }
        }
    }

    @Test void missingOrInvalidPowerLimitDoesNotOptIn(@TempDir Path pkg) throws IOException {
        assertFalse(StabilityConfig.isLowPower(pkg));
        Path name = pkg.resolve("constraint_0_name");
        Path value = pkg.resolve("constraint_0_power_limit_uw");
        Files.writeString(name, "long_term\n");
        for (String text : new String[]{"0", "-1", "15W", "15000001"}) {
            Files.writeString(value, text);
            assertFalse(StabilityConfig.isLowPower(pkg));
        }
        Files.writeString(value, "15000000\n");
        assertTrue(StabilityConfig.isLowPower(pkg));
        Files.writeString(name, "short_term");
        assertFalse(StabilityConfig.isLowPower(pkg));
    }

    @Test void oldAndNewFilesRemainUntouched(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("options.json");
        String old = "{\"background_worker_pacing\":false,\"laptop_15w\":false}";
        Files.writeString(file, old);
        assertEquals(StabilityConfig.AUTO, StabilityConfig.read(file).parallelism());
        assertEquals(old, Files.readString(file));
        String prefix = "{\"background_parallelism\":";
        for (int option : new int[]{0, 3, 4, 5}) {
            Files.writeString(file, prefix + option + "}");
            assertEquals(option, StabilityConfig.read(file).parallelism());
        }
        for (String option : new String[]{"-1", "1", "6", "false", "null", "3.0", "\"4\"", "\"AUTO\"",
                "3,\"background_parallelism\":4"}) {
            var invalid = prefix + option + "}";
            Files.writeString(file, invalid);
            assertThrows(IOException.class, () -> StabilityConfig.read(file));
            assertEquals(invalid, Files.readString(file));
        }
    }
}
