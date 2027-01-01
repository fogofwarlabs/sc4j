package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.LogSink;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.PlayerDepartedEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.DepartureCommandType;
import org.fogofwarlabs.sc4j.engine.session.SessionInputsWrapper;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.fogofwarlabs.sc4j.engine.session.TickInputTransport;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationState;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Tests the engine lockstep session over the in-memory transport: equal state hashes, the all-turns barrier, desync reports, departures as
 * commands of the departed player and wrapped session inputs.
 */
final class LockstepSessionTest {
    private static final int FRAME_COUNT = 1500;

    private static final int PATROL_TICK = 40;
    private static final int MOVE_TICK = 600;
    private static final int THIRD_ORDER_TICK = 900;

    /**
     * The ticks at which states are saved: before the first turn, between two turn steps, with an order in transit and after it ran.
     */
    private static final int @NotNull [] SAVE_TICKS = {0, 15, PATROL_TICK + 1, PATROL_TICK + 2, 200};
    private static final int RESTORE_LEAD_TICKS = 50;

    private static final int LEAVE_TICK = 700;
    private static final @NotNull DepartureReason LEAVE_REASON = DepartureReason.of(7);
    /**
     * The tick of the turn step after the last turns that the leaving peer had in transit.
     */
    private static final int DEPARTURE_TICK = LEAVE_TICK + LockstepGameScenario.LATENCY_TURNS * LockstepGameScenario.TICKS_PER_TURN;

    /**
     * Keeps the departure commands a simulation records, each as its tick and its player, and counts the session commands.
     */
    private static final class DepartureCommandLog implements TickRecorder {
        private final @NotNull List<@NotNull String> lines;

        private int tick;
        private int sessionCommandCount;

        private DepartureCommandLog() {
            this.lines = new ArrayList<>();

            this.tick                = 0;
            this.sessionCommandCount = 0;
        }

        @Override
        public void recordTick(int tick, @NotNull LongSupplier tickHash) {
            this.tick = tick;
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            if (type == DepartureCommandType.INSTANCE) {
                this.lines.add(this.tick + " " + player);
            }
        }

        @Override
        public <C> void recordSessionCommand(int tick, @Nullable Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.sessionCommandCount++;
        }
    }

    /**
     * Keeps the INFO lines written while it is attached to the logging.
     */
    private static final class InfoLines implements LogSink, AutoCloseable {
        private static @NotNull InfoLines attach() {
            InfoLines lines = new InfoLines();

            Logging.addSink(lines);

            return lines;
        }

        private final @NotNull List<@NotNull String> lines;

        private InfoLines() {
            this.lines = new ArrayList<>();
        }

        @Override
        public void write(@NotNull LogLevel level, @NotNull String line) {
            if (level == LogLevel.INFO) {
                this.lines.add(line);
            }
        }

        private boolean contains(@NotNull String message) {
            return this.lines.stream().anyMatch(line -> line.endsWith(message));
        }

        @Override
        public void close() {
            Logging.removeSink(this);
        }
    }

    private final @NotNull LockstepGameScenario scenario;

    LockstepSessionTest() {
        this.scenario = new LockstepGameScenario();
    }

    @Test
    void two_peers_run_the_same_commands_and_reach_the_same_state_hash_every_tick() throws IOException {
        List<LockstepGameScenario.Machine> machines = this.createMachines(LockstepGameScenario.SEED, LockstepGameScenario.SEED);

        LockstepGameScenario.run(machines, FRAME_COUNT, () -> {
        });

        Assertions.assertEquals(FRAME_COUNT, machines.get(0).getTickHashes().size());
        Assertions.assertEquals(machines.get(0).getTickHashes(), machines.get(1).getTickHashes());
        Assertions.assertEquals(2, machines.get(0).getExecuted());
        Assertions.assertEquals(2, machines.get(1).getExecuted());
        Assertions.assertEquals(0, machines.get(0).getSession().getHashExchange().getDesyncMonitor().getDesyncCount());
        Assertions.assertEquals(0, machines.get(1).getSession().getHashExchange().getDesyncMonitor().getDesyncCount());
    }

