package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds what the run of a mod gives the formats of its game files when they are created ({@link GameFileFormatFactory#createFormat}): the run's
 * session identity, which the engine formats record and require, the definition of the mod's games with their content, and the provider of the
 * mod's resources, such as the installed data a format reads to build a game setup from a file of its own.
 */
public final class GameFileContext {
    private final @NotNull SessionIdentity identity;
    private final @NotNull GameDefinition gameDefinition;
    private final @Nullable ResourceProvider resourceProvider;

    /**
     * Creates a {@link GameFileContext} instance.
     *
     * @param identity         the identity of the running mod
     * @param gameDefinition   the definition of the mod's games
     * @param resourceProvider the provider of the mod's resources, or {@code null} if the mod registered none
     */
    public GameFileContext(@NotNull SessionIdentity identity, @NotNull GameDefinition gameDefinition, @Nullable ResourceProvider resourceProvider) {
        this.identity         = identity;
        this.gameDefinition   = gameDefinition;
        this.resourceProvider = resourceProvider;
    }

    /**
     * @return the identity of the running mod, which the engine formats record and require
     */
    public @NotNull SessionIdentity getIdentity() {
        return this.identity;
    }

    /**
     * @return the definition of the mod's games, with their content
     */
    public @NotNull GameDefinition getGameDefinition() {
        return this.gameDefinition;
    }

    /**
     * @return the provider of the mod's resources, or {@code null} if the mod registered none
     */
    public @Nullable ResourceProvider findResourceProvider() {
        return this.resourceProvider;
    }
}
