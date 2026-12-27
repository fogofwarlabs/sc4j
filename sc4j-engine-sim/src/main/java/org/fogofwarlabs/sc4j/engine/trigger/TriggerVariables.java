package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds the values of the trigger variables of a game: one value of a {@link TriggerVariableScope#GAME} variable, one value per player of a
 * {@link TriggerVariableScope#PLAYER} variable. The variable condition and action of the engine read and set them, and so may any system or
 * command of the game. Each value starts at {@link TriggerVariable#getStartValue()}. The engine default is {@link StandardTriggerVariables}.
 * <p>
 * Determinism contract: the values change only through {@link #set}, allocate nothing and are part of the state hash and the snapshot of the
 * system.
 */
public interface TriggerVariables extends GameSystem {
    /**
     * The key of the trigger variables.
     */
    @NotNull SystemKey<TriggerVariables> KEY = SystemKey.of("trigger-variables", TriggerVariables.class);

    /**
     * @return the variables of the game in a fixed order, each name once, unmodifiable
     */
    @NotNull List<@NotNull TriggerVariable> getVariables();

    /**
     * Returns the value of a variable of the game.
     *
     * @param variable the variable, of the scope {@link TriggerVariableScope#GAME}
     * @return the value
     * @throws IllegalArgumentException if the variable is not one of the game or has another scope
     */
    int get(@NotNull TriggerVariable variable);

    /**
     * Returns the value a variable has for a player.
     *
     * @param player   the player of the game
     * @param variable the variable, of the scope {@link TriggerVariableScope#PLAYER}
     * @return the value
     * @throws IllegalArgumentException  if the variable is not one of the game or has another scope
     * @throws IndexOutOfBoundsException if the player is not a player of the game
     */
    int get(@NotNull Player player, @NotNull TriggerVariable variable);

    /**
     * Sets the value of a variable of the game.
     *
     * @param variable the variable, of the scope {@link TriggerVariableScope#GAME}
     * @param value    the value
     * @throws IllegalArgumentException if the variable is not one of the game or has another scope
     */
    void set(@NotNull TriggerVariable variable, int value);

    /**
     * Sets the value a variable has for a player.
     *
     * @param player   the player of the game
     * @param variable the variable, of the scope {@link TriggerVariableScope#PLAYER}
     * @param value    the value
     * @throws IllegalArgumentException  if the variable is not one of the game or has another scope
     * @throws IndexOutOfBoundsException if the player is not a player of the game
     */
    void set(@NotNull Player player, @NotNull TriggerVariable variable, int value);
}
