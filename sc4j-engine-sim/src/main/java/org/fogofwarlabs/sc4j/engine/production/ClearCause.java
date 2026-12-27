package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.regex.Pattern;

/**
 * Names why a queue entry of a producer left its slot ({@link QueueEntryClearedEvent}), declared once as a constant. The engine causes are
 * {@link #PRODUCED} and {@link #CANCELLED}; a game declares its own causes the same way. Causes compare by identity.
 */
public final class ClearCause {
    /**
     * The pattern of a cause name: letters, digits, {@code _}, {@code -} and {@code .}.
     */
    private static final @NotNull Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+");

    /**
     * The unit of the entry was made.
     */
    public static final @NotNull ClearCause PRODUCED = new ClearCause("produced");
    /**
     * The entry was cancelled and its cost refunded.
     */
    public static final @NotNull ClearCause CANCELLED = new ClearCause("cancelled");

    private final @NotNull String name;

    /**
     * Creates a {@link ClearCause} instance.
     *
     * @param name the name in diagnostics
     * @throws IllegalArgumentException if the name is not a valid cause name
     */
    public ClearCause(@NotNull String name) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid clear cause name: {0}", name);
        }

        this.name = name;
    }

    /**
     * @return the name in diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }


    /**
     * @return the cause name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
