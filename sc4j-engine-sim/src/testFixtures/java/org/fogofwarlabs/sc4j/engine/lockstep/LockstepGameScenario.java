package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.NetworkEvents;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.fogofwarlabs.sc4j.engine.session.TickInputTransport;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationState;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Runs engine lockstep machines on the skirmish map: every machine has its own game and session over a transport, every participant plays the
 * scout's player, and each machine orders the scout once at its order tick. A machine may leave the session at a tick and stops once dropped.
 * The machines record the state hash after every tick and the departures their sessions report.
 */
public final class LockstepGameScenario {
    /**
     * The seed of the machines' games.
     */
    public static final long SEED = 0x5C4A_2026_1106L;
    /**
     * The ticks of one turn.
     */
    public static final int TICKS_PER_TURN = 2;
    /**
     * The turns kept in transit.
     */
    public static final int LATENCY_TURNS = 3;

    private static final int COMMAND_ID = 0;
    private static final int SCOUT_SLOT = 3;
    private static final int TARGET_X = 600;
    private static final int TARGET_Y = 140;

    private static final int ROUND_LIMIT_PER_FRAME = 200;

    /**
     * Counts the commands a machine's simulation runs and hands every tick and session command on to the machine's recorder, if one is set.
     */
    private static final class CountingRecorder implements TickRecorder, StatePart {
        private @Nullable TickRecorder target;

        private int executed;

        private CountingRecorder() {
            this.target = null;

            this.executed = 0;
        }

        @Override
        public void recordTick(int tick, @NotNull LongSupplier tickHash) {
            TickRecorder recorder = this.target;

            if (recorder != null) {
                recorder.recordTick(tick, tickHash);
            }
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            TickRecorder recorder = this.target;

            this.executed++;

            if (recorder != null) {
                recorder.submit(player, type, command);
            }
        }

        @Override
        public <C> void recordSessionCommand(int tick, @Nullable Player player, @NotNull CommandType<C> type, @NotNull C command) {
            TickRecorder recorder = this.target;

            if (recorder != null) {
                recorder.recordSessionCommand(tick, player, type, command);
            }
        }

        @Override
        public StatePart.@NotNull SavedValues saveValues() {
            return this.target instanceof StatePart part ? part.saveValues() : () -> {
            };
        }
    }

    /**
     * One machine: its game, its session and the human player's scout order it submits.
     */
    public final class Machine {
        private final @NotNull Game game;
        private final @NotNull LockstepSession session;

        private final int orderTick;

        private final @NotNull List<@NotNull String> departures;
        private final @NotNull List<@NotNull Long> tickHashes;

        private int leaveTick;
        private @NotNull DepartureReason leaveReason;
        private boolean left;

        private final @NotNull CountingRecorder counter;

