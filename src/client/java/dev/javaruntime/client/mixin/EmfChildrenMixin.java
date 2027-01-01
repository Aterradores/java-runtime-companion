package dev.javaruntime.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.javaruntime.stability.EntityPackPaths;
import java.util.Collection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "traben.entity_model_features.models.parts.EMFModelPart", remap = false)
abstract class EmfChildrenMixin {
    @ModifyExpressionValue(method = "renderLikeVanilla(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;values()Ljava/util/Collection;"), require = 0)
    private Collection<?> jrt$skipEmptyIterator(Collection<?> values) {
        return EntityPackPaths.children(values);
    }
}
