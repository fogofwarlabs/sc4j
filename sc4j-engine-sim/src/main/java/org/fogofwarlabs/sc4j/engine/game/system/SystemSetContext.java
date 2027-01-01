package org.fogofwarlabs.sc4j.engine.game.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the event listener factories of a new game every system of the game, defaults included.
 */
final class SystemSetContext implements SystemContext {
    private final @NotNull GameSetup setup;
    private final @Nullable MapModel map;

    private final @NotNull SystemSet systems;

    /**
     * Creates a {@link SystemSetContext} instance.
     *
     * @param setup   the setup of the game
     * @param map     the map of the game, or {@code null} for none
     * @param systems the systems of the game
     */
    SystemSetContext(@NotNull GameSetup setup, @Nullable MapModel map, @NotNull SystemSet systems) {
        this.setup = setup;
        this.map   = map;

        this.systems = systems;
    }

    /**
     * @return the setup of the new game
     */
    @Override
    public @NotNull GameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the map of the new game, or {@code null} if the game definition has no maps
     */
    @Override
    public @Nullable MapModel findMap() {
        return this.map;
    }


    /**
     * Returns the system of a key.
     *
     * @param <S> the system type
     * @param key the key
     * @return the system
     * @throws IllegalStateException if the key is not registered and has no default
     */
    @Override
    public <S extends GameSystem> @NotNull S require(@NotNull SystemKey<S> key) {
        S system = this.systems.find(key);

        if (system == null) {
            throw Exceptions.newIllegalStateException("The system {0} is not registered.", key);
        }

        return system;
    }
}
