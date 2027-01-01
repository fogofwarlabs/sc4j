package org.fogofwarlabs.sc4j.engine.game.system;

import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives a system or event listener factory of a new game its setup, its map and the systems the game created before, which the factory may pass
 * to what it creates.
 * <p>
 * Determinism contract: a system factory calls nothing on the systems; they are not attached yet. An event listener factory
 * ({@link org.fogofwarlabs.sc4j.engine.event.EventListenerFactory}) gets them attached.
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
     * Returns a system the game created before: for a system factory one registered before its own key, for an event listener factory any system,
     * the default of a key without registration included ({@link SystemKey#hasDefault()}).
     *
     * @param <S> the system type
     * @param key the key
     * @return the created system, attached only for an event listener factory
     * @throws IllegalStateException if the system of the key is not created yet, or the key is not registered and has no default
     */
    <S extends GameSystem> @NotNull S require(@NotNull SystemKey<S> key);
}
