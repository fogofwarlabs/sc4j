package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.check.ModAccess;
import org.fogofwarlabs.sc4j.check.ModChecker;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ModJar;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.test.EverydayModScenario;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.testmod.BaseLibrary;
import org.fogofwarlabs.sc4j.testmod.ExampleMod;
import org.fogofwarlabs.sc4j.testmod.NotAMod;
import org.fogofwarlabs.sc4j.translate.Translator;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests where the mod class loader takes classes and resources from: the JDK and the engine packages open to mods only from the runtime,
 * everything else only from the mod jar and the mods it requires.
 */
final class ModClassLoaderTest {
    private static final @NotNull ClassLoader PARENT = ModClassLoaderTest.class.getClassLoader();
    private static final @NotNull String RESOURCE = "org/example/text.txt";

    /**
     * Engine classes in packages open to mods.
     */
    private static final @NotNull List<@NotNull Class<?>> ENGINE_CLASSES = List.of(Exceptions.class, Mod.class, ModManifest.class, GameNetwork.class,
                                                                                   Translator.class);

    private static @NotNull ModJar openJar(@NotNull Path directory, @NotNull String modId, @NotNull Map<String, byte[]> entries) throws IOException {
        Path jar = directory.resolve(modId + ".jar");

        TestJarUtils.write(jar, entries);

        return ModJar.open(jar);
    }

    private static @NotNull ModClassLoader createLoader(@NotNull String modId, @NotNull ModJar jar, @NotNull ModClassLoader @NotNull ... required) {
        return new ModClassLoader(modId, jar, ModAccess.read(), List.of(required), PARENT);
    }

    private static @NotNull Map<@NotNull String, byte @NotNull []> createEntries(@NotNull Class<?> @NotNull ... classes) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();

        for (Class<?> type : classes) {
            entries.put(TestJarUtils.getEntryName(type), TestJarUtils.readClass(type));
        }

