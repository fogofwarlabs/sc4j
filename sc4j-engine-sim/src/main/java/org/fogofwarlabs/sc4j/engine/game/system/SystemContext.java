package org.fogofwarlabs.sc4j.engine.game.system;

import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives a system or hook factory of a new game its setup, its map and the systems the game created before, which the factory may pass to what
 * it creates.
 * <p>
 * Determinism contract: a factory calls nothing on the systems; they are not attached yet.
 */
public interface SystemContext {
    /**
     * @return the setup of the new game
     */
    @NotNull GameSetup getSetup();

    /**
     * @return the map of the new game, or {@code null} if the game definition has no maps
     */
    @Nullable MapModel findMap();

    /**
     * Returns a system the game created before: for a system factory one registered before its own key, for a hook factory any system.
     *
     * @param <S> the system type
     * @param key the key
     * @return the created system, not attached yet
     * @throws IllegalStateException if the system of the key is not created yet or not registered
     */
    <S extends GameSystem> @NotNull S require(@NotNull SystemKey<S> key);
}
