package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDepartureListener;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionLoop;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.session.TickInputTransport;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.LongSupplier;

/**
 * Runs machines of a tick-stamped engine network game on the skirmish map of {@link LockstepGameScenario}: every machine has its own game and
 * {@link RollbackSession} over a {@link TickInputTransport}, every participant plays the scout's player, and the person at each machine orders
 * the scout at the machine's order ticks. A machine may leave at a tick, change its scout outside the commands at a tick, and record its replay; it
 * keeps the confirmed state hash after every tick (the rules' hash interval is {@code 1}) and the departures its session reported. A machine's
 * session runs on a simulation the scenario creates, or on one the test created, with the test's loop around the session's inputs.
 */
public final class RollbackGameScenario {
    /**
     * The longest input delay of the scenario's room.
     */
    public static final int MAXIMUM_DELAY = 8;
    /**
     * The deepest rollback of the scenario's room.
     */
    public static final int MAXIMUM_ROLLBACK_TICKS = 8;
    /**
     * The ticks between two state hashes of the scenario's room: every tick.
     */
    public static final int HASH_INTERVAL = 1;
    /**
     * The session rules of the scenario: a delay up to {@value #MAXIMUM_DELAY}, both modes allowed, up to {@value #MAXIMUM_ROLLBACK_TICKS}
     * ticks ahead, a state hash after every tick.
     */
    public static final @NotNull SessionRules RULES = SessionRules.tickStamped(MAXIMUM_DELAY, EnumSet.allOf(InputMode.class), MAXIMUM_ROLLBACK_TICKS,
                                                                               HASH_INTERVAL);

    /**
     * The ticks between two state hash checkpoints of a recorded replay.
     */
    public static final int CHECKPOINT_INTERVAL = 50;

    private static final @NotNull String REPLAY_ENGINE_VERSION = "0.1";
    private static final @NotNull String REPLAY_MOD_ID = "rollback-scenario";
    private static final @NotNull String REPLAY_MOD_VERSION = "1.0.0";
    private static final int REPLAY_DIGEST_LENGTH = 32;

    private static final int ROUND_LIMIT_PER_FRAME = 400;
    private static final int NO_TICK = -1;

    /**
     * Decides which machines step in a round.
     */
    @FunctionalInterface
    public interface StepSchedule {
        /**
         * Tests whether a machine steps in a round.
         *
         * @param round   the round, {@code 0} for the first
         * @param machine the machine's index
         * @return {@code true} if the machine steps, {@code false} otherwise
         */
        boolean isStepping(int round, int machine);
    }

    /**
     * Records the first ticks into a replay recorder and drops the later ones.
     */
    private static final class LimitedRecorder implements TickRecorder {
        private final @NotNull ReplayRecorder recorder;
        private final int tickLimit;

        private boolean recording;

        private LimitedRecorder(@NotNull ReplayRecorder recorder, int tickLimit) {
            this.recorder  = recorder;
            this.tickLimit = tickLimit;

            this.recording = true;
        }

        @Override
        public void recordTick(int tick, @NotNull LongSupplier tickHash) {
            this.recording = this.recorder.getEndTick() < this.tickLimit;

            if (this.recording) {
                this.recorder.recordTick(tick, tickHash);
            }
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            if (this.recording) {
                this.recorder.submit(player, type, command);
            }
        }

        @Override
        public boolean isHashTick(int tick) {
            return this.recorder.isHashTick(tick);
        }
    }

    /**
     * One machine: its game, its session and the person's scout orders it submits.
     */
    public final class Machine {
        private final @NotNull Game game;
        private final @NotNull RollbackSession session;

        private final int @NotNull [] orderTicks;
        private final boolean @NotNull [] ordered;

        private final @NotNull List<@NotNull Long> confirmedHashes;
        private final @NotNull List<@NotNull String> departures;

        private int leaveTick;
        private int leaveReason;
        private int alterTick;
        private int silentTick;
        private boolean left;

        private Machine(@NotNull Game game, @NotNull TickInputTransport transport, @NotNull LockstepPeer peer,
                        @NotNull BiFunction<@NotNull SessionRoster, @NotNull PeerDepartureListener, @NotNull RollbackSession> sessionFactory,
                        int @NotNull [] orderTicks) {
            List<LockstepPeer> peers = transport.getPeers();
            SessionRoster roster = SessionRoster.of(peers, Collections.nCopies(peers.size(), RollbackGameScenario.this.lockstep.getScoutPlayer(game)),
                                                    peer);
            List<String> reported = new ArrayList<>();

            this.game    = game;
            this.session = sessionFactory.apply(roster, (departure, tick) -> reported.add(tick + " " + departure));

            this.orderTicks = orderTicks.clone();
            this.ordered    = new boolean[orderTicks.length];

            this.confirmedHashes = new ArrayList<>();
            this.departures      = reported;

            this.leaveTick   = NO_TICK;
            this.leaveReason = PeerDeparture.NO_REASON;
            this.alterTick   = NO_TICK;
            this.silentTick  = NO_TICK;
            this.left        = false;

            this.session.getHashExchange().setHashListener((tick, hash) -> this.confirmedHashes.add(hash));
        }