    @Test
    void prepare_tick_should_wait_until_every_peer_sent_its_turn() throws IOException {
        List<LockstepGameScenario.Machine> machines = this.createMachines(LockstepGameScenario.SEED, LockstepGameScenario.SEED);

        Assertions.assertFalse(machines.get(0).step());
        Assertions.assertFalse(machines.get(0).step());
        Assertions.assertTrue(machines.get(1).step());
        Assertions.assertTrue(machines.get(0).step());
        Assertions.assertEquals(1, machines.get(0).getGame().getClock().getGameTime());
        Assertions.assertEquals(machines.get(0).getTickHashes(), machines.get(1).getTickHashes());
    }

    @Test
    void a_malformed_turn_of_a_peer_is_refused_before_any_tick_runs() throws IOException {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(first, second));
        LockstepGameScenario.Machine machine = this.scenario.createMachine(first, network.getTransport(first),
                                                                           LockstepGameScenario.SEED, PATROL_TICK);
        int typeId = this.findFirstCommandId();
        // One command of a known type whose payload is empty: flags, command count 1, type id and payload length 0, little-endian.
        byte[] malformed = {0, 1, 0, (byte) typeId, (byte) (typeId >>> Byte.SIZE), 0, 0};

        network.getTransport(second).sendTurn(malformed);

        UncheckedIOException refused = Assertions.assertThrows(UncheckedIOException.class, machine::step);

