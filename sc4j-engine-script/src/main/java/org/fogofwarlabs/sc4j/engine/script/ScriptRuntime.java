package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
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
 * Holds the script runtime: the full wasmtime library, its engine and the compiled QuickJS build, from which it creates script machines
 * ({@link #createMachine}). The QuickJS build is a platform-neutral module of this package; a runtime loads it from the precompiled artifact
 * {@code quickjs.cwasm} that the build made for this platform from this module, or compiles it when its folder holds no such artifact. The
 * runtime-only wasmtime library cannot run the script host. The debug build of debuggable machines
 * ({@link ScriptMachineSettings#isDebuggable()}) compiles at the first such machine.
 * <p>
 * Opening a runtime loads the library and loads or compiles the build. A mod opens one in its {@code load} and closes it in its
 * {@code close}; a tool or a test does the same around its work. Machines of one runtime share the compiled code. A closed runtime creates no
 * machine; its open machines keep running, and the compiled code and the engine are freed when the last of them closes. A runtime is
 * thread-safe.
 */
public final class ScriptRuntime implements AutoCloseable {
    /**
     * The system property that names the folder of the wasmtime library ({@link #open(WorkScope)}).
     */
    private static final @NotNull String LIBRARY_PATH_PROPERTY = "org.fogofwarlabs.sc4j.wasmtime.librarypath";
    /**
     * The file name of the precompiled QuickJS build beside the wasmtime library: the SHA-256 digest of the module it was compiled from, then
     * the serialized module.
     */
    private static final @NotNull String ARTIFACT_FILE_NAME = "quickjs.cwasm";
    /**
     * The resource name of the platform-neutral QuickJS build in this package.
     */
    private static final @NotNull String MODULE_RESOURCE = "quickjs.wasm";
    /**
     * The resource name of the platform-neutral debug build of QuickJS in this package.
     */
    private static final @NotNull String DEBUG_MODULE_RESOURCE = "quickjs-debug.wasm";

    private static final @NotNull String LIBRARY_NAME = "wasmtime";
    private static final @NotNull String DIGEST_ALGORITHM = "SHA-256";
    private static final int DIGEST_SIZE = 32;

    /**
     * Opens the runtime from the folder that the system property {@code org.fogofwarlabs.sc4j.wasmtime.librarypath} names: {@code lib/natives}
     * of the runtime of an install, set by its start script, or the native folder that the mod plugin stages and sets for {@code run} and the
     * tests of a mod.
     *
     * @param work the work scope of the machines' threads, such as the mod run's scope
     * @return the created {@link ScriptRuntime} instance
     * @throws IOException if the property names no folder, or the folder holds no library or no build the library can run
     */
    @OpenToMods("Loads the engine's own library.")
    public static @NotNull ScriptRuntime open(@NotNull WorkScope work) throws IOException {
        String folder = System.getProperty(LIBRARY_PATH_PROPERTY);

        if (folder == null || folder.isBlank()) {
            throw Exceptions.newIOException("The system property {0} names no wasmtime folder.", LIBRARY_PATH_PROPERTY);
        }

        return open(Path.of(folder), work);
    }

    /**
     * Opens the runtime from a folder that holds the full wasmtime library of this platform ({@code wasmtime.dll}, {@code libwasmtime.so} or
     * {@code libwasmtime.dylib}) and, optionally, the precompiled build {@code quickjs.cwasm}. An artifact compiled from another module is
     * passed over and the module compiled instead.
     *
     * @param folder the folder
     * @param work   the work scope of the machines' threads, such as the mod run's scope
     * @return the created {@link ScriptRuntime} instance
     * @throws IOException if the folder holds no library, the library cannot be loaded or cannot run the script host, or the artifact does not
     *                     fit the library
     */
    @OpenToMods("Loads the engine's own library.")
    public static @NotNull ScriptRuntime open(@NotNull Path folder, @NotNull WorkScope work) throws IOException {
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

        byte[] module = readResource(MODULE_RESOURCE);
        byte[] artifact = readArtifact(folder.resolve(ARTIFACT_FILE_NAME), module);

        WasmtimeEngine engine;

        try {
            engine = new WasmtimeEngine(library);
        } catch (RuntimeException exception) {
            throw Exceptions.newIOException(exception, "The wasmtime library in {0} cannot run the script host.", folder);
        }

        try {
            WasmtimeModule compiled = artifact != null ? engine.loadModule(artifact) : engine.compileModule(module);

            return new ScriptRuntime(engine, compiled, artifact != null, work);
        } catch (RuntimeException exception) {
            engine.close();

            throw Exceptions.newIOException(exception, "The wasmtime library in {0} cannot load the QuickJS build.", folder);
        }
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
    private final @NotNull WorkScope work;

    private final @NotNull Object lock;
    private int openMachineCount;
    private boolean closed;

    private ScriptRuntime(@NotNull WasmtimeEngine engine, @NotNull WasmtimeModule module, boolean precompiled, @NotNull WorkScope work) {
        this.engine      = engine;
        this.module      = module;
        this.precompiled = precompiled;
        this.debugModule = null;
        this.work        = work;

        this.lock             = new Object();
        this.openMachineCount = 0;
        this.closed           = false;
    }

    /**
     * @return the work scope of the runtime, in which each machine's dedicated thread and the inspector's work run
     */
    public @NotNull WorkScope getWork() {
        return this.work;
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
    @NotNull WasmtimeModule getDebugModule() {
        synchronized (this.lock) {
            WasmtimeModule compiled = this.debugModule;

            if (compiled == null) {
                try {
                    compiled = this.engine.compileModule(readResource(DEBUG_MODULE_RESOURCE));
                } catch (IOException | RuntimeException exception) {
                    throw Exceptions.newIllegalStateException(exception, "The debug build of QuickJS cannot be loaded: {0}", exception.getMessage());
                }

                this.debugModule = compiled;
            }

            return compiled;
        }
    }


    /**
     * Creates a script machine: a QuickJS runtime and context in its own store, which runs on a thread of its own.
     * <p>
     * A machine is heavy: its thread has a stack of 304 MiB, which Windows commits at the start of the thread, and it keeps two stores, each
     * with a linear memory that grows with its script heap. Create one machine per game or per isolated mod, never one per unit or player.
     *
     * @param settings the settings of the machine
     * @return the created {@link ScriptMachine} instance
     * @throws IllegalStateException if the runtime is closed
     */
    public @NotNull ScriptMachine createMachine(@NotNull ScriptMachineSettings settings) {
        synchronized (this.lock) {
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
     * Counts a machine of this runtime as closed. The last machine of a closed runtime frees the compiled code and the engine.
     */
    void releaseMachine() {
        synchronized (this.lock) {
            this.openMachineCount--;

            if (this.closed && this.openMachineCount == 0) {
                this.freeEngine();
            }
        }
    }

    /**
     * Closes the runtime: it creates no machine afterwards. The compiled code and the engine are freed at once, or, while machines of the
     * runtime are open, when the last of them closes. Does nothing if the runtime is closed.
     */
    @Override
    public void close() {
        synchronized (this.lock) {
            if (this.closed) {
                return;
            }

            this.closed = true;

            if (this.openMachineCount == 0) {
                this.freeEngine();
            }
        }
    }

    /**
     * Frees the compiled code and the engine. The caller holds the lock.
     */
    private void freeEngine() {
        if (this.debugModule != null) {
            this.debugModule.close();
        }

        this.module.close();
        this.engine.close();
    }
}