        /**
         * @return the machine's game
         */
        public @NotNull Game getGame() {
            return this.game;
        }

        /**
         * @return the machine's session
         */
        public @NotNull RollbackSession getSession() {
            return this.session;
        }

        /**
         * @return the confirmed state hash after every tick so far, from the first tick on
         */
        public @NotNull List<@NotNull Long> getConfirmedHashes() {
            return this.confirmedHashes;
        }

        /**
         * @return the departures the session reported, each as the tick it took effect at (counted from {@code 1}) and the departure
         */
        public @NotNull List<@NotNull String> getDepartures() {
            return this.departures;
        }

        /**
         * @return {@code true} if the other machines dropped this one, {@code false} otherwise
         */
        public boolean isDropped() {
            for (PeerDeparture departure : this.session.getDepartures()) {
                if (departure.getPeer() == this.session.getRoster().getLocal().getPeer()) {
                    return true;
                }
            }

            return false;
        }

        /**
         * Sets the recorder of the confirmed ticks on the machine's simulation, before the first tick.
         *
         * @param recorder the recorder, or {@code null} to record nothing
         */
        public void setRecorder(@Nullable TickRecorder recorder) {
            this.session.getSimulation().setRecorder(recorder);
        }

        /**
         * Sets the tick before whose stamp the machine leaves the session: its last input is the one of that tick less one plus its delay.
         *
         * @param tick   the tick it does not stamp any more
         * @param reason the departure reason
         */
        public void setLeave(int tick, int reason) {
            this.leaveTick   = tick;
            this.leaveReason = reason;
        }

        /**
         * @return {@code true} if the machine fell silent, {@code false} otherwise
         */
        public boolean isSilent() {
            return this.silentTick != NO_TICK && this.session.getStampTick() >= this.silentTick;
        }

        /**
         * Sets the tick before whose stamp the machine falls silent: it neither runs nor answers any more, as if its connection broke.
         *
         * @param tick the tick it does not stamp any more
         */
        public void setSilence(int tick) {
            this.silentTick = tick;
        }

        /**
         * Sets the tick of its game at which the machine changes its scout outside the commands.
         *
         * @param tick the tick
         */
        public void setAlteration(int tick) {
            this.alterTick = tick;
        }


        /**
         * Runs the session once: the person orders the scout first when the session stamps one of the machine's order ticks next, so that the
         * order runs at that tick plus the machine's delay.
         *
         * @return {@code true} if a new tick ran, {@code false} otherwise
         */
        public boolean step() {
            if (this.left || this.isDropped() || this.isSilent()) {
                return false;
            }

            int stampTick = this.session.getStampTick();

            if (stampTick == this.leaveTick) {
                this.session.leave(this.leaveReason);
                this.left = true;

                return false;
            }

            if (this.session.getTick() == this.alterTick) {
                RollbackGameScenario.this.lockstep.alterScout(this.game);
                this.alterTick = NO_TICK;
            }

            for (int index = 0; index < this.orderTicks.length; index++) {
                if (!this.ordered[index] && stampTick >= this.orderTicks[index]) {
                    this.ordered[index] = true;
                    RollbackGameScenario.this.lockstep.submitScoutOrder(this.game, this.session.getOutgoingSink());
                }
            }

            return this.session.runTick();
        }

        private boolean isFinished(int frameCount) {
            return this.left || this.isDropped() || this.isSilent() || this.confirmedHashes.size() >= frameCount;
        }
    }

    /**
     * Runs machines until every one confirmed the state hashes of a number of ticks, left or was dropped.
     *
     * @param machines   the machines, stepped in their order
     * @param frameCount the ticks every machine confirms
     * @param schedule   the machines that step in each round
     * @param round      called after every round of steps, for example to advance a clock and deliver datagrams
     */
    public static void run(@NotNull List<@NotNull Machine> machines, int frameCount, @NotNull StepSchedule schedule, @NotNull Runnable round) {
        int rounds = 0;

        while (!machines.stream().allMatch(machine -> machine.isFinished(frameCount))) {
            for (int index = 0; index < machines.size(); index++) {
                Machine machine = machines.get(index);

                if (!machine.isFinished(frameCount) && schedule.isStepping(rounds, index)) {
                    machine.step();
                }
            }

            round.run();
            Assertions.assertTrue(++rounds < frameCount * ROUND_LIMIT_PER_FRAME, "The machines stopped advancing.");
        }
    }

