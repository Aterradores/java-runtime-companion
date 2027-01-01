package dev.javaruntime.server;

import dev.javaruntime.JavaRuntimeCompanion;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.Commands;

public final class RuntimeServer implements DedicatedServerModInitializer {
    @Override
    public void onInitializeServer() {
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> {
            var root = dispatcher.register(Commands.literal("jrt")
                    .requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                    .then(Commands.literal("report").executes(ctx ->
                            JavaRuntimeCompanion.report(ctx.getSource()::sendSystemMessage)))
                    .then(Commands.literal("export-args").executes(ctx ->
                            JavaRuntimeCompanion.exportArgs(ctx.getSource().getServer(),
                                    ctx.getSource()::sendSystemMessage))));
            // A client with the companion installed can unambiguously target the remote JVM.
            dispatcher.register(Commands.literal("jrt-server")
                    .requires(Commands.hasPermission(Commands.LEVEL_ADMINS)).redirect(root));
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> JavaRuntimeCompanion.monitor().close());
    }
}
