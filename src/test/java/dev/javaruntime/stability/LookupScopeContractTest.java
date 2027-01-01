package dev.javaruntime.stability;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Test-only contract for a possible later ETF experiment. The Patrix JFR did not
 * establish a lookup hotspot, so no cache, hook or hit counter ships in the mod.
 */
class LookupScopeContractTest {
    private static final class Scope {
        final IdentityHashMap<ResourceManager, HashMap<Identifier, Optional<Resource>>> maps = new IdentityHashMap<>();
        int size;
        Optional<Resource> get(ResourceManager manager, Identifier id) {
            var map = maps.get(manager);
            var result = map == null ? null : map.get(id);
            if (result != null) return result;
            result = manager.getResource(id);
            if (size < 256) {
                maps.computeIfAbsent(manager, ignored -> new HashMap<>()).put(id, result);
                size++;
            }
            return result;
        }

        static void run(Consumer<Scope> call) {
            var scope = new Scope();
            try {
                call.accept(scope);
            } finally {
                scope.maps.clear();
                scope.size = 0;
            }
        }
    }

    private static ResourceManager manager(AtomicInteger calls, Optional<Resource> response) {
        return (ResourceManager) Proxy.newProxyInstance(ResourceManager.class.getClassLoader(),
                new Class<?>[]{ResourceManager.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("getResource")) throw new AssertionError(method.getName());
                    calls.incrementAndGet();
                    return response;
                });
    }

    private static Identifier id(int index) {
        return Identifier.fromNamespaceAndPath("test", "item_" + index);
    }

    @Test void isolatesByManagerIdentityAndByInvocationWithoutOpeningStreams() {
        var opens = new AtomicInteger();
        var resource = new Resource(null, () -> {
            opens.incrementAndGet();
            return new ByteArrayInputStream(new byte[0]);
        });
        var hits = new AtomicInteger();
        var absent = new AtomicInteger();
        var a = manager(hits, Optional.of(resource));
        var b = manager(absent, Optional.empty());
        Scope.run(outer -> {
            assertSame(resource, outer.get(a, id(1)).orElseThrow());
            assertTrue(outer.get(b, id(1)).isEmpty());
            Scope.run(inner -> assertSame(resource, inner.get(a, id(1)).orElseThrow()));
            assertSame(resource, outer.get(a, id(1)).orElseThrow());
            assertTrue(outer.get(b, id(1)).isEmpty());
        });
        assertEquals(2, hits.get());
        assertEquals(1, absent.get());
        assertEquals(0, opens.get());
    }

    @Test void globalBoundIncludesNegativeResultsAndBypassesExcessKeys() {
        var calls = new AtomicInteger();
        var manager = manager(calls, Optional.empty());
        Scope.run(scope -> {
            for (int i = 0; i < 258; i++) scope.get(manager, id(i));
            scope.get(manager, id(255));
            scope.get(manager, id(256));
            assertEquals(256, scope.size);
            assertEquals(259, calls.get());
        });
    }

    @Test void exceptionDoesNotRetainManagersOrEntries() {
        var calls = new AtomicInteger();
        var manager = manager(calls, Optional.empty());
        Scope[] captured = new Scope[1];
        var failure = new IllegalStateException("test");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> Scope.run(scope -> {
            captured[0] = scope;
            scope.get(manager, id(2));
            throw failure;
        })));
        assertTrue(captured[0].maps.isEmpty());
        assertEquals(0, captured[0].size);
        Scope.run(next -> next.get(manager, id(2)));
        assertEquals(2, calls.get());
    }
}
