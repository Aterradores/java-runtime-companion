package dev.javaruntime.stability;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.concurrent.atomic.LongAdder;
import org.slf4j.LoggerFactory;

/** Pure local substitutions. No models, resources or block states survive a call. */
public final class EntityPackPaths {
    private static final String VANILLA = "minecraft:";
    private static final Class<?> VALUES = new HashMap<>().values().getClass();
    private static final boolean VERIFY = Boolean.getBoolean("jrt.verify_entity_paths");
    private static final LongAdder names = new LongAdder(), empty = new LongAdder(), visited = new LongAdder();

    private EntityPackPaths() {}

    // BlocksProperty calls replaceFirst with an unanchored literal. In particular,
    // a namespace ending in "minecraft" must still remove only the first occurrence.
    public static String blockName(String input) {
        int at = input.indexOf(VANILLA);
        if (at > 0) return input.replaceFirst(VANILLA, "");
        String value = at == 0 ? input.substring(VANILLA.length()) : input;
        if (VERIFY) {
            if (!value.equals(input.replaceFirst(VANILLA, ""))) throw new AssertionError("ETF block name");
            names.increment();
        }
        return value;
    }

    // Only values() immediately consumed by the enhanced for loop in renderLikeVanilla.
    // Keep the real view for non-empty maps, custom collections and all modded iterators.
    public static <T> Collection<T> children(Collection<T> view) {
        if (VERIFY) visited.increment();
        if (view.getClass() != VALUES || !view.isEmpty()) return view;
        if (VERIFY) {
            if (view.iterator().hasNext()) throw new AssertionError("EMF children");
            empty.increment();
        }
        return Collections.emptyList();
    }

    public static void reportVerification() {
        if (VERIFY) LoggerFactory.getLogger("Java Runtime Companion").info(
                "JRT Patrix verified · etf={} emfEmpty={} emfVisited={}", names.sum(), empty.sum(), visited.sum());
    }
}
