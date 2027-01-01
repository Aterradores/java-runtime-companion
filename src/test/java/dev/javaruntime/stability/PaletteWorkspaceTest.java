package dev.javaruntime.stability;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.FutureTask;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.PaletteResize;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PaletteWorkspaceTest {
    private static HashMapPalette<Object> palette(int bits, int count) {
        var p = new HashMapPalette<Object>(bits);
        for (int i = 0; i < count; i++) p.idFor(new Object(), PaletteResize.noResizeExpected());
        return p;
    }

    @Test void randomizedIndicesAndIdentityMatchIncludingNonDivisorsOf64() {
        Random random = new Random(620363L);
        for (int size : new int[]{4096,64}) for (int bits : new int[]{1,3,4,5,7,8,13}) {
            int n = Math.min(1 << bits, 220);
            var source = palette(bits,n);
            var dest = palette(bits,0);
            int[] ids = new int[size];
            var first = new ArrayList<Integer>();
            int[] expected = new int[size];
            for (int i = 0; i < size; i++) {
                ids[i] = i>0 && random.nextBoolean() ? ids[i-1] : random.nextInt(n);
                if (!first.contains(ids[i])) first.add(ids[i]);
                expected[i] = first.indexOf(ids[i]);
            }
            var storage = new SimpleBitStorage(bits,size,ids);
            long[] packed;
            try (var scope = PaletteWorkspace.enter()) {
                int[] actual = PaletteWorkspace.tryEncode(storage,source,dest);
                assertArrayEquals(expected,actual);
                assertEquals(first.size(),dest.getSize());
                for (int i = 0; i < first.size(); i++) assertSame(source.valueFor(first.get(i)),dest.valueFor(i));
                packed = new SimpleBitStorage(bits,size,actual).getRaw();
                Arrays.fill(actual,-1);
            }
            assertArrayEquals(new SimpleBitStorage(bits,size,expected).getRaw(),packed);
        }
    }

    @Test void zeroStorageOverwritesStaleIdsAndScratchIsThreadLocal() throws Exception {
        var storage = new ZeroBitStorage(4096);
        var from = palette(0,1);
        int[] previous;
        try (var scope = PaletteWorkspace.enter()) {
            previous = PaletteWorkspace.tryEncode(storage,from,palette(0,0));
            Arrays.fill(previous,7);
        }
        try (var scope = PaletteWorkspace.enter()) {
            assertSame(previous, PaletteWorkspace.tryEncode(storage,from,palette(0,0)));
            assertArrayEquals(new int[4096],previous);
            var future = new FutureTask<>(() -> {
                try (var inner = PaletteWorkspace.enter()) {
                    return PaletteWorkspace.tryEncode(storage,from,palette(0,0));
                }
            });
            Thread.ofPlatform().start(future);
            assertNotSame(previous, future.get());
        }
    }

    @Test void recursionAndExceptionCannotLeakScratch() {
        var storage = new ZeroBitStorage(64);
        var from = palette(0,1);
        assertNull(PaletteWorkspace.tryEncode(storage,from,palette(0,0)));
        assertThrows(IllegalStateException.class, () -> {
            try (var scope = PaletteWorkspace.enter()) {
                int[] ids = PaletteWorkspace.tryEncode(storage,from,palette(0,0));
                assertNotNull(ids);
                try (var inner = PaletteWorkspace.enter()) {
                    assertNull(PaletteWorkspace.tryEncode(storage,from,palette(0,0)));
                }
                assertNull(PaletteWorkspace.tryEncode(storage,from,palette(0,0)));
                throw new IllegalStateException("codec failed");
            }
        });
        try (var scope = PaletteWorkspace.enter()) {
            assertNotNull(PaletteWorkspace.tryEncode(storage,from,palette(0,0)));
        }
    }

    @Test void rejectCustomStorageUnexpectedDimensionsAndNonEmptyTargets() {
        var from = palette(0,1);
        try (var scope = PaletteWorkspace.enter()) {
            assertNull(PaletteWorkspace.tryEncode(new ZeroBitStorage(128),from,palette(0,0)));
            assertNull(PaletteWorkspace.tryEncode(new ZeroBitStorage(64){},from,palette(0,0)));
            assertNull(PaletteWorkspace.tryEncode(new ZeroBitStorage(64),from,palette(0,1)));
        }
    }

    @Test void competingModsInvalidConfigurationAndDedicatedKeepVanilla() {
        for (var p : StabilityConfig.Policy.values()) {
            for (boolean excluded : new boolean[]{false,true}) {
                var plugin = new StabilityPlugin(p,0,EntityPackHooks.NONE,excluded);
                boolean allow = !excluded && (p==StabilityConfig.Policy.OFF || p==StabilityConfig.Policy.ENABLED);
                assertEquals(allow,plugin.shouldApplyMixin(StabilityPlugin.CONTAINER,StabilityPlugin.PACK));
                assertFalse(plugin.shouldApplyMixin("unrelated",StabilityPlugin.PACK));
            }
        }
    }
}
