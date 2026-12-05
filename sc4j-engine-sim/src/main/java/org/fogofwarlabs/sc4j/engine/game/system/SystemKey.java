package org.fogofwarlabs.sc4j.engine.game.system;

import org.jetbrains.annotations.NotNull;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Identifies one game system by the type the other systems use. The engine and the mods declare each key once, as a constant; keys compare
 * by identity.
 * <p>
 * Each key holds a lookup position unique in the JVM, given in creation order, by which the systems of a game find a system with one array
 * read; it never enters state, hash or snapshot.
 *
 * @param <S> the system type
 */
public final class SystemKey<S extends GameSystem> {
    /**
     * The lookup position of the next key.
     */
    private static final @NotNull AtomicInteger NEXT_LOOKUP_POSITION = new AtomicInteger();

    /**
     * Creates a {@link SystemKey} instance.
     *
     * @param <S>  the system type
     * @param name the system name, for diagnostics
     * @param type the system type
     * @return the created {@link SystemKey} instance
     */
    public static <S extends GameSystem> @NotNull SystemKey<S> of(@NotNull String name, @NotNull Class<S> type) {
        return new SystemKey<>(name, type);
    }

    private final @NotNull String name;
    private final @NotNull Class<S> type;

    private final int lookupPosition;

    private SystemKey(@NotNull String name, @NotNull Class<S> type) {
        this.name = name;
        this.type = type;

        this.lookupPosition = NEXT_LOOKUP_POSITION.getAndIncrement();
    }

    /**
     * @return the system name, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the system type
     */
    public @NotNull Class<S> getType() {
        return this.type;
    }

    /**
     * @return the lookup position of the key, unique in the JVM
     */
    int getLookupPosition() {
        return this.lookupPosition;
    }


    /**
     * @return the system name and type, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name + " (" + this.type.getSimpleName() + ")";
    }
}
