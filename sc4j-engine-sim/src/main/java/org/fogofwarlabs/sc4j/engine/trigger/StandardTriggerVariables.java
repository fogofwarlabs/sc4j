package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the values of a fixed list of variables in one flat array: the engine default {@link TriggerVariables}. The array is sized on attach
 * from the variables and the player count. The variables are found by identity.
 * {@snippet :
 * builder.useSystem(TriggerVariables.KEY, context -> new StandardTriggerVariables(List.of(WAVE, KILLS)));
 *}
 * <p>
 * Determinism contract: the values change only through {@link #set} and {@link #readSnapshot}; queries and changes allocate nothing. The state
 * hash and the snapshot hold the values in list order, those of a {@link TriggerVariableScope#PLAYER} variable in player order.
 */
public class StandardTriggerVariables implements TriggerVariables, StateHashContributor, SnapshotContributor {
    private final @NotNull List<@NotNull TriggerVariable> variables;

    private final int @NotNull [] offsets;
    private int @NotNull [] values;
    private int playerCount;

    /**
     * Creates a {@link StandardTriggerVariables} instance.
     *
     * @param variables the variables of the game, in a fixed order, each name once, copied
     * @throws IllegalArgumentException if two variables have one name
     */
    public StandardTriggerVariables(@NotNull List<@NotNull TriggerVariable> variables) {
        this.variables = List.copyOf(variables);

        this.offsets     = new int[variables.size()];
        this.values      = new int[0];
        this.playerCount = 0;

        for (int index = 0; index < this.variables.size(); index++) {
            for (int earlier = 0; earlier < index; earlier++) {
                if (this.variables.get(earlier).getName().equals(this.variables.get(index).getName())) {
                    throw Exceptions.newIllegalArgumentException("The trigger variable {0} is listed twice.", this.variables.get(index));
                }
            }
        }
    }

    /**
     * @return the variables of the game in a fixed order, each name once, unmodifiable
     */
    @Override
    public @NotNull List<@NotNull TriggerVariable> getVariables() {
        return this.variables;
    }

    /**
     * Returns the value of a variable of the game.
     *
     * @param variable the variable, of the scope {@link TriggerVariableScope#GAME}
     * @return the value
     * @throws IllegalArgumentException if the variable is not one of the game or has another scope
     */
    @Override
    public int get(@NotNull TriggerVariable variable) {
        return this.values[this.findOffset(variable, TriggerVariableScope.GAME)];
    }

    /**
     * Returns the value a variable has for a player.
     *
     * @param player   the player of the game
     * @param variable the variable, of the scope {@link TriggerVariableScope#PLAYER}
     * @return the value
     * @throws IllegalArgumentException  if the variable is not one of the game or has another scope
     * @throws IndexOutOfBoundsException if the player is not a player of the game
     */
    @Override
    public int get(@NotNull Player player, @NotNull TriggerVariable variable) {
        return this.values[this.findOffset(player, variable)];
    }

    /**
     * Sets the value of a variable of the game.
     *
     * @param variable the variable, of the scope {@link TriggerVariableScope#GAME}
     * @param value    the value
     * @throws IllegalArgumentException if the variable is not one of the game or has another scope
     */
    @Override
    public void set(@NotNull TriggerVariable variable, int value) {
        this.values[this.findOffset(variable, TriggerVariableScope.GAME)] = value;
    }

    /**
     * Sets the value a variable has for a player.
     *
     * @param player   the player of the game
     * @param variable the variable, of the scope {@link TriggerVariableScope#PLAYER}
     * @param value    the value
     * @throws IllegalArgumentException  if the variable is not one of the game or has another scope
     * @throws IndexOutOfBoundsException if the player is not a player of the game
     */
    @Override
    public void set(@NotNull Player player, @NotNull TriggerVariable variable, int value) {
        this.values[this.findOffset(player, variable)] = value;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Sets every value to the start value of its variable and registers this system as a part of the game's state under the name of its key.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        int count = 0;

        for (int index = 0; index < this.offsets.length; index++) {
            this.offsets[index] = count;

            count += this.variables.get(index).getScope() == TriggerVariableScope.PLAYER ? game.getPlayerCount() : 1;
        }

        this.values      = new int[count];
        this.playerCount = game.getPlayerCount();

        for (int index = 0; index < this.offsets.length; index++) {
            int end = index + 1 < this.offsets.length ? this.offsets[index + 1] : count;

            Arrays.fill(this.values, this.offsets[index], end, this.variables.get(index).getStartValue());
        }

        game.addStateContributor(KEY.getName(), this, StateScope.SHARED);
    }

    /**
     * Mixes this part of the simulation state into the hash: the values of every variable in list order.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mixArray(this.values);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state: the values of every variable in list order.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInts(this.values);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds another number of values
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readInts(this.values);
    }

    /**
     * Returns the position of the value a variable has for a player.
     */
    private int findOffset(@NotNull Player player, @NotNull TriggerVariable variable) {
        int offset = this.findOffset(variable, TriggerVariableScope.PLAYER);
        int index = player.getIndex();

        if (index < 0 || index >= this.playerCount) {
            throw Exceptions.newIndexOutOfBoundsException("No player {0}; the game has {1}.", index, this.playerCount);
        }

        return offset + index;
    }

    /**
     * Returns the position of the first value of a variable.
     */
    private int findOffset(@NotNull TriggerVariable variable, @NotNull TriggerVariableScope scope) {
        if (variable.getScope() != scope) {
            throw Exceptions.newIllegalArgumentException("The trigger variable {0} has the scope {1}, not {2}.", variable, variable.getScope(),
                                                          scope);
        }

        for (int index = 0; index < this.offsets.length; index++) {
            if (this.variables.get(index) == variable) {
                return this.offsets[index];
            }
        }

        throw Exceptions.newIllegalArgumentException("The game has no trigger variable {0}.", variable);
    }
}
