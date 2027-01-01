package dev.javaruntime.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.javaruntime.stability.PaletteWorkspace;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.Strategy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PalettedContainer.class)
abstract class PalettePackMixin<T> {
    // Keep acquire/release, the independent packed long[] and the codec inside
    // the original pack. The decode path never receives a borrowed array.
    @WrapMethod(method = "pack(Lnet/minecraft/world/level/chunk/Strategy;)Lnet/minecraft/world/level/chunk/PalettedContainerRO$PackedData;")
    private PalettedContainerRO.PackedData<T> jrt$pack(Strategy<T> strategy,
            Operation<PalettedContainerRO.PackedData<T>> original) {
        if (!PaletteWorkspace.worker()) return original.call(strategy);
        try (var scope = PaletteWorkspace.enter()) {
            return original.call(strategy);
        }
    }

    @WrapOperation(method = "pack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/PalettedContainer;reencodeContents(Lnet/minecraft/util/BitStorage;Lnet/minecraft/world/level/chunk/Palette;Lnet/minecraft/world/level/chunk/Palette;)[I"),
            require = 0)
    private int[] jrt$indices(BitStorage storage, Palette<T> from, Palette<T> to, Operation<int[]> original) {
        int[] ids = PaletteWorkspace.worker() ? PaletteWorkspace.tryEncode(storage, from, to) : null;
        if (ids == null) return original.call(storage, from, to);
        if (PaletteWorkspace.VERIFY) {
            var reference = new HashMapPalette<T>(storage.getBits());
            int[] expected = original.call(storage, from, reference);
            PaletteWorkspace.verify(ids, to, expected, reference);
        }
        return ids;
    }
}
