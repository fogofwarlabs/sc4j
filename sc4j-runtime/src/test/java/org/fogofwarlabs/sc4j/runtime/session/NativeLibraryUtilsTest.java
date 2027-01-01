package org.fogofwarlabs.sc4j.runtime.session;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

/**
 * Tests the native library setup of a run: the properties of every backend from the runtime's {@code lib/natives}, properties that are
 * already set, a run without native library folder and a library list that names a missing library.
 */
final class NativeLibraryUtilsTest {
    private static final @NotNull String LIBRARY = "backend.dll";
    private static final @NotNull String LIBRARY_LIST = "libraries.list";
    private static final @NotNull String PRESET_CACHE = "preset-cache";

    /**
     * The backends' properties.
     */
    private static final @NotNull String LWJGL_LIBRARY_PATH = "org.lwjgl.librarypath";
    private static final @NotNull String LWJGL_EXTRACT_PATH = "org.lwjgl.system.SharedLibraryExtractPath";
    private static final @NotNull String JAVACPP_CACHE_DIRECTORY = "org.bytedeco.javacpp.cachedir";
    private static final @NotNull String JAVACPP_LINK_PATH = "org.bytedeco.javacpp.platform.linkpath";
    private static final @NotNull String JAVACPP_PRELOAD_PATH = "org.bytedeco.javacpp.platform.preloadpath";
    private static final @NotNull String JAVACPP_PATHS_FIRST = "org.bytedeco.javacpp.pathsFirst";
    private static final @NotNull String JAVACPP_CACHE_LIBRARIES = "org.bytedeco.javacpp.cacheLibraries";
    private static final @NotNull String LLAMA_LIBRARY_PATH = "org.fogofwarlabs.llama.librarypath";
    private static final @NotNull String WASMTIME_LIBRARY_PATH = "org.fogofwarlabs.sc4j.wasmtime.librarypath";

    private static @NotNull Path createNativeFolder(@NotNull Path parent, @NotNull String listed) throws IOException {
        Path folder = Files.createDirectories(parent);

        Files.writeString(folder.resolve(LIBRARY), "");
        Files.writeString(folder.resolve(LIBRARY_LIST), listed + "\n", StandardCharsets.UTF_8);

        return folder.toAbsolutePath().normalize();
    }

    @Test
    void configure_should_set_the_properties_of_every_backend_that_are_not_set_yet(@TempDir @NotNull Path runtime) throws IOException {
        Path folder = createNativeFolder(runtime.resolve("lib").resolve("natives"), LIBRARY);
        Properties properties = new Properties();

        properties.setProperty(JAVACPP_CACHE_DIRECTORY, PRESET_CACHE);

        Assertions.assertEquals(folder, NativeLibraryUtils.configure(properties, runtime));
        Assertions.assertEquals(folder.toString(), properties.getProperty(LWJGL_LIBRARY_PATH));
        Assertions.assertEquals(folder.toString(), properties.getProperty(JAVACPP_LINK_PATH));
        Assertions.assertEquals(folder.toString(), properties.getProperty(JAVACPP_PRELOAD_PATH));
        Assertions.assertEquals(folder.toString(), properties.getProperty(LLAMA_LIBRARY_PATH));
        Assertions.assertEquals(folder.toString(), properties.getProperty(WASMTIME_LIBRARY_PATH));
        Assertions.assertEquals(runtime.resolve(".cache").resolve("natives").toAbsolutePath().normalize().toString(),
                                properties.getProperty(LWJGL_EXTRACT_PATH));
        Assertions.assertEquals("true", properties.getProperty(JAVACPP_PATHS_FIRST));
        Assertions.assertEquals("false", properties.getProperty(JAVACPP_CACHE_LIBRARIES));
        Assertions.assertEquals(PRESET_CACHE, properties.getProperty(JAVACPP_CACHE_DIRECTORY), "a set property keeps its value");
    }

    @Test
    void create_options_should_name_the_set_properties_only() {
        Properties properties = new Properties();

        properties.setProperty(WASMTIME_LIBRARY_PATH, "scripts");
        properties.setProperty(LWJGL_LIBRARY_PATH, "natives");
        properties.setProperty("user.home", "elsewhere");

        Assertions.assertEquals(List.of("-D" + LWJGL_LIBRARY_PATH + "=natives", "-D" + WASMTIME_LIBRARY_PATH + "=scripts"),
                                NativeLibraryUtils.createOptions(properties));
    }

    @Test
    void configure_should_use_the_native_folder_that_the_lwjgl_property_names(@TempDir @NotNull Path runtime) throws IOException {
        Path folder = createNativeFolder(runtime.resolve("staged"), LIBRARY);
        Properties properties = new Properties();

        properties.setProperty(LWJGL_LIBRARY_PATH, folder.toString());

        Assertions.assertEquals(folder, NativeLibraryUtils.configure(properties, runtime));
        Assertions.assertEquals(folder.toString(), properties.getProperty(JAVACPP_LINK_PATH));
    }

    @Test
    void configure_should_set_nothing_without_a_native_folder(@TempDir @NotNull Path runtime) throws IOException {
        Properties properties = new Properties();

        Assertions.assertNull(NativeLibraryUtils.configure(properties, runtime));
        Assertions.assertTrue(properties.isEmpty());
    }

    @Test
    void configure_should_refuse_a_list_that_names_a_library_outside_the_folder(@TempDir @NotNull Path runtime) throws IOException {
        Path natives = runtime.resolve("lib").resolve("natives");

        createNativeFolder(natives, "missing.dll");

        Assertions.assertThrows(IOException.class, () -> NativeLibraryUtils.configure(new Properties(), runtime));

        createNativeFolder(natives, "../" + LIBRARY);

        Assertions.assertThrows(IOException.class, () -> NativeLibraryUtils.configure(new Properties(), runtime));
    }
}
