package org.fogofwarlabs.sc4j.engine.game.system;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Identifies one game system by the type the other systems use. The engine and the mods declare each key once, as a constant; keys compare
 * by identity.
 * <p>
 * A key may hold a default ({@link #of(String, Class, Supplier)}): the system a game uses when its definition registers none under the key. The
 * game creates and attaches it when it is asked for the key the first time, also during a tick, so a default keeps no state, declares no
 * columns, registers no state part and no event listener, and holds no resources.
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
        return new SystemKey<>(name, type, null);
    }

    /**
     * Creates a {@link SystemKey} instance with a default.
     *
     * @param <S>           the system type
     * @param name          the system name, for diagnostics
     * @param type          the system type
     * @param defaultSystem creates the default of one game
     * @return the created {@link SystemKey} instance
     */
    public static <S extends GameSystem> @NotNull SystemKey<S> of(@NotNull String name, @NotNull Class<S> type,
                                                                  @NotNull Supplier<? extends @NotNull S> defaultSystem) {
        return new SystemKey<>(name, type, defaultSystem);
    }


    private final @NotNull String name;
    private final @NotNull Class<S> type;
    private final @Nullable Supplier<? extends @NotNull S> defaultSystem;

    private final int lookupPosition;

    private SystemKey(@NotNull String name, @NotNull Class<S> type, @Nullable Supplier<? extends @NotNull S> defaultSystem) {
        this.name          = name;
        this.type          = type;
        this.defaultSystem = defaultSystem;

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
     * @return {@code true} if a game without a registered system of the key uses the key's default, {@code false} otherwise
     */
    public boolean hasDefault() {
        return this.defaultSystem != null;
    }

    /**
     * @return the lookup position of the key, unique in the JVM
     */
    int getLookupPosition() {
        return this.lookupPosition;
    }


    /**
     * Creates the default of the key for one game.
     *
     * @return the created system, or {@code null} if the key has no default
     */
    @Nullable S createDefault() {
        return this.defaultSystem != null ? this.defaultSystem.get() : null;
    }

    /**
     * @return the system name and type, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name + " (" + this.type.getSimpleName() + ")";
    }
}
