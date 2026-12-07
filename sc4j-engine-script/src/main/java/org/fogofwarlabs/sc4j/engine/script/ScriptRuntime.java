package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeEngine;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeLibrary;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeModule;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/**
 * Holds the script runtime of a process: the full wasmtime library, its engine and the compiled QuickJS build, from which it creates script
 * machines ({@link #createMachine}). The QuickJS build is the platform-neutral module {@value #MODULE_RESOURCE} of this package; a runtime
 * loads it from the artifact {@value #ARTIFACT_FILE_NAME} that the build precompiled for this platform from this module, or compiles it when
 * its folder holds no such artifact. The runtime-only library cannot run the script host ({@link WasmtimeEngine}). The debug build
 * {@value #DEBUG_MODULE_RESOURCE} of debuggable machines ({@link ScriptMachineSettings#isDebuggable()}) compiles at the first such machine.
 * <p>
 * Machines of one runtime share the compiled code; the runtime refuses to close while one of its machines is open.
 */
public final class ScriptRuntime implements AutoCloseable {
    /**
     * The system property that names the folder of the wasmtime library ({@link #open()}).
     */
    public static final @NotNull String LIBRARY_PATH_PROPERTY = "org.fogofwarlabs.sc4j.wasmtime.librarypath";
    /**
     * The file name of the precompiled QuickJS build beside the wasmtime library: the SHA-256 digest of the module it was compiled from, then
     * the serialized module.
     */
    public static final @NotNull String ARTIFACT_FILE_NAME = "quickjs.cwasm";
    /**
     * The resource name of the platform-neutral QuickJS build in this package.
     */
    public static final @NotNull String MODULE_RESOURCE = "quickjs.wasm";
    /**
     * The resource name of the platform-neutral debug build of QuickJS in this package.
     */
    public static final @NotNull String DEBUG_MODULE_RESOURCE = "quickjs-debug.wasm";

    private static final @NotNull String LIBRARY_NAME = "wasmtime";
    private static final @NotNull String DIGEST_ALGORITHM = "SHA-256";
    private static final int DIGEST_SIZE = 32;

    /**
     * Opens the runtime from the folder that the system property {@value #LIBRARY_PATH_PROPERTY} names.
     *
     * @return the created {@link ScriptRuntime} instance
     * @throws IOException if the property names no folder, or the folder holds no library or no build the library can run
     */
    public static @NotNull ScriptRuntime open() throws IOException {
        String folder = System.getProperty(LIBRARY_PATH_PROPERTY);

        if (folder == null || folder.isBlank()) {
            throw Exceptions.newIOException("The system property {0} names no wasmtime folder.", LIBRARY_PATH_PROPERTY);
        }

        return open(Path.of(folder));
    }

    /**
     * Opens the runtime from a folder that holds the full wasmtime library of this platform ({@code wasmtime.dll}, {@code libwasmtime.so} or
     * {@code libwasmtime.dylib}) and, optionally, the precompiled build {@value #ARTIFACT_FILE_NAME}. An artifact compiled from another module
     * is passed over and the module compiled instead.
     *
     * @param folder the folder
     * @return the created {@link ScriptRuntime} instance
     * @throws IOException if the folder holds no library, the library cannot be loaded or cannot run the script host, or the artifact does not
     *                     fit the library
     */
    public static @NotNull ScriptRuntime open(@NotNull Path folder) throws IOException {
        Path libraryFile = folder.resolve(System.mapLibraryName(LIBRARY_NAME));

        if (!Files.isRegularFile(libraryFile)) {
            throw Exceptions.newIOException("The folder {0} holds no wasmtime library {1}.", folder, libraryFile.getFileName());
        }

        WasmtimeLibrary library;

        try {
            library = WasmtimeLibrary.load(libraryFile);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The wasmtime library {0} cannot be loaded or lacks a function of the script host.",
                                            libraryFile);
        }

        byte[] module = readModule();
        byte[] artifact = readArtifact(folder.resolve(ARTIFACT_FILE_NAME), module);

        WasmtimeEngine engine;

        try {
            engine = new WasmtimeEngine(library);
        } catch (RuntimeException exception) {
            throw Exceptions.newIOException(exception, "The wasmtime library in {0} cannot run the script host.", folder);
        }

