package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.check.ModAccess;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModArchive;
import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.testmod.ArgumentMod;
import org.fogofwarlabs.sc4j.testmod.BaseLibrary;
import org.fogofwarlabs.sc4j.testmod.ExampleMod;
import org.fogofwarlabs.sc4j.testmod.NotAMod;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the class loaders of a mod and the mods it requires, creating an entry and the failures for unusable classes.
 */
final class ModLoaderTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "%s", "name": {"en": "Example"}, "version": "1.0.0", "engine": "%s", "entry": "%s"}
                                                    """;

    private static @NotNull ModLoader createLoader() {
        return new ModLoader(ModLoaderTest.class.getClassLoader(), ModAccess.read());
    }

    private static @NotNull ModJar openJar(@NotNull Path directory, @NotNull String modId, @NotNull String entry,
                                           @NotNull Class<?> @NotNull ... classes) throws IOException {
        Path jar = directory.resolve(modId + ".jar");

        TestJarUtils.write(jar, TestJarUtils.createEntries(MANIFEST.formatted(modId, EngineVersion.CURRENT, entry), classes));

        return ModJar.open(jar);
    }

    private static void assertRejected(@NotNull Path directory, @NotNull String entry, @NotNull String reason) throws IOException, ManifestException {
        try (ModJar jar = openJar(directory, "example", entry, ExampleMod.class, NotAMod.class, ArgumentMod.class)) {
            ModArchive archive = ModManifestReader.read(jar);
            ModClassLoader classLoader = createLoader().createClassLoader(new ResolvedMod(jar, archive, List.of()));
            ModException exception = Assertions.assertThrows(ModException.class, () -> ModLoader.createEntry(Mod.class, entry, classLoader, archive.getPath()));

            Assertions.assertTrue(exception.getMessage().contains(reason), exception.getMessage());
        }
    }


    @Test
    void create_entry_should_create_the_class_from_the_mod_jar(@TempDir @NotNull Path directory) throws IOException, ManifestException, ModException {
        try (ModJar jar = openJar(directory, "example", ExampleMod.class.getName(), ExampleMod.class)) {
            ModArchive archive = ModManifestReader.read(jar);
            ModClassLoader classLoader = createLoader().createClassLoader(new ResolvedMod(jar, archive, List.of()));
            Mod mod = ModLoader.createEntry(Mod.class, archive.getManifest().getEntry(), classLoader, archive.getPath());

            Assertions.assertEquals(ExampleMod.class.getName(), mod.getClass().getName());
            Assertions.assertSame(classLoader, mod.getClass().getClassLoader());
        }
    }

    @Test
    void create_entry_should_reject_classes_that_are_not_usable_mods(@TempDir @NotNull Path directory) throws IOException, ManifestException {
        assertRejected(directory, NotAMod.class.getName(), "does not implement");
        assertRejected(directory, ArgumentMod.class.getName(), "no public constructor without arguments");
        assertRejected(directory, "org.fogofwarlabs.sc4j.testmod.MissingMod", "cannot be loaded");
        assertRejected(directory, Mod.class.getName(), "is not in the mod jar");
    }

    @Test
    void create_class_loader_should_load_a_mod_required_twice_once(@TempDir @NotNull Path directory) throws IOException, ManifestException,
                                                                                                            ClassNotFoundException {
        try (ModJar baseJar = openJar(directory, "base", "org.example.Base", BaseLibrary.class); ModJar leftJar = openJar(directory, "left", "org.example.Left");
             ModJar rightJar = openJar(directory, "right", "org.example.Right")) {
            ResolvedMod base = new ResolvedMod(baseJar, ModManifestReader.read(baseJar), List.of());
            ResolvedMod left = new ResolvedMod(leftJar, ModManifestReader.read(leftJar), List.of(base));
            ResolvedMod right = new ResolvedMod(rightJar, ModManifestReader.read(rightJar), List.of(base, left));
            ModClassLoader classLoader = createLoader().createClassLoader(right);

            Assertions.assertEquals(List.of(base, left), right.collectRequired());
            Assertions.assertEquals("mod:right", classLoader.getName());
            Assertions.assertEquals("mod:base", classLoader.loadClass(BaseLibrary.class.getName()).getClassLoader().getName());
        }
    }
}