        private Machine(@NotNull Game game,
                        @NotNull Function<@NotNull NetworkEvents, @NotNull LockstepSession> sessionFactory,
                        int orderTick) {
            List<String> reported = new ArrayList<>();
            NetworkEvents events = new NetworkEvents();

            events.addDepartureListener((departure, tick) -> reported.add(tick + " " + departure));

            this.game    = game;
            this.session = sessionFactory.apply(events);

            this.orderTick = orderTick;

            this.departures = reported;
            this.tickHashes = new ArrayList<>();

            this.leaveTick   = -1;
            this.leaveReason = DepartureReason.NONE;
            this.left        = false;

            this.counter = new CountingRecorder();

            this.session.getSimulation().setRecorder(this.counter);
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
        public @NotNull LockstepSession getSession() {
            return this.session;
        }

        /**
         * @return the state hash after every tick run so far
         */
        public @NotNull List<@NotNull Long> getTickHashes() {
            return this.tickHashes;
        }

        /**
         * @return the departures the session reported, each as the tick about to run (counted from {@code 1}) and the departure
         */
        public @NotNull List<@NotNull String> getDepartures() {
            return this.departures;
        }

        /**
         * @return the commands the session handed over so far
         */
        public int getExecuted() {
            return this.counter.executed;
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
         * Sets the recorder of the ticks the machine's simulation runs, before its first tick.
         *
         * @param recorder the recorder, or {@code null} to record nothing
         */
        public void setRecorder(@Nullable TickRecorder recorder) {
            this.counter.target = recorder;
        }

        /**
         * Sets the tick before which the machine leaves the session.
         *
         * @param tick   the tick it does not run any more
         * @param reason the departure reason
         */
        public void setLeave(int tick, @NotNull DepartureReason reason) {
            this.leaveTick   = tick;
            this.leaveReason = reason;
        }

        /**
         * Runs the next tick if its turns arrived; the human player orders the scout once at this machine's order tick.
         *
         * @return {@code true} if the tick ran, {@code false} otherwise
         */
        public boolean step() {
            if (this.left || this.isDropped()) {
                return false;
            }

            int tick = this.game.getClock().getGameTime();

            if (tick == this.leaveTick) {
                this.session.leave(this.leaveReason);
                this.left = true;

                return false;
            }

            if (!this.session.prepareTick()) {
                return false;
            }

            if (tick == this.orderTick) {
                LockstepGameScenario.this.submitScoutOrder(this.game, this.session.getOutgoingSink());
            }

            this.session.runTick();
            this.tickHashes.add(this.session.getSimulation().computeTickHash());

            return true;
        }

        /**
         * Goes back to a state of the session. The state hashes of the dropped ticks are removed.
         *
         * @param state the state
         */
        public void restore(@NotNull SimulationState state) {
            state.restore();

            this.tickHashes.subList(state.getTick(), this.tickHashes.size()).clear();
        }

        private boolean isFinished(int frameCount) {
            return this.left || this.isDropped() || this.tickHashes.size() >= frameCount;
        }
    }

    /**
     * Runs machines until every one ran a number of ticks, left or was dropped.
     *
     * @param machines   the machines, stepped in their order
     * @param frameCount the ticks every machine runs
     * @param round      called after every round of steps
     */
    public static void run(@NotNull List<@NotNull Machine> machines, int frameCount, @NotNull Runnable round) {
        int rounds = 0;

        while (!machines.stream().allMatch(machine -> machine.isFinished(frameCount))) {
            for (Machine machine : machines) {
                if (!machine.isFinished(frameCount)) {
                    machine.step();
                }
            }

            round.run();
            Assertions.assertTrue(++rounds < frameCount * ROUND_LIMIT_PER_FRAME, "The machines stopped advancing.");
        }
    }

    private static @Nullable Unit findUnit(@NotNull Game game, @NotNull Player owner) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (unit.findOwner() == owner) {
                return unit;
            }
        }

        return null;
    }


    private final @NotNull SkirmishScenario scenario;

    private final @NotNull IssueOrderCommandType orders;
    private final @NotNull CommandRegistry<CommandType<?>> commands;

    /**
     * Creates a {@link LockstepGameScenario} instance with the skirmish content and its scout order command.
     */
    public LockstepGameScenario() {
        this.scenario = new SkirmishScenario();

        this.orders   = new IssueOrderCommandType(COMMAND_ID);
        this.commands = new CommandRegistry<>(1);

        this.commands.register(this.orders);
        this.commands.freeze();
    }

    /**
     * @return the skirmish content
     */
    public @NotNull SkirmishScenario getScenario() {
        return this.scenario;
    }

    /**
     * @return the command types of the machines' games by id
     */
    public @NotNull CommandRegistry<CommandType<?>> getCommands() {
        return this.commands;
    }


    /**
     * Returns the scout's player of a game, the player every participant plays.
     *
     * @param game the game
     * @return the scout's player
     */
    public @NotNull Player getScoutPlayer(@NotNull Game game) {
        return game.getPlayer(SCOUT_SLOT);
    }

    /**
     * Finds the scout of a game.
     *
     * @param game the game
     * @return the scout, or {@code null} if the game has none
     */
    public @Nullable Unit findScout(@NotNull Game game) {
        return findUnit(game, game.getPlayer(SCOUT_SLOT));
    }