    /**
     * Creates a {@link DelayPolicy} instance that always chooses one delay and mode.
     *
     * @param delay the input delay
     * @param mode  the mode
     * @return the created {@link DelayPolicy} instance
     */
    public static @NotNull DelayPolicy createFixedPolicy(int delay, @NotNull InputMode mode) {
        DelayChoice choice = new DelayChoice(delay, mode);

        return new DelayPolicy() {
            @Override
            public @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules) {
                return choice;
            }

            @Override
            public @NotNull DelayChoice choose(@NotNull DelayContext context) {
                return choice;
            }
        };
    }


    private final @NotNull LockstepGameScenario lockstep;
    private final @NotNull EngineReplayFormat replayFormat;

    /**
     * Creates a {@link RollbackGameScenario} instance with the skirmish content, its scout order command and a replay format of its games.
     */
    public RollbackGameScenario() {
        this.lockstep     = new LockstepGameScenario();
        this.replayFormat = new EngineReplayFormat(SessionIdentity.of(REPLAY_ENGINE_VERSION, REPLAY_MOD_ID, SemanticVersion.parse(REPLAY_MOD_VERSION),
                                                                      new byte[REPLAY_DIGEST_LENGTH], new byte[REPLAY_DIGEST_LENGTH]),
                                                   this.lockstep.getCommands(),
                                                   new GameSetupCodec(List.of(this.lockstep.getScenario().getWardens(),
                                                                              this.lockstep.getScenario().getRaiders()), List.of()));
    }

    /**
     * @return the lockstep scenario whose game, commands and orders the machines use
     */
    public @NotNull LockstepGameScenario getLockstep() {
        return this.lockstep;
    }


    /**
     * Creates a {@link ReplayRecorder} instance of a machine's game, which records the first ticks with a state hash checkpoint every
     * {@value #CHECKPOINT_INTERVAL} ticks, so that the replays of machines that ran different numbers of ticks compare.
     *
     * @param machine   the machine
     * @param tickLimit the ticks recorded
     * @return the created {@link ReplayRecorder} instance, set on the machine's simulation behind the limit
     */
    public @NotNull ReplayRecorder record(@NotNull Machine machine, int tickLimit) {
        ReplayRecorder recorder = this.replayFormat.createRecorder(machine.getGame(), CHECKPOINT_INTERVAL);

        machine.setRecorder(new LimitedRecorder(recorder, tickLimit));

        return recorder;
    }

    /**
     * Writes the replay a recorder recorded so far.
     *
     * @param recorder the recorder
     * @return the replay bytes
     */
    public byte @NotNull [] writeReplay(@NotNull ReplayRecorder recorder) {
        return this.replayFormat.write(recorder.createReplay());
    }

    /**
     * Creates a {@link Machine} instance with a new game of the scenario's seed.
     *
     * @param peer       the machine's participant
     * @param transport  the machine's transport, whose participants all play the scout's player
     * @param rules      the session's rules
     * @param policy     the machine's delay policy
     * @param orderTicks the ticks at which the person orders the scout
     * @return the created {@link Machine} instance
     * @throws IOException if the map cannot be read
     */
    public @NotNull Machine createMachine(@NotNull LockstepPeer peer, @NotNull TickInputTransport transport,
                                          @NotNull SessionRules rules, @NotNull DelayPolicy policy,
                                          int @NotNull ... orderTicks) throws IOException {
        Game game = this.lockstep.createGame(this.lockstep.createSetup(LockstepGameScenario.SEED));

        return new Machine(game, transport, peer,
                           (roster, departures) -> new RollbackSession(game, transport, this.lockstep.getCommands(), roster, rules,
                                                                       policy, InputPrediction.NO_COMMANDS, null, departures),
                           orderTicks);
    }

    /**
     * Creates a {@link Machine} instance whose session runs on a simulation the test created, with a loop around the session's inputs.
     *
     * @param peer       the machine's participant
     * @param transport  the machine's transport, whose participants all play the scout's player
     * @param simulation the simulation of a skirmish game of the scenario's map, created without inputs
     * @param loop       the loop around the session's inputs
     * @param rules      the session's rules
     * @param policy     the machine's delay policy
     * @param orderTicks the ticks at which the person orders the scout
     * @return the created {@link Machine} instance
     */
    public @NotNull Machine createMachine(@NotNull LockstepPeer peer, @NotNull TickInputTransport transport,
                                          @NotNull Simulation simulation, @NotNull SessionLoop loop,
                                          @NotNull SessionRules rules, @NotNull DelayPolicy policy,
                                          int @NotNull ... orderTicks) {
        return new Machine(simulation.getGame(), transport, peer,
                           (roster, departures) -> new RollbackSession(simulation, loop, transport, this.lockstep.getCommands(), roster, rules,
                                                                       policy, InputPrediction.NO_COMMANDS, null, departures),
                           orderTicks);
    }
}
