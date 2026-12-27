package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.catalog.ReleaseCheck;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.testmod.ExampleMod;
import org.fogofwarlabs.sc4j.testmod.NotAMod;
import org.fogofwarlabs.sc4j.translate.Translator;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Tests the isolation of the mod class loader: the platform and every mod API package come only from the runtime, mod classes from the jar
 * first.
 */
final class ModClassLoaderTest {
    private static final @NotNull String MANIFEST = "{}";
    private static final @NotNull String INJECTED_CLASS_NAME = "InjectedType";
    private static final @NotNull List<@NotNull String> MOD_API_PACKAGES = List.of(
            "org.fogofwarlabs.sc4j.base.",
            "org.fogofwarlabs.sc4j.beaconlink.",
            "org.fogofwarlabs.sc4j.catalog.",
            "org.fogofwarlabs.sc4j.engine.",
            "org.fogofwarlabs.sc4j.install.",
            "org.fogofwarlabs.sc4j.manifest.",
            "org.fogofwarlabs.sc4j.net.",
            "org.fogofwarlabs.sc4j.runtime.",
            "org.fogofwarlabs.sc4j.translate."
    );
    /**
     * One class of each mod API package; the test jar ships its own copy of each.
     */
    private static final @NotNull List<@NotNull Class<?>> MOD_API_CLASSES = List.of(
            Exceptions.class,
            BeaconLink.class,
            ReleaseCheck.class,
            Mod.class,
            InstallLayout.class,
            ModManifest.class,
            GameNetwork.class,
            Translator.class
    );

    private static @NotNull String toEntryName(@NotNull String className) {
        return className.replace('.', '/') + ".class";
    }

    private static @NotNull ModClassLoader createLoader(@NotNull Path directory, @NotNull Map<String, byte[]> entries) throws IOException {
        Path jar = directory.resolve("example.jar");

        TestJarUtils.write(jar, entries);

        return new ModClassLoader("example", jar.toUri().toURL(), ModClassLoaderTest.class.getClassLoader());
    }


    @Test
    void protected_packages_should_be_the_platform_and_the_mod_api_packages() {
        Assertions.assertEquals(MOD_API_PACKAGES, ModClassLoader.readModApiPackages());
        Assertions.assertTrue(ModClassLoader.PROTECTED_PACKAGES.containsAll(MOD_API_PACKAGES));
        Assertions.assertTrue(ModClassLoader.isProtected("java.lang.String"));
        Assertions.assertTrue(ModClassLoader.isProtected("org.fogofwarlabs.sc4j.translate.service.TranslationService"));
        Assertions.assertFalse(ModClassLoader.isProtected("org.fogofwarlabs.sc4j.example.ExampleMod"));
        Assertions.assertFalse(ModClassLoader.isProtected("org.example.ExampleMod"));
    }

    @Test
    void a_mod_jar_cannot_shadow_a_class_of_the_mod_api(@TempDir @NotNull Path directory) throws IOException, ClassNotFoundException {
        Map<String, byte[]> entries = TestJarUtils.createEntries(MANIFEST, ExampleMod.class);
        byte[] foreignClass = TestJarUtils.readClass(NotAMod.class);

        for (Class<?> type : MOD_API_CLASSES) {
            entries.put(TestJarUtils.getEntryName(type), foreignClass);
        }

        try (ModClassLoader loader = createLoader(directory, entries)) {
            for (Class<?> type : MOD_API_CLASSES) {
                String entryName = TestJarUtils.getEntryName(type);

                Assertions.assertSame(type, Class.forName(type.getName(), false, loader), type.getName());
                Assertions.assertEquals(ModClassLoaderTest.class.getClassLoader().getResource(entryName), loader.getResource(entryName), entryName);
            }
        }
    }

    @Test
    void a_mod_jar_cannot_add_a_class_to_a_mod_api_package(@TempDir @NotNull Path directory) throws IOException {
        Map<String, byte[]> entries = TestJarUtils.createEntries(MANIFEST, ExampleMod.class);
        byte[] foreignClass = TestJarUtils.readClass(NotAMod.class);

        for (String prefix : MOD_API_PACKAGES) {
            entries.put(toEntryName(prefix + INJECTED_CLASS_NAME), foreignClass);
        }

        try (ModClassLoader loader = createLoader(directory, entries)) {
            for (String prefix : MOD_API_PACKAGES) {
                String injected = prefix + INJECTED_CLASS_NAME;

                Assertions.assertThrows(ClassNotFoundException.class, () -> Class.forName(injected, false, loader), injected);
                Assertions.assertNull(loader.getResource(toEntryName(injected)), injected);
            }
        }
    }

    @Test
    void mod_classes_come_from_the_jar_before_the_parent(@TempDir @NotNull Path directory) throws IOException, ClassNotFoundException {
        try (ModClassLoader loader = createLoader(directory, TestJarUtils.createEntries(MANIFEST, ExampleMod.class))) {
            Class<?> loaded = Class.forName(ExampleMod.class.getName(), false, loader);
            Class<?> parentOnly = Class.forName(Assertions.class.getName(), false, loader);

            Assertions.assertSame(loader, loaded.getClassLoader());
            Assertions.assertNotSame(ExampleMod.class, loaded);
            Assertions.assertTrue(Mod.class.isAssignableFrom(loaded));
            Assertions.assertSame(Assertions.class, parentOnly);
            Assertions.assertNotNull(loader.getResource(TestJarUtils.MANIFEST_ENTRY));
        }
    }
}
