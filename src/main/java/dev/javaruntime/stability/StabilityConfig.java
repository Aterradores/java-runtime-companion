package dev.javaruntime.stability;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.Strictness;
import dev.javaruntime.advisor.JvmFacts;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** One startup decision, shared by the Mixin plugin and the command. */
public record StabilityConfig(boolean backgroundWorkerPacing, boolean laptop15w, int parallelism,
                              boolean etfBlockNames, boolean emfEmptyChildren) {
    static final int AUTO = -1;

    public StabilityConfig(boolean backgroundWorkerPacing, boolean laptop15w) {
        this(backgroundWorkerPacing, laptop15w, AUTO);
    }

    public StabilityConfig(boolean backgroundWorkerPacing, boolean laptop15w, int parallelism) {
        this(backgroundWorkerPacing, laptop15w, parallelism, true, true);
    }

    private static final String DEFAULTS = """
            {
              "background_worker_pacing": false,
              "laptop_15w": false,
              "background_parallelism": "auto",
              "etf_block_names": true,
              "emf_empty_children": true
            }
            """;

    public enum Policy {
        ENABLED("habilitado"), OFF("desactivado"), DEDICATED("solo servidor integrado"),
        C2ME("omitido por C2ME"), SERVERCORE("omitido por ServerCore"),
        CORES("más de 4 núcleos físicos"), UNKNOWN("topología desconocida"), INVALID("configuración no válida");

        public final String label;
        Policy(String label) { this.label = label; }
    }

    record Plan(Policy priority, int cap, EntityPackHooks entities) {}

    private static final class Startup {
        static final Plan PLAN = detect(FabricLoader.getInstance());
    }

    public static Policy policy() { return Startup.PLAN.priority(); }
    public static int backgroundCap() { return Startup.PLAN.cap(); }

    public static EntityPackHooks entities() { return Startup.PLAN.entities(); }

    private static Plan detect(FabricLoader loader) {
        Path file = loader.getConfigDir().resolve("java-runtime-companion.json");
        try {
            StabilityConfig config = read(file);
            int cores = JvmFacts.physicalCores(Path.of("/proc/cpuinfo"));
            boolean client = loader.getEnvironmentType() == EnvType.CLIENT;
            Policy policy = config.select(client, loader.isModLoaded("c2me"), loader.isModLoaded("servercore"), cores);
            boolean laptop = client && config.parallelism == AUTO && cores == 4
                    && isLowPower(Path.of("/sys/class/powercap/intel-rapl:0"));
            return new Plan(policy, config.limit(policy, cores, Runtime.getRuntime().availableProcessors(),
                    laptop, System.getProperty("max.bg.threads") != null),
                    client ? EntityPackHooks.detect(config, loader) : EntityPackHooks.NONE);
        } catch (IOException | IllegalArgumentException | IllegalStateException | SecurityException invalid) {
            LoggerFactory.getLogger("Java Runtime Companion").warn(
                    "JRT no puede leer {}. Se conservan los trabajadores originales de Minecraft.", file, invalid);
            return new Plan(Policy.INVALID, 0, EntityPackHooks.NONE);
        }
    }

    // A manual Minecraft flag always wins. Zero means no change, including for the mixin plugin.
    int limit(Policy policy, int physical, int logical, boolean lowPower, boolean explicit) {
        if (explicit || parallelism == 0 || (policy != Policy.ENABLED && policy != Policy.OFF)) return 0;
        if (parallelism == AUTO) {
            return (laptop15w || (physical == 4 && logical == 8 && lowPower)) && logical > 4 ? 3 : 0;
        }
        if (!laptop15w && (physical < 1 || physical > 4)) return 0;
        return parallelism >= 3 && parallelism <= 5 && logical > parallelism + 1 ? parallelism : 0;
    }

    static boolean isLowPower(Path pkg) {
        try {
            if (!"long_term".equals(Files.readString(pkg.resolve("constraint_0_name")).trim())) return false;
            long micros = Long.parseLong(Files.readString(pkg.resolve("constraint_0_power_limit_uw")).trim());
            return micros > 0 && micros <= 15_000_000L;
        } catch (IOException | NumberFormatException | SecurityException unavailable) {
            return false;
        }
    }

    Policy select(boolean client, boolean c2me, boolean serverCore, int cores) {
        if (!client) return Policy.DEDICATED;
        if (c2me) return Policy.C2ME;
        if (serverCore) return Policy.SERVERCORE;
        if (!backgroundWorkerPacing) return Policy.OFF;
        if (laptop15w) return Policy.ENABLED;
        if (cores <= 0) return Policy.UNKNOWN;
        return cores <= 4 ? Policy.ENABLED : Policy.CORES;
    }

    static StabilityConfig read(Path file) throws IOException {
        if (Files.notExists(file)) {
            Files.createDirectories(file.getParent());
            try {
                Files.writeString(file, DEFAULTS, StandardOpenOption.CREATE_NEW);
            } catch (FileAlreadyExistsException createdElsewhere) {
                // Read the existing file. Never replace the user's settings.
            }
        }
        Boolean pacing = null, laptop = null, etf = null, emf = null;
        Integer cap = null;
        try (var reader = new JsonReader(Files.newBufferedReader(file))) {
            reader.setStrictness(Strictness.STRICT);
            reader.beginObject();
            while (reader.hasNext()) {
                switch (reader.nextName()) {
                    case "background_worker_pacing" -> pacing = flag(reader, pacing);
                    case "laptop_15w" -> laptop = flag(reader, laptop);
                    case "etf_block_names" -> etf = flag(reader, etf);
                    case "emf_empty_children" -> emf = flag(reader, emf);
                    case "background_parallelism" -> {
                        if (cap != null) throw new IOException("Repeated background_parallelism");
                        if (reader.peek() == JsonToken.STRING && "auto".equals(reader.nextString())) {
                            cap = AUTO;
                        } else if (reader.peek() == JsonToken.NUMBER) {
                            cap = switch (reader.nextString()) {
                                case "0" -> 0;
                                case "3" -> 3;
                                case "4" -> 4;
                                case "5" -> 5;
                                default -> throw new IOException("Expected auto, 0, 3, 4 or 5");
                            };
                        } else throw new IOException("Invalid background_parallelism");
                    }
                    default -> reader.skipValue();
                }
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("Unexpected JSON content");
        }
        return new StabilityConfig(Boolean.TRUE.equals(pacing), Boolean.TRUE.equals(laptop),
                cap == null ? AUTO : cap, !Boolean.FALSE.equals(etf), !Boolean.FALSE.equals(emf));
    }

    private static boolean flag(JsonReader reader, Boolean previous) throws IOException {
        if (previous != null || reader.peek() != JsonToken.BOOLEAN)
            throw new IOException("Expected a single boolean at " + reader.getPath());
        return reader.nextBoolean();
    }
}
