package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.lockstep.CommandTurn;
import org.fogofwarlabs.sc4j.engine.session.Participant;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;

/**
 * Holds the inputs of one tick of a rollback session, one reusable decoded input per participant, with the state of each (filled, predicted,
 * received) and the tick's state hash and recording state. An {@link InputHistory} keeps a ring of slots and reuses a slot for a later tick.
 */
final class TickInputSlot {
    private final @NotNull CommandTurn @NotNull [] inputs;
    private final boolean @NotNull [] filled;
    private final boolean @NotNull [] predicted;
    private final boolean @NotNull [] received;

    private int tick;

    private long stateHash;
    private boolean hashed;
    private boolean speculative;

    /**
     * Creates a {@link TickInputSlot} instance that holds no tick.
     *
     * @param roster the participants of the session
     */
    TickInputSlot(@NotNull SessionRoster roster) {
        int count = roster.getCount();

        this.inputs    = new CommandTurn[count];
        this.filled    = new boolean[count];
        this.predicted = new boolean[count];
        this.received  = new boolean[count];

        for (int index = 0; index < count; index++) {
            Participant participant = roster.getParticipant(index);

            this.inputs[index] = new CommandTurn(participant.getPeer(), participant.getPlayer());
        }

        this.tick = -1;

        this.stateHash   = 0L;
        this.hashed      = false;
        this.speculative = false;
    }

    /**
     * @return the tick the slot holds, {@code -1} before the first
     */
    int getTick() {
        return this.tick;
    }

    /**
     * Returns the input of a participant.
     *
     * @param index the participant's index in execution order
     * @return the input, empty until it is filled
     */
    @NotNull CommandTurn getInput(int index) {
        return this.inputs[index];
    }

    /**
     * @param index the participant's index in execution order
     * @return {@code true} if the participant's input holds its confirmed, sent or predicted commands, {@code false} otherwise
     */
    boolean isFilled(int index) {
        return this.filled[index];
    }

    /**
     * @param index the participant's index in execution order
     * @return {@code true} if the participant's input is a prediction, {@code false} otherwise
     */
    boolean isPredicted(int index) {
        return this.predicted[index];
    }

    /**
     * @param index the participant's index in execution order
     * @return {@code true} if the participant's input arrived with the tick's confirmation, {@code false} otherwise
     */
    boolean isReceived(int index) {
        return this.received[index];
    }

    /**
     * @return the state hash of the tick's latest run, once {@link #isHashed()}
     */
    long getStateHash() {
        return this.stateHash;
    }

    /**
     * @return {@code true} if the state hash of the tick's latest run was taken, {@code false} otherwise
     */
    boolean isHashed() {
        return this.hashed;
    }

    /**
     * @return {@code true} if the tick's latest run started before its inputs were confirmed, {@code false} otherwise
     */
    boolean isSpeculative() {
        return this.speculative;
    }


    /**
     * Marks the input of a participant as filled.
     *
     * @param index     the participant's index in execution order
     * @param predicted {@code true} if the input is a prediction, {@code false} if it is final
     * @param received  {@code true} if the input arrived with the tick's confirmation, {@code false} otherwise
     */
    void fill(int index, boolean predicted, boolean received) {
        this.filled[index]    = true;
        this.predicted[index] = predicted;
        this.received[index]  = received;
    }

    /**
     * Starts a run of the tick: whether it runs before its inputs are confirmed; its state hash is not taken yet.
     *
     * @param speculative {@code true} if the run starts before the tick's inputs are confirmed, {@code false} otherwise
     */
    void startRun(boolean speculative) {
        this.speculative = speculative;
        this.hashed      = false;
    }

    /**
     * Sets the state hash of the tick's run.
     *
     * @param stateHash the state hash
     */
    void setStateHash(long stateHash) {
        this.stateHash = stateHash;
        this.hashed    = true;
    }

    /**
     * Hands the commands of every filled input to a sink, in execution order.
     *
     * @param sink the sink of the commands
     */
    void submitTo(@NotNull CommandSink sink) {
        for (int index = 0; index < this.inputs.length; index++) {
            if (this.filled[index]) {
                this.inputs[index].submitTo(sink);
            }
        }
    }

    /**
     * Makes the slot hold a new tick: no input filled, no state hash.
     *
     * @param tick the tick
     */
    void reset(int tick) {
        for (CommandTurn input : this.inputs) {
            input.clear();
        }

        Arrays.fill(this.filled, false);
        Arrays.fill(this.predicted, false);
        Arrays.fill(this.received, false);

        this.tick = tick;

        this.stateHash   = 0L;
        this.hashed      = false;
        this.speculative = false;
    }
}
