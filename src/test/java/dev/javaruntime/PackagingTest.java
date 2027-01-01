package dev.javaruntime;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PackagingTest {
    @Test
    void runtimeAndApiCarryTheMitLicense() throws IOException {
        try (var runtime = new JarFile(System.getProperty("jrt.jar"));
             var api = new JarFile(System.getProperty("jrt.apiJar"))) {
            assertTrue(text(runtime, "fabric.mod.json").contains("\"license\": \"MIT\""));
            String license = text(runtime, "LICENSE");
            assertTrue(license.startsWith("MIT License"));
            assertTrue(license.contains("Permission is hereby granted, free of charge"));
            assertEquals(license, text(api, "LICENSE"));
        }
    }

    @Test
    void dedicatedAndCommonClassesCannotResolveGameClient() throws IOException {
        try (var jar = new JarFile(System.getProperty("jrt.jar"))) {
            String metadata = text(jar, "fabric.mod.json");
            assertTrue(metadata.contains("\"java_runtime_companion\""));
            assertFalse(metadata.contains("preLaunch"));
            assertFalse(metadata.contains("${version}"));
            var mixins = text(jar, "java-runtime-companion.client.mixins.json");
            assertTrue(mixins.contains("JAVA_25"));
            assertTrue(mixins.contains("dev.javaruntime.stability.StabilityPlugin"));
            assertTrue(mixins.contains("BackgroundWorkerMixin"));
            assertTrue(mixins.contains("BackgroundParallelismMixin"));
            assertFalse(mixins.contains("ResourceManager"));
            assertFalse(mixins.contains("ETFTextureVariator"));
            assertTrue(mixins.contains("EtfBlockNameMixin"));
            assertTrue(mixins.contains("EmfChildrenMixin"));
            assertTrue(mixins.contains("PalettePackMixin"));
            for (String entry : new String[]{"JavaRuntimeCompanion", "client/RuntimeClient",
                    "server/RuntimeServer", "client/mixin/FrameBoundaryMixin"}) {
                assertNotNull(jar.getEntry("dev/javaruntime/" + entry + ".class"));
            }
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                assertFalse(name.contains("LookupScope") || name.contains("ETFMixin"), name);
                if (!name.endsWith(".class") || name.startsWith("dev/javaruntime/client/")) continue;
                String pool = text(jar, name);
                assertFalse(pool.contains("net/minecraft/client/"), name);
                assertFalse(pool.contains("net/fabricmc/fabric/api/client/"), name);
                assertFalse(pool.contains("dev/javaruntime/client/"), name);
            }
        }
    }

    @Test
    void compileOnlyApiHasNoGameOrLoaderLinks() throws IOException {
        try (var jar = new JarFile(System.getProperty("jrt.apiJar"))) {
            assertNull(jar.getEntry("fabric.mod.json"));
            assertNotNull(jar.getEntry("dev/javaruntime/api/RuntimeCompanionSpi.class"));
            assertNotNull(jar.getEntry("dev/javaruntime/api/RuntimePressureSnapshot.class"));
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                if (!name.endsWith(".class")) continue;
                assertTrue(name.startsWith("dev/javaruntime/api/"), name);
                String pool = text(jar, name);
                assertFalse(pool.contains("net/fabricmc/") || pool.contains("net/minecraft/"), name);
            }
        }
    }

    private static String text(JarFile jar, String name) throws IOException {
        try (var data = jar.getInputStream(jar.getJarEntry(name))) {
            return new String(data.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }
}
