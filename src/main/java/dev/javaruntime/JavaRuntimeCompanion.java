package dev.javaruntime;

import dev.javaruntime.advisor.JvmAdvisor;
import dev.javaruntime.advisor.JvmFacts;
import dev.javaruntime.api.RuntimeCompanionSpi;
import dev.javaruntime.telemetry.RuntimeMonitor;
import dev.javaruntime.stability.BackgroundWorkers;
import dev.javaruntime.stability.StabilityConfig;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import java.util.concurrent.ForkJoinPool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

public final class JavaRuntimeCompanion implements ModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("Java Runtime Companion");
    private static RuntimeMonitor monitor;
    private static JvmAdvisor advisor;
    private static Path config;
    private static List<EntrypointContainer<RuntimeCompanionSpi>> consumers;
    private static int connected;
    private static BackgroundWorkers workers;
    private static String workerReport;
    private static volatile String syncWrites = "sync-chunk-writes · sin servidor local";

    @Override
    public void onInitialize() {
        FabricLoader loader = FabricLoader.getInstance();
        boolean client = loader.getEnvironmentType() == EnvType.CLIENT;
        config = loader.getConfigDir();
        var facts = JvmFacts.detect(loader.getAllMods().size(), client, loader.getGameDir(), config,
                loader.isModLoaded("iris"));
        advisor = new JvmAdvisor(facts);
        var policy = StabilityConfig.policy();
        if (client && policy == StabilityConfig.Policy.ENABLED) workers = BackgroundWorkers.INSTANCE;
        LOG.info("JRT prioridad={} · núcleos físicos={}", policy, facts.physicalCores());
        if (client) {
            int limit = StabilityConfig.backgroundCap();
            int actual = Util.backgroundExecutor().service() instanceof ForkJoinPool pool ? pool.getParallelism() : -1;
            workerReport = "Worker-Main · límite JRT=" + (limit == 0 ? "sin ajuste" : limit)
                    + " · paralelismo=" + (actual < 0 ? "n/d" : actual);
            LOG.info("JRT {}", workerReport);
            LOG.info("JRT {}", StabilityConfig.entities().status());
        }
        monitor = new RuntimeMonitor(client, workers);
        monitor.start();
        ServerTickEvents.START_SERVER_TICK.register(JavaRuntimeCompanion::startTick);
        ServerTickEvents.END_SERVER_TICK.register(JavaRuntimeCompanion::endTick);
        ServerLifecycleEvents.SERVER_STARTED.register(JavaRuntimeCompanion::serverStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(JavaRuntimeCompanion::serverStopping);
        ServerLifecycleEvents.SERVER_STOPPED.register(JavaRuntimeCompanion::resetServer);

        consumers = List.copyOf(loader.getEntrypointContainers(
                RuntimeCompanionSpi.ENTRYPOINT, RuntimeCompanionSpi.class));
        for (var container : consumers) {
            try {
                container.getEntrypoint().onRuntimeReady(monitor.snapshot());
                connected++;
            } catch (RuntimeException | LinkageError failure) {
                LOG.warn("No se pudo conectar el consumidor SPI {}",
                        container.getProvider().getMetadata().getId(), failure);
            }
        }
        LOG.info("JRT activo · {} · {} · SPI {}/{}", facts.jdk(), facts.gc(), connected, consumers.size());
    }

    private static void startTick(MinecraftServer server) { monitor.ticks().startTick(); }
    private static void endTick(MinecraftServer server) { monitor.ticks().endTick(); }
    private static void serverStarted(MinecraftServer server) {
        syncWrites = writeStatus(server.forceSynchronousWrites());
        LOG.info("JRT {}", syncWrites);
        if (workers != null) workers.openWorld(System.nanoTime());
    }

    static String writeStatus(boolean synchronous) {
        return synchronous
                ? "sync-chunk-writes · activo. Las escrituras síncronas pueden aumentar la espera de E/S al guardar."
                : "sync-chunk-writes · inactivo";
    }

    private static void serverStopping(MinecraftServer server) {
        if (workers != null) {
            workers.closeWorld();
            LOG.info("JRT cierre · {}", workers.status());
        }
    }

    private static void resetServer(MinecraftServer server) {
        if (workers != null) workers.closeWorld();
        syncWrites = "sync-chunk-writes · sin servidor local";
        monitor.ticks().reset();
    }

    public static RuntimeMonitor monitor() { return monitor; }

    /** Cold command path. Does not run at the frame or tick boundary. */
    public static int report(Consumer<Component> reply) {
        var lines = advisor.report(monitor.codeCache().percent());
        lines.add("SPI · consumidores conectados " + connected + "/" + consumers.size());
        lines.add(syncWrites);
        if (workerReport != null) {
            lines.add(workerReport);
            lines.add(StabilityConfig.entities().status());
        }
        lines.add("Prioridad de fondo · " + StabilityConfig.policy().label);
        if (workers != null) lines.add(workers.status());
        monitor.appendReport(lines);
        for (String line : lines) reply.accept(Component.literal(line));
        return 1;
    }

    public static int exportArgs(Executor gameThread, Consumer<Component> reply) {
        double pressure = monitor.codeCache().percent();
        CompletableFuture.supplyAsync(() -> {
            try {
                return "Argumentos escritos en " + advisor.export(config, pressure)
                        + ". Revisa los duplicados antes de reiniciar.";
            } catch (IOException | RuntimeException failure) {
                LOG.warn("No se pudo exportar el perfil JVM", failure);
                return "No se pudo exportar el perfil JVM. Revisa el registro.";
            }
        }).thenAcceptAsync(message -> reply.accept(Component.literal(message)), gameThread);
        return 1;
    }
}
