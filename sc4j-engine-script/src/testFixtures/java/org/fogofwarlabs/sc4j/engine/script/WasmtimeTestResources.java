package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Provides the wasmtime library of this platform and the script runtime of the tests. The library is read from {@code <folder>/lib}; the
 * system property {@value #WASMTIME_FOLDER_PROPERTY} names the folder. The Gradle plugin {@code org.fogofwarlabs.sc4j.wasmtime-test} sets the
 * property for the test tasks. Tests that need the library ({@link RequiresWasmtime}) fail if the property is empty or not set.
 * The shared runtime and the work service ({@link #getWork()}) are open until the test JVM ends.
 */
public final class WasmtimeTestResources {
    /**
     * The system property that names the folder of an extracted wasmtime C API release archive.
     */
    public static final @NotNull String WASMTIME_FOLDER_PROPERTY = "sc4j.wasmtime.dir";

    private static final @NotNull String LIBRARY_FOLDER = "lib";
    private static final @NotNull String LIBRARY_NAME = "wasmtime";

    private static final @NotNull WorkService WORK = WorkService.create(WorkSettings.createDefault());

    private static @Nullable ScriptRuntime runtime;

    /**
     * @return the root scope of the work service of the tests
     */
    public static @NotNull WorkScope getWork() {
        return WORK.getRoot();
    }

    /**
     * Returns the file of the full wasmtime library, and fails the calling test if the wasmtime folder is not set or contains no library of this
     * platform.
     *
     * @return the file of the library
     */
    public static @NotNull Path requireLibraryFile() {
        String folder = System.getProperty(WASMTIME_FOLDER_PROPERTY, "");

        Assertions.assertFalse(folder.isBlank(), "Set the Gradle property sc4j.wasmtime.dir to the folder of the wasmtime C API release archive");

        Path file = Path.of(folder).resolve(LIBRARY_FOLDER).resolve(System.mapLibraryName(LIBRARY_NAME));

        Assertions.assertTrue(Files.isRegularFile(file), "The wasmtime folder does not contain " + file);

        return file;
    }

    /**
     * Returns the script runtime that the tests share, and fails the calling test if the wasmtime folder is not set or contains no library of
     * this platform.
     *
     * @return the opened runtime
     * @throws IOException if the library cannot load the QuickJS build
     */
    public static synchronized @NotNull ScriptRuntime requireScriptRuntime() throws IOException {
        if (runtime == null) {
            runtime = openScriptRuntime();
        }

        return runtime;
    }

    /**
     * Opens a separate script runtime, and fails the calling test if the wasmtime folder is not set or contains no library of this platform.
     *
     * @return the opened runtime, which the caller closes
     * @throws IOException if the library cannot load the QuickJS build
     */
    public static @NotNull ScriptRuntime openScriptRuntime() throws IOException {
        return ScriptRuntime.open(requireLibraryFile().getParent(), WORK.getRoot());
    }

    private WasmtimeTestResources() {
    }
}
