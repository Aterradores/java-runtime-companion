package dev.javaruntime.client.mixin;

import dev.javaruntime.client.RuntimeClient;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Minecraft.class)
abstract class FrameBoundaryMixin {
    // Pass the original primitive through unchanged. No CallbackInfo or argument array.
    @ModifyArg(method = "renderFrame(Z)V", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/components/DebugScreenOverlay;logFrameDuration(J)V"),
            index = 0, require = 1, allow = 1)
    private long jrt$frameBoundary(long vanillaDuration) {
        RuntimeClient.frameBoundary();
        return vanillaDuration;
    }
}
