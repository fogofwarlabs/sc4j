package org.fogofwarlabs.sc4j.engine.game.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the systems of one game in registration order.
 * <p>
 * A lookup by key is one array read by the key's lookup position, so a system may also look another one up in the tick.
 */
public final class SystemSet {
    private final @NotNull SystemKey<?> @NotNull [] keys;
    private final @NotNull GameSystem @NotNull [] systems;
    private final @Nullable GameSystem @NotNull [] systemsByLookup;

    private boolean attached;
    private int attachedCount;

    /**
     * Creates a {@link SystemSet} instance of created, not yet attached systems.
     *
     * @param keys    the keys in registration order
     * @param systems the systems, one per key
     */
    SystemSet(@NotNull SystemKey<?> @NotNull [] keys, @NotNull GameSystem @NotNull [] systems) {
        int lookupLength = 0;

        for (SystemKey<?> key : keys) {
            lookupLength = Math.max(lookupLength, key.getLookupPosition() + 1);
        }

        this.keys            = keys;
        this.systems         = systems;
        this.systemsByLookup = new GameSystem[lookupLength];

        this.attached      = false;
        this.attachedCount = 0;

        for (int index = 0; index < keys.length; index++) {
            this.systemsByLookup[keys[index].getLookupPosition()] = systems[index];
        }
    }

    /**
     * @return the number of systems
     */
    public int getCount() {
        return this.systems.length;
    }

    /**
     * Returns the key of one system.
     *
     * @param index the position in registration order
     * @return the key
     */
    public @NotNull SystemKey<?> getKey(int index) {
        return this.keys[index];
    }

    /**
     * Returns one system.
     *
     * @param index the position in registration order
     * @return the system
     */
    public @NotNull GameSystem get(int index) {
        return this.systems[index];
    }

    /**
     * Returns the system of a key.
     *
     * @param <S> the system type
     * @param key the key
     * @return the system
     * @throws IllegalArgumentException if the key is not registered
     */
    public <S extends GameSystem> @NotNull S get(@NotNull SystemKey<S> key) {
        S system = this.find(key);

        if (system == null) {
            throw Exceptions.newIllegalArgumentException("The system {0} is not registered.", key);
        }

        return system;
    }

    /**
     * Finds the system of a key.
     *
     * @param <S> the system type
     * @param key the key
     * @return the system, or {@code null} if the key is not registered
     */
    public <S extends GameSystem> @Nullable S find(@NotNull SystemKey<S> key) {
        int position = key.getLookupPosition();

        return position < this.systemsByLookup.length ? key.getType().cast(this.systemsByLookup[position]) : null;
    }

    /**
     * @return {@code true} if {@link #attach} ran, {@code false} otherwise
     */
    public boolean isAttached() {
        return this.attached;
    }

    /**
     * @return the number of systems in registration order whose attach was called, a system whose attach failed included
     */
    public int getAttachedCount() {
        return this.attachedCount;
    }


    /**
     * Creates the context of the event listener factories of the game: its setup, its map and every system of this set.
     *
     * @param setup the setup of the game
     * @param map   the map of the game, or {@code null} for none
     * @return the created context
     */
    public @NotNull SystemContext createContext(@NotNull GameSetup setup, @Nullable MapModel map) {
        return new SystemCreationContext(setup, map, this.keys, this.systems, this.systems.length);
    }

    /**
     * Attaches every system to its game, in registration order. A failure of a system's attach ends the attach; the systems attached up to it,
     * the failed one included, are counted ({@link #getAttachedCount()}).
     *
     * @param game the game the systems belong to
     * @throws IllegalStateException if the systems are already attached
     */
    public void attach(@NotNull Game game) {
        if (this.attached) {
            throw Exceptions.newIllegalStateException("The systems are already attached.");
        }

        this.attached = true;

        for (GameSystem system : this.systems) {
            this.attachedCount++;
            system.attach(game);
        }
    }
}
