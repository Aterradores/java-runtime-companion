package dev.javaruntime.stability;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static dev.javaruntime.stability.EntityPackHooks.*;
import static dev.javaruntime.stability.StabilityConfig.Policy.*;
import static org.junit.jupiter.api.Assertions.*;

class EntityPackHooksTest {
    private static final Map<String,String> PACK = Map.of("continuity", "3.0.1+26.3",
            "entity_texture_features", "7.2.11", "entity_model_features", "3.3.17");

    @Test void exactVersionsAndTargetsAreRequired() {
        var cfg = new StabilityConfig(false, false);
        var both = select(cfg, PACK::get);
        assertEquals(new EntityPackHooks(true, true), both);
        for (String mod : PACK.keySet()) {
            assertEquals(NONE, select(cfg, id -> mod.equals(id) ? null : PACK.get(id)));
            assertEquals(NONE, select(cfg, id -> mod.equals(id) ? "new" : PACK.get(id)));
        }
        for (var policy : StabilityConfig.Policy.values()) {
            var plugin = new StabilityPlugin(policy, 0, both);
            boolean client = policy != DEDICATED && policy != INVALID;
            assertEquals(client, plugin.shouldApplyMixin(ETF, ETF_HOOK));
            assertEquals(client, plugin.shouldApplyMixin(EMF, EMF_HOOK));
            assertFalse(plugin.shouldApplyMixin(EMF, ETF_HOOK));
            assertFalse(plugin.shouldApplyMixin(ETF, EMF_HOOK));
        }
    }

    @Test void flagsAreIndependentAndStrict(@TempDir Path dir) throws IOException {
        Path p = dir.resolve("settings.json");
        for (boolean a : new boolean[]{false,true}) for (boolean b : new boolean[]{false,true}) {
            Files.writeString(p, "{\"etf_block_names\":"+a+",\"emf_empty_children\":"+b+"}");
            assertEquals(new EntityPackHooks(a,b), select(StabilityConfig.read(p), PACK::get));
        }
        Files.writeString(p, "{\"etf_block_names\":0}");
        assertThrows(IOException.class, () -> StabilityConfig.read(p));
        Files.writeString(p, "{\"emf_empty_children\":true,\"emf_empty_children\":false}");
        assertThrows(IOException.class, () -> StabilityConfig.read(p));
    }

    @Test void preservesEtfUnanchoredReplaceFirstEvenForOddModNames() {
        for (String value : List.of("minecraft:stone", "mine:stone", "myminecraft:ore", "minecraft:",
                "minecraft:minecraft:foo", "blocks/water", "a:subdir/oak", ""))
            assertEquals(value.replaceFirst("minecraft:", ""), EntityPackPaths.blockName(value));
    }

    @Test void emptyIteratorIsNeverReusedAfterAModelChange() {
        var children = new HashMap<String,Object>();
        var view = children.values();
        assertSame(Collections.emptyIterator(), EntityPackPaths.children(view).iterator());
        var child = new Object();
        children.put("head", child);
        assertSame(view, EntityPackPaths.children(view));
        assertSame(child, EntityPackPaths.children(view).iterator().next());
        children.clear();
        assertSame(Collections.emptyIterator(), EntityPackPaths.children(view).iterator());
        var custom = new LinkedHashMap<String,Object>().values();
        assertSame(custom, EntityPackPaths.children(custom));
    }
}
