package dev.javaruntime.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.javaruntime.stability.EntityPackPaths;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "traben.entity_texture_features.features.property_reading.properties.optifine_properties.BlocksProperty", remap = false)
abstract class EtfBlockNameMixin {
    @WrapOperation(method = "getFromStateBlockNameOnly(Lnet/minecraft/world/level/block/state/BlockState;)Ljava/lang/String;",
            at = @At(value = "INVOKE", target = "Ljava/lang/String;replaceFirst(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"),
            require = 0)
    private String jrt$blockName(String input, String pattern, String replacement, Operation<String> original) {
        return "minecraft:".equals(pattern) && "".equals(replacement)
                ? EntityPackPaths.blockName(input)
                : original.call(input, pattern, replacement);
    }
}
