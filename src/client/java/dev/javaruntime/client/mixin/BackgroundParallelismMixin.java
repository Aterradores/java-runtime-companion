package dev.javaruntime.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.javaruntime.stability.BackgroundParallelism;
import dev.javaruntime.stability.StabilityConfig;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Util.class)
abstract class BackgroundParallelismMixin {
    @ModifyExpressionValue(method = "makeExecutor(Ljava/lang/String;)Lnet/minecraft/TracingExecutor;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Util;maxAllowedExecutorThreads()I"),
            require = 0, allow = 1)
    private static int jrt$capMain(int original, String pool) {
        return BackgroundParallelism.clamp(original, pool, StabilityConfig.backgroundCap());
    }
}
