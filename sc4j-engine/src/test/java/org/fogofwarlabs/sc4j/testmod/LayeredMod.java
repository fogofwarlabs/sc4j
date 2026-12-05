package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * A mod entry for the layered class loader tests that builds on a required mod: it writes which class loaders loaded itself and the required
 * mod's {@link BaseLibrary} into {@value #LAYERS_FILE} of its storage.
 */
public final class LayeredMod implements Mod {
    /**
     * The file of the storage that names the class loaders, one per line: this class's, then {@link BaseLibrary}'s.
     */
    public static final @NotNull String LAYERS_FILE = "layers.txt";

    /**
     * Creates a {@link LayeredMod} instance.
     */
    public LayeredMod() {
        // The test mod has no state.
    }

    /**
     * Opens and validates what the mod needs, such as external data and its version, and registers what the mod adds to the engine.
     *
     * @param context      the manifest, settings, files, logger, translator, locale and arguments of the run
     * @param registration receives the mod's registrations
     * @throws ModException if the layers file cannot be written
     */
    @Override
    public void load(@NotNull ModContext context, @NotNull ModRegistration registration) throws ModException {
        String layers = LayeredMod.class.getClassLoader().getName() + "\n" + BaseLibrary.describeLoader() + "\n";

        try {
            Files.writeString(context.getFiles().resolve(LAYERS_FILE), layers, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw ModException.create(exception, "The layers file cannot be written: {0}", exception.getMessage());
        }
    }

    /**
     * Releases what {@link #load} opened, in reverse order.
     */
    @Override
    public void close() {
        // The test mod opened nothing.
    }
}
