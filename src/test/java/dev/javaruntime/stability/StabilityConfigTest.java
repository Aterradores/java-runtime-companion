package dev.javaruntime.stability;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static dev.javaruntime.stability.StabilityConfig.Policy.*;
import static org.junit.jupiter.api.Assertions.*;

class StabilityConfigTest {
    private static final String WORKERS = "dev.javaruntime.client.mixin.BackgroundWorkerMixin";
    private static final String TARGET = "net.minecraft.util.Util";

    @Test void createsSafeDefaultsAndNeverRewritesExistingConfig(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("config/java-runtime-companion.json");
        assertEquals(new StabilityConfig(false, false), StabilityConfig.read(file));
        String custom = "{\"laptop_15w\":true,\"other\":{\"flag\":false}}";
        Files.writeString(file, custom);
        var config = StabilityConfig.read(file);
        assertEquals(OFF, config.select(true, false, false, 4));
        assertEquals(custom, Files.readString(file));
        Files.writeString(file, "{\"background_worker_pacing\":true}");
        assertEquals(new StabilityConfig(true, false), StabilityConfig.read(file));
    }

    @Test void badFlagsCannotAccidentallyEnablePacing(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("settings.json");
        for (String malformed : new String[]{"{\"background_worker_pacing\":\"true\"}",
                "{\"laptop_15w\":1}", "{\"laptop_15w\":true,\"laptop_15w\":false}", "{\"laptop_15w\":"}) {
            Files.writeString(file, malformed);
            assertThrows(IOException.class, () -> StabilityConfig.read(file));
            assertEquals(malformed, Files.readString(file));
        }
    }

    @Test void physicalCoresAndExplicitLaptopOverrideAreIndependentOfWorkerOptIn() {
        var enabled = new StabilityConfig(true, false);
        assertEquals(ENABLED, enabled.select(true, false, false, 4));
        assertEquals(ENABLED, enabled.select(true, false, false, 1));
        assertEquals(CORES, enabled.select(true, false, false, 5));
        assertEquals(UNKNOWN, enabled.select(true, false, false, -1));
        var laptop = new StabilityConfig(true, true);
        assertEquals(ENABLED, laptop.select(true, false, false, 8));
        assertEquals(ENABLED, laptop.select(true, false, false, -1));
        assertEquals(DEDICATED, laptop.select(false, false, false, 4));
    }

    @Test void mixinPluginGatesOnlyTheWorkerHookEvenOnForcedLaptop() {
        var requested = new StabilityConfig(true, true);
        for (boolean c2me : new boolean[]{false, true}) {
            for (boolean serverCore : new boolean[]{false, true}) {
                var policy = requested.select(true, c2me, serverCore, 4);
                var plugin = new StabilityPlugin(policy);
                assertEquals(!c2me && !serverCore, plugin.shouldApplyMixin(TARGET, WORKERS));
                assertTrue(plugin.shouldApplyMixin("net.minecraft.client.Minecraft",
                        "dev.javaruntime.client.mixin.FrameBoundaryMixin"));
                assertFalse(plugin.shouldApplyMixin("other.Class", WORKERS));
            }
        }
        for (var policy : StabilityConfig.Policy.values()) {
            assertEquals(policy == ENABLED, new StabilityPlugin(policy).shouldApplyMixin(TARGET, WORKERS));
        }
    }
}
