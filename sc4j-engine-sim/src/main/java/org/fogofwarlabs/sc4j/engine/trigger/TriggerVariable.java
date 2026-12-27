package org.fogofwarlabs.sc4j.engine.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Declares a number the triggers of a game keep, such as a wave counter, a score or a switch: its name, whether the game or each player has one
 * ({@link TriggerVariableScope}) and its start value. The values are held per game ({@link TriggerVariables}); a variable is shared by every
 * game of its map. Variables compare by identity.
 */
public final class TriggerVariable {
    private final @NotNull String name;
    private final @NotNull TriggerVariableScope scope;
    private final int startValue;

    /**
     * Creates a {@link TriggerVariable} instance.
     *
     * @param name       the variable name
     * @param scope      whether the game or each player has a value
     * @param startValue the value of the variable at the start of a game
     */
    public TriggerVariable(@NotNull String name, @NotNull TriggerVariableScope scope, int startValue) {
        this.name       = name;
        this.scope      = scope;
        this.startValue = startValue;
    }

    /**
     * @return the variable name
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return whether the game or each player has a value
     */
    public @NotNull TriggerVariableScope getScope() {
        return this.scope;
    }

    /**
     * @return the value of the variable at the start of a game
     */
    public int getStartValue() {
        return this.startValue;
    }


    /**
     * @return the variable name
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
