package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Sets up where the native backends of the engine load their libraries from before the first of them loads: LWJGL (window, OpenGL, OpenAL),
 * JavaCPP (the FFmpeg video decoder and CTranslate2), llama.cpp and wasmtime (the script host). The runtime folder of the install holds the
 * libraries in {@code lib/natives} with their list ({@value #LIBRARY_LIST}); the backends' caches go to {@code .cache} of the runtime folder.
 * A property that is already set, for example by the start script, keeps its value.
 */
final class NativeLibraryUtils {
    /**
     * The LWJGL property of the native library folder; when it is set, it names the folder for every backend.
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

    private static final @NotNull List<@NotNull String> PROPERTY_NAMES = List.of(LWJGL_LIBRARY_PATH, LWJGL_EXTRACT_PATH, JAVACPP_CACHE_DIRECTORY,
                                                                                 JAVACPP_LINK_PATH, JAVACPP_PRELOAD_PATH, JAVACPP_PATHS_FIRST,
                                                                                 JAVACPP_CACHE_LIBRARIES, LLAMA_LIBRARY_PATH, WASMTIME_LIBRARY_PATH);

    private static final @NotNull String LIBRARY_FOLDER = "lib";
    private static final @NotNull String NATIVE_FOLDER = "natives";
    /**
     * The file of the native library folder that lists its libraries, one file name per line.
     */
    private static final @NotNull String LIBRARY_LIST = "libraries.list";
    private static final @NotNull String CACHE_FOLDER = ".cache";
    private static final @NotNull String JAVACPP_CACHE_FOLDER = "javacpp";

    /**
     * Sets every native library property that is not set yet: the library paths of LWJGL, JavaCPP, llama.cpp and wasmtime to the native
     * library folder, the extraction and cache folders of LWJGL and JavaCPP to the runtime's {@code .cache}, and JavaCPP to load the libraries
     * of the folder first and copy none of them. Nothing is set when the native library folder does not exist.
     *
     * @param properties       the system properties to set, normally {@link System#getProperties()}
     * @param runtimeDirectory the runtime folder of the install, which holds {@code lib/natives} and {@code .cache}
     * @return the native library folder, or {@code null} if it does not exist
     * @throws IOException if the folder's library list cannot be read or names a library that is not in the folder
     */
    static @Nullable Path configure(@NotNull Properties properties, @NotNull Path runtimeDirectory) throws IOException {
        Path defaultFolder = runtimeDirectory.resolve(LIBRARY_FOLDER).resolve(NATIVE_FOLDER);
        Path folder = Path.of(properties.getProperty(LWJGL_LIBRARY_PATH, defaultFolder.toString())).toAbsolutePath().normalize();

        if (!Files.isDirectory(folder)) {
            return null;
        }

        checkLibraries(folder);

        Path cacheFolder = runtimeDirectory.resolve(CACHE_FOLDER).toAbsolutePath().normalize();
        String libraryPath = folder.toString();

        setDefault(properties, LWJGL_LIBRARY_PATH, libraryPath);
        setDefault(properties, LWJGL_EXTRACT_PATH, cacheFolder.resolve(NATIVE_FOLDER).toString());
        setDefault(properties, JAVACPP_CACHE_DIRECTORY, cacheFolder.resolve(JAVACPP_CACHE_FOLDER).toString());
        setDefault(properties, JAVACPP_LINK_PATH, libraryPath);
        setDefault(properties, JAVACPP_PRELOAD_PATH, libraryPath);
        setDefault(properties, JAVACPP_PATHS_FIRST, Boolean.TRUE.toString());
        setDefault(properties, JAVACPP_CACHE_LIBRARIES, Boolean.FALSE.toString());
        setDefault(properties, LLAMA_LIBRARY_PATH, libraryPath);
        setDefault(properties, WASMTIME_LIBRARY_PATH, libraryPath);

        return folder;
    }

    /**
     * Creates the JVM options that give another run the native libraries of this one.
     *
     * @param properties the system properties, normally {@link System#getProperties()}
     * @return a {@code -D} option for each native library property that is set
     */
    static @NotNull List<@NotNull String> createOptions(@NotNull Properties properties) {
        List<String> options = new ArrayList<>();

        for (String name : PROPERTY_NAMES) {
            String value = properties.getProperty(name);

            if (value != null) {
                options.add("-D" + name + "=" + value);
            }
        }

        return options;
    }

    private static void checkLibraries(@NotNull Path folder) throws IOException {
        Path list = folder.resolve(LIBRARY_LIST);

        if (!Files.isRegularFile(list)) {
            return;
        }

        List<String> libraries = Files.readAllLines(list, StandardCharsets.UTF_8);

        for (String library : libraries) {
            if (library.isBlank()) {
                continue;
            }

            Path libraryFile;

            try {
                libraryFile = folder.resolve(library).normalize();
            } catch (InvalidPathException exception) {
                throw Exceptions.newIOException(exception, "The native library list {0} names an invalid file: {1}", list, library);
            }

            if (!folder.equals(libraryFile.getParent()) || !Files.isRegularFile(libraryFile)) {
                throw Exceptions.newIOException("The native library {0} of the list {1} is not in its folder.", library, list);
            }
        }
    }

    private static void setDefault(@NotNull Properties properties, @NotNull String name, @NotNull String value) {
        if (properties.getProperty(name) == null) {
            properties.setProperty(name, value);
        }
    }


    private NativeLibraryUtils() {
    }
}