    /**
     * Submits the human player's patrol order of the scout to a sink, if the game has the scout.
     *
     * @param game the game
     * @param sink the sink of the human player's commands
     */
    public void submitScoutOrder(@NotNull Game game, @NotNull CommandSink sink) {
        Player player = game.getPlayer(SCOUT_SLOT);
        Unit scout = findUnit(game, player);

        if (scout != null) {
            sink.submit(player, this.orders,
                        this.orders.create(game, scout, this.scenario.getPatrol(), OrderTarget.ofPoint(TARGET_X, TARGET_Y), false));
        }
    }

    /**
     * Changes the scout's hit points outside the game's commands.
     *
     * @param game the game
     */
    public void alterScout(@NotNull Game game) {
        Unit scout = findUnit(game, game.getPlayer(SCOUT_SLOT));

        if (scout != null) {
            CombatSystem combat = game.getSystem(CombatSystem.KEY);

            combat.setHitPoints(scout, combat.getHitPoints(scout) - 1);
        }
    }

    /**
     * Creates a {@link Machine} instance with a new game.
     *
     * @param peer      the machine's participant
     * @param transport the machine's transport, whose participants all play the scout's player
     * @param seed      the seed of the machine's game
     * @param orderTick the tick at which the human player orders the scout
     * @return the created {@link Machine} instance
     * @throws IOException if the map cannot be read
     */
    public @NotNull Machine createMachine(@NotNull LockstepPeer peer, @NotNull TickInputTransport transport, long seed, int orderTick) throws IOException {
        Game game = this.createGame(this.createSetup(seed));
        List<LockstepPeer> peers = transport.getPeers();
        SessionRoster roster = SessionRoster.of(peers, Collections.nCopies(peers.size(), game.getPlayer(SCOUT_SLOT)), peer);
        TurnSchedule schedule = new TurnSchedule(TICKS_PER_TURN, LATENCY_TURNS);

        return new Machine(game, events -> new LockstepSession(game, transport, this.commands, roster, schedule, events), orderTick);
    }

    /**
     * Creates a {@link Machine} instance of a game whose session a factory creates.
     *
     * @param game           the machine's game
     * @param sessionFactory creates the machine's session with its network events
     * @param orderTick      the tick at which the human player orders the scout
     * @return the created {@link Machine} instance
     */
    public @NotNull Machine createMachine(@NotNull Game game,
                                          @NotNull Function<@NotNull NetworkEvents, @NotNull LockstepSession> sessionFactory,
                                          int orderTick) {
        return new Machine(game, sessionFactory, orderTick);
    }

    /**
     * Creates a {@link GameSetup} instance of the skirmish game: two computer players, a neutral player and the scout's human player.
     *
     * @param seed the seed
     * @return the created {@link GameSetup} instance
     * @throws IOException if the map cannot be read
     */
    public @NotNull GameSetup createSetup(long seed) throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        String name = this.readMap(contents).getName();

        return new GameSetup.Builder(MapReference.create(name, contents))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.of(0), 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.of(1), 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, Team.of(2), 2, null))
                .addPlayer(new PlayerSlot(SCOUT_SLOT, ControllerKind.HUMAN, Team.of(0), SCOUT_SLOT, null))
                .setSeed(seed)
                .build();
    }

    /**
     * Creates the open definition of the skirmish game on the scenario's map.
     *
     * @return the created {@link GameDefinition.Builder} instance
     * @throws IOException if the map cannot be read
     */
    public @NotNull GameDefinition.Builder createDefinition() throws IOException {
        return this.scenario.createDefinition(this.readMap(MapTestResources.read(MapTestResources.TWIN_ROCKS)));
    }

    /**
     * Creates a skirmish {@link Game} instance of a setup with the map's units placed.
     *
     * @param setup the setup
     * @return the created {@link Game} instance
     * @throws IOException if the map cannot be read
     */
    public @NotNull Game createGame(@NotNull GameSetup setup) throws IOException {
        return Game.create(this.createDefinition().build(), setup);
    }

    private @NotNull MapModel readMap(byte @NotNull [] contents) throws IOException {
        return new JsonMapLoader(this.scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
    }
}
