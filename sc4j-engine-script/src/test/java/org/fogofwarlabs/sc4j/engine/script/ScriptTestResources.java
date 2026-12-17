package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeLibrary;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Locates the test resources of the script host: the QuickJS build of the module and the full wasmtime library of this platform, which the
 * repository does not hold. The library is read from {@code <folder>/lib}, the folder named by the system property
 * {@value #WASMTIME_FOLDER_PROPERTY}; the tests that need it ({@link RequiresWasmtime}) fail when it is not set. The script runtime of the
 * tests compiles the module with that library once and stays open until the test JVM ends, as does the work service of the machines'
 * threads.
 */
final class ScriptTestResources {
    /**
     * The system property that names the folder of an extracted wasmtime C API release archive.
     */
    static final @NotNull String WASMTIME_FOLDER_PROPERTY = "sc4j.wasmtime.dir";

    /**
     * The resource name of the QuickJS build.
     */
    static final @NotNull String QUICKJS_WASM = "quickjs.wasm";

    private static final @NotNull WorkService WORK = WorkService.create(WorkSettings.createDefault());

    private static @Nullable WasmtimeLibrary library;
    private static @Nullable ScriptRuntime runtime;

    /**
     * Returns the full wasmtime library, failing the calling test when the wasmtime folder is not set or holds no library of this platform.
     *
     * @return the loaded library
     */
    static synchronized @NotNull WasmtimeLibrary requireWasmtimeLibrary() {
        if (library != null) {
            return library;
        }

        String folder = System.getProperty(WASMTIME_FOLDER_PROPERTY, "");

        Assertions.assertFalse(folder.isBlank(), "Set the Gradle property sc4j.wasmtime.dir to the folder of the wasmtime C API release archive");

        Path file = Path.of(folder).resolve("lib").resolve(System.mapLibraryName("wasmtime"));

        Assertions.assertTrue(Files.isRegularFile(file), "The wasmtime folder holds no " + file);

        library = WasmtimeLibrary.load(file);

        return library;
    }

    /**
     * Returns the script runtime on the full wasmtime library, failing the calling test when the wasmtime folder is not set or holds no
     * library of this platform.
     *
     * @return the opened runtime
     * @throws IOException if the library cannot load the QuickJS build
     */
    static synchronized @NotNull ScriptRuntime requireScriptRuntime() throws IOException {
        if (runtime != null) {
            return runtime;
        }

        runtime = openScriptRuntime();

        return runtime;
    }

    /**
     * Opens a script runtime of its own on the full wasmtime library, failing the calling test when the wasmtime folder is not set or holds
     * no library of this platform.
     *
     * @return the opened runtime, which the caller closes
     * @throws IOException if the library cannot load the QuickJS build
     */
    static @NotNull ScriptRuntime openScriptRuntime() throws IOException {
        requireWasmtimeLibrary();

        return ScriptRuntime.open(Path.of(System.getProperty(WASMTIME_FOLDER_PROPERTY)).resolve("lib"), WORK.getRoot());
    }

    /**
     * Reads the QuickJS build of the module.
     *
     * @return the bytes of the module
     * @throws IOException if the resource is missing
     */
    static byte @NotNull [] readQuickJsWasm() throws IOException {
        try (InputStream input = ScriptTestResources.class.getResourceAsStream(QUICKJS_WASM)) {
            if (input == null) {
                throw Exceptions.newIOException("The resource {0} is missing", QUICKJS_WASM);
            }

            return input.readAllBytes();
        }
    }

    /**
     * Reads a script of this package.
     *
     * @param name the file name of the script
     * @return the script
     * @throws IOException if the script is missing
     */
    static @NotNull String readScript(@NotNull String name) throws IOException {
        try (InputStream input = ScriptTestResources.class.getResourceAsStream(name)) {
            if (input == null) {
                throw Exceptions.newIOException("The script {0} is missing", name);
            }

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private ScriptTestResources() {
    }
}
