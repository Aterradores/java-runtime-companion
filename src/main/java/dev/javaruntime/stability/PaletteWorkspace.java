package dev.javaruntime.stability;

import java.util.Arrays;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PaletteResize;
import org.slf4j.LoggerFactory;

/**
 * Scratch for vanilla 26.3 pack(), borrowed until its SimpleBitStorage has
 * copied the indices into its own long[]. Never store palettes or chunks.
 */
public final class PaletteWorkspace implements AutoCloseable {
    private static final int BLOCKS = 4096;
    private static final int BIOMES = 64;
    private static final ThreadLocal<PaletteWorkspace> LOCAL = ThreadLocal.withInitial(PaletteWorkspace::new);
    public static final boolean VERIFY = Boolean.getBoolean("jrt.verify_pack");
    private static final LongAdder large = new LongAdder(), small = new LongAdder();

    private int[] blocks, biomes;
    private int depth;
    private boolean borrowed;

    private PaletteWorkspace() {}

    public static boolean worker() {
        return Thread.currentThread().getName().startsWith("Worker-Main-");
    }

    public static PaletteWorkspace enter() {
        PaletteWorkspace scope = LOCAL.get();
        scope.depth++;
        return scope;
    }

    @Override public void close() {
        if (--depth == 0) borrowed = false;
    }

    /** null selects vanilla, including nested calls and non-standard storage. */
    public static <T> int[] tryEncode(BitStorage storage, Palette<T> from, Palette<T> to) {
        if ((storage.getClass() != SimpleBitStorage.class && storage.getClass() != ZeroBitStorage.class)
                || to.getClass() != HashMapPalette.class || to.getSize() != 0) return null;
        int size = storage.getSize();
        if (size != BLOCKS && size != BIOMES) return null;
        PaletteWorkspace w = LOCAL.get();
        if (w.depth != 1 || w.borrowed) return null;
        w.borrowed = true;
        int[] ids;
        if (size == BLOCKS) {
            if (w.blocks == null) w.blocks = new int[BLOCKS];
            ids = w.blocks;
        } else {
            if (w.biomes == null) w.biomes = new int[BIOMES];
            ids = w.biomes;
        }

        // Both exact classes populate every cell. Keep vanilla's first occurrence
        // order, including its one palette lookup per run of identical values.
        storage.unpack(ids);
        PaletteResize<T> noResize = PaletteResize.noResizeExpected();
        for (int i = 0; i < size;) {
            int old = ids[i];
            int mapped = to.idFor(from.valueFor(old), noResize);
            do {
                ids[i++] = mapped;
            } while (i < size && ids[i] == old);
        }
        return ids;
    }

    public static <T> void verify(int[] actual, Palette<T> palette, int[] original, Palette<T> reference) {
        if (!Arrays.equals(actual, original) || palette.getSize() != reference.getSize()) {
            throw new AssertionError("JRT pack indices or size");
        }
        for (int i = 0; i < palette.getSize(); ++i) {
            if (palette.valueFor(i) != reference.valueFor(i)) throw new AssertionError("JRT pack order");
        }
        (actual.length == BLOCKS ? large : small).increment();
    }

    public static void reportVerification() {
        if (VERIFY) LoggerFactory.getLogger("Java Runtime Companion").info(
                "JRT pack verified · blocks={} biomes={}", large.sum(), small.sum());
    }
}