        try {
            WasmtimeModule compiled = artifact != null ? engine.loadModule(artifact) : engine.compileModule(module);

            return new ScriptRuntime(engine, compiled, artifact != null);
        } catch (RuntimeException exception) {
            engine.close();

            throw Exceptions.newIOException(exception, "The wasmtime library in {0} cannot load the QuickJS build.", folder);
        }
    }

    /**
     * Reads the platform-neutral QuickJS build.
     *
     * @return the bytes of the module
     * @throws IOException if the resource is missing
     */
    public static byte @NotNull [] readModule() throws IOException {
        return readResource(MODULE_RESOURCE);
    }

    /**
     * Reads the platform-neutral debug build of QuickJS.
     *
     * @return the bytes of the module
     * @throws IOException if the resource is missing
     */
    public static byte @NotNull [] readDebugModule() throws IOException {
        return readResource(DEBUG_MODULE_RESOURCE);
    }

    private static byte @NotNull [] readResource(@NotNull String name) throws IOException {
        try (InputStream input = ScriptRuntime.class.getResourceAsStream(name)) {
            if (input == null) {
                throw Exceptions.newIOException("The resource {0} is missing.", name);
            }

            return input.readAllBytes();
        }
    }

    /**
     * Reads the serialized module of an artifact that was compiled from a module.
     *
     * @param file   the artifact file
     * @param module the bytes of the module
     * @return the serialized module, or {@code null} if there is no artifact or it was compiled from another module
     * @throws IOException if the artifact cannot be read
     */
    private static byte @Nullable [] readArtifact(@NotNull Path file, byte @NotNull [] module) throws IOException {
        if (!Files.isRegularFile(file)) {
            return null;
        }

        byte[] artifact = Files.readAllBytes(file);
        byte[] digest;

        try {
            digest = MessageDigest.getInstance(DIGEST_ALGORITHM).digest(module);
        } catch (NoSuchAlgorithmException exception) {
            throw Exceptions.newIOException(exception, "The Java runtime lacks {0}.", DIGEST_ALGORITHM);
        }

        if (artifact.length <= DIGEST_SIZE || !Arrays.equals(artifact, 0, DIGEST_SIZE, digest, 0, DIGEST_SIZE)) {
            return null;
        }

        return Arrays.copyOfRange(artifact, DIGEST_SIZE, artifact.length);
    }


    private final @NotNull WasmtimeEngine engine;
    private final @NotNull WasmtimeModule module;
    private final boolean precompiled;
    private @Nullable WasmtimeModule debugModule;

    private int openMachineCount;
    private boolean closed;

    private ScriptRuntime(@NotNull WasmtimeEngine engine, @NotNull WasmtimeModule module, boolean precompiled) {
        this.engine      = engine;
        this.module      = module;
        this.precompiled = precompiled;
        this.debugModule = null;

        this.openMachineCount = 0;
        this.closed           = false;
    }

    /**
     * @return {@code true} if the runtime loaded the precompiled build, {@code false} if it compiled the module
     */
    public boolean isPrecompiled() {
        return this.precompiled;
    }

    @NotNull WasmtimeModule getModule() {
        return this.module;
    }

    /**
     * Returns the debug build, compiling it at the first call.
     *
     * @return the compiled debug build
     * @throws IllegalStateException if the resource is missing or does not compile
     */
    synchronized @NotNull WasmtimeModule getDebugModule() {
        WasmtimeModule compiled = this.debugModule;

        if (compiled == null) {
            try {
                compiled = this.engine.compileModule(readDebugModule());
            } catch (IOException | RuntimeException exception) {
                throw Exceptions.newIllegalStateException(exception, "The debug build of QuickJS cannot be loaded: {0}", exception.getMessage());
            }

            this.debugModule = compiled;
        }

        return compiled;
    }


    /**
     * Creates a script machine: a QuickJS runtime and context in its own store, which runs on a thread of its own.
     *
     * @param settings the settings of the machine
     * @return the created {@link ScriptMachine} instance
     * @throws IllegalStateException if the runtime is closed
     */
    public @NotNull ScriptMachine createMachine(@NotNull ScriptMachineSettings settings) {
        synchronized (this) {
            if (this.closed) {
                throw Exceptions.newIllegalStateException("The script runtime is closed");
            }

            this.openMachineCount++;
        }

        try {
            return new ScriptMachine(this, settings);
        } catch (RuntimeException | Error failure) {
            this.releaseMachine();

            throw failure;
        }
    }

    /**
     * Counts a machine of this runtime as closed.
     */
    synchronized void releaseMachine() {
        this.openMachineCount--;
    }

    /**
     * Frees the compiled code and the engine.
     *
     * @throws IllegalStateException if a machine of the runtime is open
     */
    @Override
    public synchronized void close() {
        if (this.closed) {
            return;
        }

        if (this.openMachineCount > 0) {
            throw Exceptions.newIllegalStateException("The script runtime has {0} open machines", this.openMachineCount);
        }

        this.closed = true;

        if (this.debugModule != null) {
            this.debugModule.close();
        }

        this.module.close();
        this.engine.close();
    }
}
