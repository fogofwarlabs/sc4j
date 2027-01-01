package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeLibrary;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Locates the test resources of the script host: the QuickJS build of the module, the scripts of this package and the full wasmtime library of
 * this platform ({@link WasmtimeTestResources}), loaded once.
 */
final class ScriptTestResources {
    /**
     * The resource name of the QuickJS build.
     */
    static final @NotNull String QUICKJS_WASM = "quickjs.wasm";

    private static @Nullable WasmtimeLibrary library;

    /**
     * Returns the full wasmtime library, failing the calling test when the wasmtime folder is not set or holds no library of this platform.
     *
     * @return the loaded library
     */
    static synchronized @NotNull WasmtimeLibrary requireWasmtimeLibrary() {
        if (library == null) {
            library = WasmtimeLibrary.load(WasmtimeTestResources.requireLibraryFile());
        }

        return library;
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
