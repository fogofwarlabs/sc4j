package org.fogofwarlabs.sc4j.engine.script.precompiler;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptRuntime;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeEngine;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeLibrary;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeModule;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Precompiles the QuickJS build for one platform. The full library compiles the module with the configuration of {@link WasmtimeEngine} for a
 * target triple with the baseline CPU features of that target and writes the artifact that {@link ScriptRuntime} loads: the SHA-256 digest of
 * the module, then the serialized module.
 * <p>
 * Arguments: the full wasmtime library file, the target triple, the Wasm module file and the artifact file to write.
 */
public final class WasmtimePrecompiler {
    private static final int ARGUMENT_COUNT = 4;

    private static final @NotNull String DIGEST_ALGORITHM = "SHA-256";

    /**
     * Precompiles the module that the arguments name.
     *
     * @param arguments the full wasmtime library file, the target triple, the Wasm module file and the artifact file
     * @throws IllegalArgumentException if there are not four arguments or the library file does not exist
     * @throws IOException              if the module cannot be read or the artifact cannot be written
     * @throws NoSuchAlgorithmException if the JDK lacks SHA-256
     */
    public static void main(@NotNull String @NotNull [] arguments) throws IOException, NoSuchAlgorithmException {
        if (arguments.length != ARGUMENT_COUNT) {
            throw Exceptions.newIllegalArgumentException("Usage: WasmtimePrecompiler <full wasmtime library> <target triple> <module.wasm> <artifact>");
        }

        WasmtimeLibrary library = WasmtimeLibrary.load(Path.of(arguments[0]));
        String target = arguments[1];
        byte[] wasm = Files.readAllBytes(Path.of(arguments[2]));
        Path artifact = Path.of(arguments[3]);

        byte[] serialized;

        try (WasmtimeEngine engine = new WasmtimeEngine(library, target);
             WasmtimeModule module = engine.compileModule(wasm)) {
            serialized = module.serialize();
        }

        byte[] digest = MessageDigest.getInstance(DIGEST_ALGORITHM).digest(wasm);
        byte[] contents = new byte[digest.length + serialized.length];

        System.arraycopy(digest, 0, contents, 0, digest.length);
        System.arraycopy(serialized, 0, contents, digest.length, serialized.length);

        Files.createDirectories(artifact.toAbsolutePath().getParent());
        Files.write(artifact, contents);
    }

    private WasmtimePrecompiler() {
    }
}
