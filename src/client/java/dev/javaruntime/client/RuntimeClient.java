package dev.javaruntime.client;

import dev.javaruntime.JavaRuntimeCompanion;
import dev.javaruntime.stability.EntityPackPaths;
import dev.javaruntime.stability.PaletteWorkspace;
import dev.javaruntime.telemetry.HitchProducer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;

public final class RuntimeClient implements ClientModInitializer {
    private static HitchProducer frames;

    @Override
    public void onInitializeClient() {
        frames = JavaRuntimeCompanion.monitor().frames();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
                dispatcher.register(ClientCommands.literal("jrt")
                        .then(ClientCommands.literal("report").executes(ctx ->
                                JavaRuntimeCompanion.report(ctx.getSource()::sendFeedback)))
                        .then(ClientCommands.literal("export-args").executes(ctx ->
                                JavaRuntimeCompanion.exportArgs(ctx.getSource().getClient(),
                                        ctx.getSource()::sendFeedback)))));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            JavaRuntimeCompanion.monitor().close();
            EntityPackPaths.reportVerification();
            PaletteWorkspace.reportVerification();
        });
    }

    // Invoked from the transformed Minecraft class, hence public.
    public static void frameBoundary() {
        if (frames != null) frames.frameBoundary();
    }
}
