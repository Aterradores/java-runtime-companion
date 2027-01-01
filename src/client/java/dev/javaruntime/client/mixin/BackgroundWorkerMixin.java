package dev.javaruntime.client.mixin;

import dev.javaruntime.stability.BackgroundWorkers;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Util.class)
abstract class BackgroundWorkerMixin {
    // Minecraft 26.3 creates BACKGROUND_EXECUTOR via makeExecutor("Main").
    @Inject(method = "lambda$makeExecutor$0(Ljava/lang/String;Ljava/util/concurrent/atomic/AtomicInteger;"
            + "Ljava/util/concurrent/ForkJoinPool;)Ljava/util/concurrent/ForkJoinWorkerThread;",
            at = @At("RETURN"), require = 0, allow = 1)
    private static void jrt$trackMainWorker(String poolName, AtomicInteger sequence, ForkJoinPool pool,
                                           CallbackInfoReturnable<ForkJoinWorkerThread> result) {
        BackgroundWorkers.INSTANCE.register(poolName, result.getReturnValue());
    }
}
