package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.regex.Pattern;

/**
 * Names why a unit leaves the game ({@link UnitLifecycle#remove}): an open key the owner declares once, as a constant. The engine causes are
 * {@link #DEATH}, {@link #CANCELLED}, {@link #DEPLETED} and {@link #REMOVED}; a game declares its own causes the same way. Causes compare by
 * identity.
 */
public final class RemovalCause {
    /**
     * The pattern of a cause name: letters, digits, {@code _}, {@code -} and {@code .}.
     */
    private static final @NotNull Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+");

    /**
     * The unit died, for example because its hit points ran out.
     */
    public static final @NotNull RemovalCause DEATH = new RemovalCause("death", true);
    /**
     * The unit was taken back before it was complete, for example a building whose construction was cancelled.
     */
    public static final @NotNull RemovalCause CANCELLED = new RemovalCause("cancelled", false);
    /**
     * The unit was used up, for example a resource container whose last resources were gathered.
     */
    public static final @NotNull RemovalCause DEPLETED = new RemovalCause("depleted", false);
    /**
     * The unit was taken out of the game by a rule, for example a trigger action.
     */
    public static final @NotNull RemovalCause REMOVED = new RemovalCause("removed", false);

    private final @NotNull String name;
    private final boolean death;

    /**
     * Creates a {@link RemovalCause} instance.
     *
     * @param name  the name in diagnostics
     * @param death {@code true} if a unit removed for the cause dies, {@code false} if it leaves the game otherwise
     * @throws IllegalArgumentException if the name is not a valid cause name
     */
    public RemovalCause(@NotNull String name, boolean death) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid removal cause name: {0}", name);
        }

        this.name  = name;
        this.death = death;
    }

    /**
     * @return the name in diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return {@code true} if a unit removed for the cause dies, {@code false} if it leaves the game otherwise
     */
    public boolean isDeath() {
        return this.death;
    }


    /**
     * @return the cause name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
