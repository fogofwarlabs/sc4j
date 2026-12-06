package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.lockstep.CommandTurn;
import org.fogofwarlabs.sc4j.engine.lockstep.CommandTurnWriter;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepTransport;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.Participant;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Sends the local participant's inputs of a tick-stamped session, one per tick: at each new tick it asks the {@link DelayPolicy} for the delay
 * and the mode within the session's rules and stamps the queued local commands with the tick plus the delay. A shorter delay never stamps an
 * input before one already sent (the commands wait for the next tick that may carry them), and the ticks a longer delay skips get empty inputs.
 * The stamper keeps every sent input decoded until its tick ran, so that the session never reads its own input back from the transport. A game
 * that cannot snapshot keeps {@link InputMode#DELAY}, whatever the policy chooses.
 */
final class LocalInputStamper {
    private static final int INITIAL_CAPACITY = 16;

    private static final @NotNull Logger LOGGER = Logger.of(LocalInputStamper.class);

    /**
     * Clamps a choice to the rules and the game: the delay to the maximum, the mode of a game that cannot snapshot to {@link InputMode#DELAY},
     * a mode the rules do not allow to an allowed one.
     *
     * @param chosen      the choice of a policy
     * @param rules       the rules
     * @param canSnapshot {@code true} if the game can snapshot, {@code false} if it runs in {@link InputMode#DELAY} only
     * @return the clamped choice, {@code chosen} if it keeps the rules and the game
     */
    static @NotNull DelayChoice clamp(@NotNull DelayChoice chosen, @NotNull SessionRules rules, boolean canSnapshot) {
        int delay = Math.min(chosen.getDelay(), rules.getMaximumDelay());
        InputMode mode = chosen.getMode();

        if (!canSnapshot) {
            mode = InputMode.DELAY;
        } else if (!rules.isAllowed(mode)) {
            mode = mode == InputMode.ROLLBACK ? InputMode.DELAY : InputMode.ROLLBACK;
        }

        return delay == chosen.getDelay() && mode == chosen.getMode() ? chosen : new DelayChoice(delay, mode);
    }


    private final @NotNull LockstepTransport transport;
    private final @NotNull CommandTurnWriter outgoing;
    private final @NotNull CommandRegistry<? extends CommandType<?>> commands;
    private final @NotNull Participant local;

    private final @NotNull SessionRules rules;
    private final boolean canSnapshot;
    private final @NotNull DelayPolicy policy;
    private final @NotNull DelayContext context;

    private final byte @NotNull [] emptyInput;

    private @Nullable CommandTurn @NotNull [] sentInputs;
    private int released;
    private int sent;

    private int stampedTick;
    private @NotNull DelayChoice choice;

    /**
     * Creates a {@link LocalInputStamper} instance before the first tick, with the policy's initial choice, and logs the choice and the clamp of a
     * game that cannot snapshot under rules that allow {@link InputMode#ROLLBACK}.
     *
     * @param transport   the transport of the session
     * @param outgoing    the queue of the local commands
     * @param commands    the command types of the game by id, which decode the sent inputs
     * @param local       the local participant
     * @param rules       the session's rules
     * @param canSnapshot {@code true} if the game can snapshot, {@code false} if it runs in {@link InputMode#DELAY} only
     * @param policy      the choice of the local delay and mode
     * @param context     the context of the choices, with the clamped initial choice
     */
    LocalInputStamper(@NotNull LockstepTransport transport, @NotNull CommandTurnWriter outgoing,
                      @NotNull CommandRegistry<? extends CommandType<?>> commands, @NotNull Participant local,
                      @NotNull SessionRules rules, boolean canSnapshot, @NotNull DelayPolicy policy, @NotNull DelayContext context) {
        this.transport = transport;
        this.outgoing  = outgoing;
        this.commands  = commands;
        this.local     = local;

        this.rules       = rules;
        this.canSnapshot = canSnapshot;
        this.policy      = policy;
        this.context     = context;

        this.emptyInput = new CommandTurnWriter(null).takeTurn();

        this.sentInputs = new CommandTurn[INITIAL_CAPACITY];
        this.released   = 0;
        this.sent       = 0;

        this.stampedTick = -1;
        this.choice      = context.getCurrent();

        if (!canSnapshot && rules.isAllowed(InputMode.ROLLBACK)) {
            LOGGER.info("ROLLBACK: the game cannot snapshot, {0} runs in DELAY mode only.", local.getPeer());
        }

        LOGGER.info("ROLLBACK: {0} starts with {1}.", local.getPeer(), this.choice);
    }

    /**
     * @return the current input delay and mode of the local inputs
     */
    @NotNull DelayChoice getChoice() {
        return this.choice;
    }

    /**
     * @return the tick at whose start the stamper stamps the local commands submitted now
     */
    int getStampTick() {
        return this.stampedTick + 1;
    }

    /**
     * Returns the local input sent for a tick that has not run yet.
     *
     * @param tick the tick
     * @return the decoded sent input
     * @throws IllegalStateException if the input of the tick was not sent or is released
     */
    @NotNull CommandTurn getSentInput(int tick) {
        CommandTurn input = tick >= this.released && tick < this.sent ? this.sentInputs[tick & (this.sentInputs.length - 1)] : null;

        if (input == null) {
            throw Exceptions.newIllegalStateException("The local input of tick {0} was not sent.", tick);
        }

        return input;
    }


    /**
     * Stamps the local commands at a new tick plus the delay the policy chooses: never before an input already sent; the ticks a longer delay
     * skips get empty inputs. A tick stamped before is not stamped again.
     *
     * @param tick            the new tick
     * @param tickRate        the game's tick duration before the tick, for the policy
     * @param roundTripMillis the worst round trip time to the other participants, for the policy
     */
    void stamp(int tick, @NotNull TickRate tickRate, long roundTripMillis) {
        if (this.stampedTick >= tick) {
            return;
        }

        this.stampedTick = tick;
        this.context.update(tick, tickRate, roundTripMillis, this.choice);

        DelayChoice chosen = clamp(this.policy.choose(this.context), this.rules, this.canSnapshot);

        if (!chosen.equals(this.choice)) {
            LOGGER.info("ROLLBACK: {0} chose {1} from tick {2} on (was {3}).", this.local.getPeer(), chosen, tick, this.choice);
            this.choice = chosen;
        }

        int target = tick + this.choice.getDelay();

        if (target < this.sent) {
            return;
        }

        while (this.sent < target) {
            this.send(this.emptyInput);
        }

        this.send(this.outgoing.takeTurn());
    }

    /**
     * Releases the sent inputs of the ticks below a count, which ran with them.
     *
     * @param ticks the ticks that ran
     */
    void release(int ticks) {
        this.released = Math.max(this.released, Math.min(ticks, this.sent));
    }

    /**
     * Sends one input and keeps it decoded for its tick.
     */
    private void send(byte @NotNull [] input) {
        if (this.sent - this.released == this.sentInputs.length) {
            this.growSentInputs();
        }

        int slot = this.sent & (this.sentInputs.length - 1);
        CommandTurn decoded = this.sentInputs[slot];

        if (decoded == null) {
            decoded = new CommandTurn(this.local.getPeer(), this.local.getPlayer());

            this.sentInputs[slot] = decoded;
        }

        try {
            decoded.read(input, this.commands);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        this.transport.sendTurn(input);
        this.sent++;
    }

    /**
     * Doubles the ring of the sent inputs, keeping the inputs of the ticks not released and the decoded inputs for later ticks.
     */
    private void growSentInputs() {
        int capacity = this.sentInputs.length;
        CommandTurn[] grown = new CommandTurn[capacity * 2];

        for (int tick = this.released; tick < this.released + capacity; tick++) {
            grown[tick & (grown.length - 1)] = this.sentInputs[tick & (capacity - 1)];
        }

        this.sentInputs = grown;
    }
}
