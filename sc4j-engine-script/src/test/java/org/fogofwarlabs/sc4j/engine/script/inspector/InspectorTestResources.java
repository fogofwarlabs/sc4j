package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.script.ScriptRuntime;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assumptions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Locates the script runtime of the inspector tests: the full wasmtime library of this platform is read from {@code <folder>/lib}, the folder
 * named by the system property {@value #WASMTIME_FOLDER_PROPERTY}; tests that need it are skipped when it is not set. The runtime compiles the
 * module once and stays open until the test JVM ends, as does the work service of the machines and the inspectors ({@link #getWork()}).
 */
final class InspectorTestResources {
    /**
     * The system property that names the folder of an extracted wasmtime C API release archive.
     */
    static final @NotNull String WASMTIME_FOLDER_PROPERTY = "sc4j.wasmtime.dir";

    private static final @NotNull WorkService WORK = WorkService.create(WorkSettings.createDefault());

    private static @Nullable ScriptRuntime runtime;

    /**
     * @return the root scope of the work service of the inspector tests
     */
    static @NotNull WorkScope getWork() {
        return WORK.getRoot();
    }

    /**
     * Returns the script runtime on the full wasmtime library, skipping the calling test when the wasmtime folder is not set or holds no
     * library of this platform.
     *
     * @return the opened runtime
     * @throws IOException if the library cannot load the QuickJS build
     */
    static synchronized @NotNull ScriptRuntime requireScriptRuntime() throws IOException {
        if (runtime != null) {
            return runtime;
        }

        String folder = System.getProperty(WASMTIME_FOLDER_PROPERTY, "");

        Assumptions.assumeFalse(folder.isBlank(), "The system property " + WASMTIME_FOLDER_PROPERTY + " names no wasmtime folder");

        Path libraryFolder = Path.of(folder).resolve("lib");

        Assumptions.assumeTrue(Files.isRegularFile(libraryFolder.resolve(System.mapLibraryName("wasmtime"))),
                               "The wasmtime folder holds no library of this platform");

        runtime = ScriptRuntime.open(libraryFolder, WORK.getRoot());

        return runtime;
    }

    private InspectorTestResources() {
    }
}
