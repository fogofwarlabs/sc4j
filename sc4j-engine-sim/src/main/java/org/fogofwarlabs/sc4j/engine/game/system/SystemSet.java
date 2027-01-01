package org.fogofwarlabs.sc4j.engine.game.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the systems of one game: the registered ones in registration order, and the defaults of keys without registration
 * ({@link SystemKey#hasDefault()}), each created when its key is looked up the first time. The count and the positions cover only the
 * registered systems.
 * <p>
 * A lookup by key is one array read by the key's lookup position, so a system may also look another one up in the tick.
 */
public final class SystemSet {
    private final @NotNull SystemKey<?> @NotNull [] keys;
    private final @NotNull GameSystem @NotNull [] systems;
    private @Nullable GameSystem @NotNull [] systemsByLookup;

    /**
     * The defaults created before the systems are attached, in creation order.
     */
    private final @NotNull List<@NotNull GameSystem> unattachedDefaults;

    private @Nullable Game game;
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

        this.unattachedDefaults = new ArrayList<>();

        this.game          = null;
        this.attachedCount = 0;

        for (int index = 0; index < keys.length; index++) {
            this.systemsByLookup[keys[index].getLookupPosition()] = systems[index];
        }
    }

    /**
     * @return the number of registered systems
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
     * @throws IllegalArgumentException if the key is not registered and has no default
     */
    public <S extends GameSystem> @NotNull S get(@NotNull SystemKey<S> key) {
        S system = this.find(key);

        if (system == null) {
            throw Exceptions.newIllegalArgumentException("The system {0} is not registered.", key);
        }

        return system;
    }

    /**
     * Finds the system of a key: the registered one, else the key's default, created and attached on the first call.
     *
     * @param <S> the system type
     * @param key the key
     * @return the system, or {@code null} if the key is not registered and has no default
     * @throws IllegalStateException if the default of the key keeps state or holds resources
     */
    public <S extends GameSystem> @Nullable S find(@NotNull SystemKey<S> key) {
        int position = key.getLookupPosition();
        S system = position < this.systemsByLookup.length ? key.getType().cast(this.systemsByLookup[position]) : null;

        return system != null ? system : this.addDefault(key);
    }

    /**
     * Checks whether {@link #find} has a system for a key, without creating a default.
     *
     * @param key the key
     * @return {@code true} if the key is registered or has a default, {@code false} otherwise
     */
    public boolean contains(@NotNull SystemKey<?> key) {
        int position = key.getLookupPosition();

        return key.hasDefault() || position < this.systemsByLookup.length && this.systemsByLookup[position] != null;
    }

    /**
     * @return {@code true} if {@link #attach} ran, {@code false} otherwise
     */
    public boolean isAttached() {
        return this.game != null;
    }

    /**
     * @return the number of systems in registration order whose attach was called, a system whose attach failed included
     */
    public int getAttachedCount() {
        return this.attachedCount;
    }


    /**
     * Creates the context of the event listener factories of the game: its setup, its map and every system of this set, defaults included.
     *
     * @param setup the setup of the game
     * @param map   the map of the game, or {@code null} for none
     * @return the created context
     */
    public @NotNull SystemContext createContext(@NotNull GameSetup setup, @Nullable MapModel map) {
        return new SystemSetContext(setup, map, this);
    }

    /**
     * Attaches every system to its game: the defaults looked up so far, then the registered systems in registration order. A failure of a
     * system's attach ends the attach; the registered systems attached up to it, the failed one included, are counted
     * ({@link #getAttachedCount()}).
     *
     * @param game the game the systems belong to
     * @throws IllegalStateException if the systems are already attached
     */
    public void attach(@NotNull Game game) {
        if (this.game != null) {
            throw Exceptions.newIllegalStateException("The systems are already attached.");
        }

        this.game = game;

        for (GameSystem system : this.unattachedDefaults) {
            system.attach(game);
        }

        this.unattachedDefaults.clear();

        for (GameSystem system : this.systems) {
            this.attachedCount++;
            system.attach(game);
        }
    }

    /**
     * Creates the default of a key and attaches it, at once or with the other systems if they are not attached yet.
     *
     * @return the created default, or {@code null} if the key has none
     */
    private <S extends GameSystem> @Nullable S addDefault(@NotNull SystemKey<S> key) {
        S system = key.createDefault();

        if (system == null) {
            return null;
        }

        if (system instanceof StateHashContributor || system instanceof SnapshotContributor || system instanceof AutoCloseable) {
            throw Exceptions.newIllegalStateException("The default of the system {0} keeps state or holds resources: {1}",
                                                      key, system.getClass().getName());
        }

        int position = key.getLookupPosition();

        if (position >= this.systemsByLookup.length) {
            this.systemsByLookup = Arrays.copyOf(this.systemsByLookup, position + 1);
        }

        this.systemsByLookup[position] = system;

        if (this.game != null) {
            system.attach(this.game);
        } else {
            this.unattachedDefaults.add(system);
        }

        return system;
    }
}