        Assertions.assertTrue(refused.getMessage().contains(second.toString()), "the refusal names the sender");
        Assertions.assertEquals(0, machine.getGame().getClock().getTick(), "no tick ran");
        Assertions.assertEquals(0, machine.getExecuted());
    }

    @Test
    void a_peer_with_another_game_is_reported_as_a_desync_by_every_participant() throws IOException {
        List<LockstepGameScenario.Machine> machines = this.createMachines(LockstepGameScenario.SEED, LockstepGameScenario.SEED + 1);

        LockstepGameScenario.run(machines, FRAME_COUNT, () -> {
        });

        Assertions.assertTrue(machines.get(0).getSession().getHashExchange().getDesyncMonitor().getDesyncCount() > 0);
        Assertions.assertTrue(machines.get(1).getSession().getHashExchange().getDesyncMonitor().getDesyncCount() > 0);
    }

    @Test
    void a_peer_that_leaves_is_reported_at_the_same_game_tick_by_every_other_participant() throws IOException {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        LockstepPeer third = new LockstepPeer(2);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(first, second, third));
        List<String> announced = new ArrayList<>();
        List<LockstepGameScenario.Machine> machines = List.of(
                this.createAnnouncingMachine(first, network.getTransport(first), announced, PATROL_TICK),
                this.scenario.createMachine(second, network.getTransport(second), LockstepGameScenario.SEED, MOVE_TICK),
                this.scenario.createMachine(third, network.getTransport(third), LockstepGameScenario.SEED, THIRD_ORDER_TICK)
        );

        DepartureCommandLog recorded = new DepartureCommandLog();
        Player leaver = this.scenario.getScoutPlayer(machines.get(0).getGame());

        machines.get(0).setRecorder(recorded);
        machines.get(1).setLeave(LEAVE_TICK, LEAVE_REASON);

        try (InfoLines lines = InfoLines.attach()) {
            LockstepGameScenario.run(machines, FRAME_COUNT, () -> {
            });

            Assertions.assertTrue(lines.contains("LOCKSTEP: Peer 1 LEFT (" + LEAVE_REASON + ") at tick " + DEPARTURE_TICK + "."),
                                  "the departure is logged at INFO");
        }

        Assertions.assertEquals(machines.get(0).getTickHashes(), machines.get(2).getTickHashes());
        Assertions.assertEquals(LEAVE_TICK, machines.get(1).getTickHashes().size());
        Assertions.assertEquals(List.of(DEPARTURE_TICK + " Peer 1 LEFT (" + LEAVE_REASON + ")"), machines.get(0).getDepartures());
        Assertions.assertEquals(machines.get(0).getDepartures(), machines.get(2).getDepartures());
        Assertions.assertEquals(List.of(), machines.get(1).getDepartures());
        Assertions.assertEquals(4, machines.get(0).getExecuted(), "the departure runs as a command");
        Assertions.assertEquals(machines.get(0).getExecuted(), machines.get(2).getExecuted());
        Assertions.assertEquals(List.of(DEPARTURE_TICK + " " + leaver), recorded.lines,
                                "the recorder keeps the departure as a command of the leaver's player at the departure tick");
        Assertions.assertEquals(0, recorded.sessionCommandCount, "a player's departure is no session command");
        Assertions.assertEquals(List.of(leaver.toString()), announced, "the game hears the departure once");
    }

    @Test
    void wrapped_inputs_reach_the_state_hashes_of_unwrapped_inputs() throws IOException {
        int[] handOvers = {0};
        SessionInputsWrapper counting = sessionInputs -> new TickInputs() {
            @Override
            public void prepare(@NotNull Game game, int tick) {
                sessionInputs.prepare(game, tick);
            }

            @Override
            public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
                sessionInputs.submitInputs(game, tick, sink);
                handOvers[0]++;
            }
        };
        List<LockstepGameScenario.Machine> direct = this.createMachines(LockstepGameScenario.SEED, LockstepGameScenario.SEED);
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(first, second));
        List<LockstepGameScenario.Machine> wrapped = List.of(this.createWrappedMachine(first, network.getTransport(first), counting, PATROL_TICK),
                                                             this.createWrappedMachine(second, network.getTransport(second), counting, MOVE_TICK));

        LockstepGameScenario.run(direct, FRAME_COUNT, () -> {
        });
        LockstepGameScenario.run(wrapped, FRAME_COUNT, () -> {
        });

        Assertions.assertEquals(direct.get(0).getTickHashes(), wrapped.get(0).getTickHashes());
        Assertions.assertEquals(wrapped.get(0).getTickHashes(), wrapped.get(1).getTickHashes());
        Assertions.assertEquals(2, wrapped.get(0).getExecuted());
        Assertions.assertTrue(handOvers[0] >= 2 * FRAME_COUNT, "every tick hands its inputs over through the wrapper");
    }

    @Test
    void a_wrapper_that_does_not_hand_the_inputs_over_is_refused() throws IOException {
        LockstepPeer peer = new LockstepPeer(0);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(peer));
        SessionInputsWrapper withholding = sessionInputs -> new TickInputs() {
            @Override
            public void prepare(@NotNull Game game, int tick) {
                sessionInputs.prepare(game, tick);
            }

            @Override
            public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
                // The session's inputs stay behind.
            }
        };
        LockstepGameScenario.Machine machine = this.createWrappedMachine(peer, network.getTransport(peer), withholding, PATROL_TICK);
        IllegalStateException refused = Assertions.assertThrows(IllegalStateException.class, () -> {
            for (int round = 0; round < FRAME_COUNT; round++) {
                machine.step();
            }
        });

        Assertions.assertTrue(refused.getMessage().contains("were not handed over"), refused.getMessage());
    }

    @Test
    void every_peer_goes_back_to_a_state_with_the_turns_in_transit() throws IOException {
        for (int saveTick : SAVE_TICKS) {
            List<LockstepGameScenario.Machine> machines = this.createMachines(LockstepGameScenario.SEED, LockstepGameScenario.SEED);

            LockstepGameScenario.run(machines, saveTick, () -> {
            });

            List<SimulationState> states = machines.stream().map(machine -> machine.getSession().saveState()).toList();

            LockstepGameScenario.run(machines, MOVE_TICK, () -> {
            });

            List<Long> firstHashes = List.copyOf(machines.getFirst().getTickHashes());

            // The first peer tries to run a tick before the second one goes back.
            for (int lead : new int[]{0, 1, LockstepGameScenario.TICKS_PER_TURN, RESTORE_LEAD_TICKS}) {
                machines.get(0).restore(states.get(0));
                machines.get(0).step();
                machines.get(1).restore(states.get(1));

                LockstepGameScenario.run(machines, saveTick + lead, () -> {
                });
            }

            LockstepGameScenario.run(machines, MOVE_TICK, () -> {
            });

            Assertions.assertEquals(firstHashes, machines.get(0).getTickHashes(), () -> "saved at tick " + saveTick);

            LockstepGameScenario.run(machines, FRAME_COUNT, () -> {
            });

            Assertions.assertEquals(machines.get(0).getTickHashes(), machines.get(1).getTickHashes(), () -> "saved at tick " + saveTick);

            for (LockstepGameScenario.Machine machine : machines) {
                Assertions.assertEquals(0, machine.getSession().getHashExchange().getDesyncMonitor().getDesyncCount());
            }
        }
    }

    @Test
    void a_peer_that_goes_back_alone_is_reported_as_a_desync_by_every_participant() throws IOException {
        List<LockstepGameScenario.Machine> machines = this.createMachines(LockstepGameScenario.SEED, LockstepGameScenario.SEED);

        LockstepGameScenario.run(machines, PATROL_TICK, () -> {
        });

        SimulationState state = machines.getFirst().getSession().saveState();

        LockstepGameScenario.run(machines, MOVE_TICK, () -> {
        });
        machines.getFirst().restore(state);

        for (int round = 0; round < FRAME_COUNT; round++) {
            machines.forEach(LockstepGameScenario.Machine::step);
        }

        for (LockstepGameScenario.Machine machine : machines) {
            Assertions.assertTrue(machine.getSession().getHashExchange().getDesyncMonitor().getDesyncCount() > 0);
        }
    }

    @Test
    void a_state_is_refused_after_a_peer_departed() throws IOException {
        List<LockstepGameScenario.Machine> machines = this.createMachines(LockstepGameScenario.SEED, LockstepGameScenario.SEED);

        LockstepGameScenario.run(machines, PATROL_TICK, () -> {
        });

        SimulationState state = machines.getFirst().getSession().saveState();

        machines.getLast().setLeave(LEAVE_TICK, LEAVE_REASON);
        LockstepGameScenario.run(machines, THIRD_ORDER_TICK, () -> {
        });

        Assertions.assertEquals(1, machines.getFirst().getDepartures().size());
        Assertions.assertThrows(IllegalStateException.class, state::restore);
        Assertions.assertEquals(THIRD_ORDER_TICK, machines.getFirst().getSession().getSimulation().getTick());
    }

    private int findFirstCommandId() {
        CommandRegistry<CommandType<?>> commands = this.scenario.getCommands();

        for (int id = 0; id < commands.getIdCount(); id++) {
            if (commands.find(id) != null) {
                return id;
            }
        }

        throw Exceptions.newIllegalStateException("The scenario registers no command type.");
    }

    private @NotNull List<LockstepGameScenario.@NotNull Machine> createMachines(long firstSeed, long secondSeed) throws IOException {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(first, second));

        // Both participants play the scout's player, each machine's session with its own game's player object.
        return List.of(this.scenario.createMachine(first, network.getTransport(first), firstSeed, PATROL_TICK),
                       this.scenario.createMachine(second, network.getTransport(second), secondSeed, MOVE_TICK));
    }

    /**
     * Creates a machine whose game adds the player of every announced departure to a list.
     */
    private LockstepGameScenario.@NotNull Machine createAnnouncingMachine(@NotNull LockstepPeer peer, @NotNull TickInputTransport transport,
                                                                          @NotNull List<@NotNull String> announced, int orderTick) throws IOException {
        GameDefinition definition = this.scenario.createDefinition()
                                                 .addEventListeners((context, events) -> events.addListener(PlayerDepartedEvent.TYPE,
                                                                                                            event -> announced.add(event.getPlayer().toString())))
                                                 .build();
        Game game = Game.create(definition, this.scenario.createSetup(LockstepGameScenario.SEED));
        List<LockstepPeer> peers = transport.getPeers();
        SessionRoster roster = SessionRoster.of(peers, Collections.nCopies(peers.size(), this.scenario.getScoutPlayer(game)), peer);
        TurnSchedule schedule = new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS);

        return this.scenario.createMachine(game,
                                           events -> new LockstepSession(game, transport, this.scenario.getCommands(), roster, schedule, events),
                                           orderTick);
    }

    /**
     * Creates a machine whose session runs on a simulation created before it, with the wrapper around the session's inputs.
     */
    private LockstepGameScenario.@NotNull Machine createWrappedMachine(@NotNull LockstepPeer peer, @NotNull TickInputTransport transport,
                                                                       @NotNull SessionInputsWrapper wrapper, int orderTick) throws IOException {
        Simulation simulation = new Simulation(this.scenario.createGame(this.scenario.createSetup(LockstepGameScenario.SEED)));
        Game game = simulation.getGame();
        List<LockstepPeer> peers = transport.getPeers();
        SessionRoster roster = SessionRoster.of(peers, Collections.nCopies(peers.size(), this.scenario.getScoutPlayer(game)), peer);
        TurnSchedule schedule = new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS);

        return this.scenario.createMachine(game, events -> new LockstepSession(simulation, wrapper, transport, this.scenario.getCommands(), roster,
                                                                               schedule, events),
                                           orderTick);
    }
}