        return entries;
    }

    private static byte @NotNull [] toBytes(@NotNull String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static @NotNull String readText(@NotNull URL resource) throws IOException {
        try (InputStream input = resource.openStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }


    @Test
    void an_engine_package_comes_only_from_the_runtime(@TempDir @NotNull Path directory) throws IOException, ClassNotFoundException {
        Map<String, byte[]> entries = createEntries();
        String injected = Mod.class.getPackageName() + ".InjectedType";
        String injectedEntry = injected.replace('.', '/') + ".class";

        entries.put(injectedEntry, TestJarUtils.readClass(NotAMod.class));

        for (Class<?> type : ENGINE_CLASSES) {
            entries.put(TestJarUtils.getEntryName(type), TestJarUtils.readClass(NotAMod.class));
        }

        try (ModJar jar = openJar(directory, "example", entries)) {
            ModClassLoader loader = createLoader("example", jar);

            for (Class<?> type : ENGINE_CLASSES) {
                String entryName = TestJarUtils.getEntryName(type);

                Assertions.assertSame(type, loader.loadClass(type.getName()), type.getName());
                Assertions.assertEquals(PARENT.getResource(entryName), loader.getResource(entryName), entryName);
            }

            Assertions.assertThrows(ClassNotFoundException.class, () -> loader.loadClass(injected));
            Assertions.assertNull(loader.getResource(injectedEntry));
            Assertions.assertFalse(loader.getResources(injectedEntry).hasMoreElements());
        }
    }

    @Test
    void closed_modules_and_libraries_of_the_runtime_do_not_exist_for_a_mod(@TempDir @NotNull Path directory) throws IOException {
        try (ModJar jar = openJar(directory, "example", createEntries(ExampleMod.class))) {
            ModClassLoader loader = createLoader("example", jar);

            for (Class<?> type : List.of(InstallLayout.class, ModChecker.class, Assertions.class)) {
                Assertions.assertThrows(ClassNotFoundException.class, () -> loader.loadClass(type.getName()), type.getName());
                Assertions.assertNull(loader.getResource(TestJarUtils.getEntryName(type)), type.getName());
            }
        }
    }

    @Test
    void a_mod_may_bring_its_own_copy_of_a_class_the_runtime_has(@TempDir @NotNull Path directory) throws IOException, ClassNotFoundException {
        try (ModJar jar = openJar(directory, "example", createEntries(ExampleMod.class))) {
            ModClassLoader loader = createLoader("example", jar);
            Class<?> loaded = loader.loadClass(ExampleMod.class.getName());

            Assertions.assertSame(loader, loaded.getClassLoader());
            Assertions.assertNotSame(ExampleMod.class, loaded);
            Assertions.assertSame(loaded, loader.loadClass(ExampleMod.class.getName()));
            Assertions.assertTrue(Mod.class.isAssignableFrom(loaded));
        }
    }

    @Test
    void classes_come_from_the_required_mods_first_and_resources_from_the_mod_first(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                             ClassNotFoundException {
        Map<String, byte[]> baseEntries = createEntries(BaseLibrary.class);
        Map<String, byte[]> modEntries = createEntries(BaseLibrary.class, NotAMod.class);

        baseEntries.put(RESOURCE, toBytes("base"));
        baseEntries.put("base.txt", toBytes("only base"));
        modEntries.put(RESOURCE, toBytes("mod"));

        try (ModJar baseJar = openJar(directory, "base", baseEntries); ModJar middleJar = openJar(directory, "middle", createEntries());
             ModJar modJar = openJar(directory, "example", modEntries)) {
            ModClassLoader base = createLoader("base", baseJar);
            ModClassLoader middle = createLoader("middle", middleJar, base);
            ModClassLoader loader = createLoader("example", modJar, middle);

            Assertions.assertSame(base, loader.loadClass(BaseLibrary.class.getName()).getClassLoader());
            Assertions.assertSame(loader, loader.loadClass(NotAMod.class.getName()).getClassLoader());
            Assertions.assertThrows(ClassNotFoundException.class, () -> base.loadClass(NotAMod.class.getName()));

            List<URL> resources = Collections.list(loader.getResources(RESOURCE));

            Assertions.assertEquals(2, resources.size());
            Assertions.assertEquals("mod", readText(resources.getFirst()));
            Assertions.assertEquals("base", readText(resources.getLast()));
            Assertions.assertEquals("mod", readText(loader.getResource(RESOURCE)));
            Assertions.assertEquals("only base", readText(loader.getResource("base.txt")));
        }
    }

    @Test
    void a_resource_may_have_any_name(@TempDir @NotNull Path directory) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        List<String> names = List.of("a b/c#d.txt", "100%/e?f.txt", "%41.txt", "\uc9c0\ub3c4.txt");

        for (String name : names) {
            entries.put(name, toBytes(name));
        }

        try (ModJar jar = openJar(directory, "example", entries)) {
            ModClassLoader loader = createLoader("example", jar);

            for (String name : names) {
                URL resource = loader.getResource(name);

                Assertions.assertEquals(name, readText(resource));
                Assertions.assertEquals(toBytes(name).length, resource.openConnection().getContentLengthLong());
            }

            Assertions.assertNull(loader.getResource("A.txt"));
        }
    }

    @Test
    void an_everyday_mod_should_run(@TempDir @NotNull Path directory) throws IOException, ReflectiveOperationException {
        try (ModJar jar = openJar(directory, "everyday", EverydayModScenario.createEntries(directory.resolve("everyday")))) {
            ModClassLoader loader = createLoader("everyday", jar);
            Thread thread = Thread.currentThread();
            ClassLoader previous = thread.getContextClassLoader();

            thread.setContextClassLoader(loader);

            try {
                Object result = Class.forName(EverydayModScenario.MAIN_CLASS, true, loader).getMethod("run").invoke(null);

                Assertions.assertEquals(EverydayModScenario.RESULT, result);
            } finally {
                thread.setContextClassLoader(previous);
            }
        }
    }
}
