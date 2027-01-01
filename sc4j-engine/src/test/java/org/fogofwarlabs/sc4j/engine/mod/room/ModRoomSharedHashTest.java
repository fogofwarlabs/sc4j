package org.fogofwarlabs.sc4j.engine.mod.room;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.file.GameFileStart;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rollback.DelayChoice;
import org.fogofwarlabs.sc4j.engine.rollback.DelayPolicy;
import org.fogofwarlabs.sc4j.engine.rollback.InputPrediction;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSession;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the shared state hash in two-player network games of a mod's games: each machine runs a system that follows its local player, with the
 * machine scope ({@link Game#addStateContributor(String, Object, StateScope)}). In a turn-based game and in a tick-stamped game in
 * delay mode and in rollback mode, with the second machine slower, the machines' full state hashes differ while their shared state hashes are
 * the same after every tick; they detect no desync and record the same replay, whose checkpoints hold the shared hashes and which plays back on
 * a game without the system. The same system left shared is reported as a desync by both machines.
 */
final class ModRoomSharedHashTest {
    private static final long SEED = 20261207L;
    private static final int CHECKPOINT_INTERVAL = 100;

    private static final int ORDER_TICK = 90;
    private static final int TICK_COUNT = 300;

    private static final int SLOW_PERIOD = 3;
    private static final int ROLLBACK_DELAY = 1;
    private static final int DELAY = 3;

    private static final @NotNull SystemKey<LocalSightSystem> LOCAL_SIGHT = SystemKey.of("local-sight", LocalSightSystem.class);

    /**
     * Follows the local player: after every tick it keeps the sum of the positions of the local player's units, which differs between machines
     * with different local players, and writes it in the snapshot.
     */
    private static final class LocalSightSystem implements GameSystem, TickPhase, StateHashContributor, SnapshotContributor {
        private static final long ROW_FACTOR = 1L << 20;

        private final int localSlot;
        private final @NotNull StateScope scope;

        private @Nullable Player localPlayer;
        private long sight;

        private LocalSightSystem(int localSlot, @NotNull StateScope scope) {
            this.localSlot = localSlot;
            this.scope     = scope;

            this.localPlayer = null;
            this.sight       = 0L;
        }

        /**
         * Resolves what this system uses from the game. Called once, after every system exists.
         * <p>
         * Registers this system as a part of the game's state with its scope.
         *
         * @param game the game
         */
        @Override
        public void attach(@NotNull Game game) {
            this.localPlayer = game.getPlayer(this.localSlot);

            game.addStateContributor(LOCAL_SIGHT.getName(), this, this.scope);
        }

        /**
         * Runs this phase of the current tick.
         *
         * @param game the game
         */
        @Override
        public void run(@NotNull Game game) {
            EntityPool<Unit> units = game.getPool(Unit.KIND);
            long sum = 0L;

            for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
                if (unit.findOwner() == this.localPlayer) {
                    sum += unit.getPositionY() * ROW_FACTOR + unit.getPositionX();
                }
            }

            this.sight = sum;
        }

        /**
         * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
         *
         * @param hash  the hash being computed
         * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
         */
        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mixLong(this.sight);
        }

        /**
         * Writes this part of the simulation state.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeLong(this.sight);
        }

        /**
         * Reads this part of the simulation state back, replacing the current values.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the snapshot ends early or its values do not fit this part
         */
        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.sight = reader.readLong();
        }
    }

    /**
     * Holds one machine of a game in this JVM: its person's player, its network session and recording, and the shared and the full state hash
     * after the latest run of every tick.
     */
    private static final class Machine implements TickListener {
        private final @NotNull Game game;
        private final @NotNull Player person;
        private final @NotNull NetworkSession session;
        private final @NotNull GameRecording recording;

        private final @NotNull List<@NotNull Long> sharedHashes;
        private final @NotNull List<@NotNull Long> fullHashes;

        private boolean submitted;

        private Machine(@NotNull Game game, @NotNull Player person, @NotNull NetworkSession session, @NotNull GameRecording recording) {
            this.game      = game;
            this.person    = person;
            this.session   = session;
            this.recording = recording;

            this.sharedHashes = new ArrayList<>();
            this.fullHashes   = new ArrayList<>();

            this.submitted = false;

            session.getSimulation().addTickListener(this);
            session.getSimulation().setRecorder(recording);
        }

        /**
         * Called after a tick ran, for the first time or again after a restore.
         *
         * @param game the game in its state after the tick
         * @param tick the tick, {@code 0} for the first
         */
        @Override
        public void onTick(@NotNull Game game, int tick) {
            long shared = game.computeSharedStateHash();
            long full = game.computeStateHash();

            if (tick < this.sharedHashes.size()) {
                this.sharedHashes.set(tick, shared);
                this.fullHashes.set(tick, full);
            } else {
                this.sharedHashes.add(shared);
                this.fullHashes.add(full);
            }
        }

        /**
         * Runs the next tick up to the last one; from the order tick on the person sends a worker to scout. Past the last tick the machine only
         * brings its game up to date.
         */
        private void step(@NotNull RoomGameScenario scenario) {
            int tick = this.session.getSimulation().getTick();

            if (tick >= TICK_COUNT) {
                this.session.update();

                return;
            }

            if (!this.submitted && tick >= ORDER_TICK) {
                IssueOrderCommand command = scenario.createScoutOrder(this.game, this.person);

                Assertions.assertNotNull(command, "the person has a worker and the map another start location");

                this.session.getOutgoingSink().submit(this.person, scenario.getStandardCommands().getOrderCommand(), command);
                this.submitted = true;
            }

            this.session.runTick();
        }

        private boolean isDone() {
            return this.session.getSimulation().getTick() >= TICK_COUNT && this.session.isSettled();
        }
    }

    /**
     * Plays a game of two machines over the in-memory network up to the last tick, each with the local sight system of its person's slot,
     * of the machine scope or shared, the second machine stepping once every {@value #SLOW_PERIOD} rounds.
     */
    private static @NotNull List<@NotNull Machine> play(@NotNull RoomGameScenario scenario, @NotNull InputExchange exchange, @NotNull InputMode mode,
                                                        boolean machineScoped) {
        List<LockstepPeer> peers = List.of(new LockstepPeer(0), new LockstepPeer(1));
        GameSetup setup = scenario.createNetworkSetup(peers, ControllerKind.COMPUTER, SEED);
        InMemoryLockstepNetwork transports = new InMemoryLockstepNetwork(peers);
        DelayPolicy policy = RoomGameScenario.createFixedPolicy(new DelayChoice(mode == InputMode.ROLLBACK ? ROLLBACK_DELAY : DELAY, mode));
        List<Machine> machines = new ArrayList<>();

        for (LockstepPeer peer : peers) {
            int localSlot = peer.getNumber() == 0 ? RoomGameScenario.FIRST_SLOT : RoomGameScenario.SECOND_SLOT;
            Game game = Game.create(createLocalDefinition(scenario, localSlot, machineScoped), setup);
            List<Player> peerPlayers = List.of(game.getPlayer(RoomGameScenario.FIRST_SLOT), game.getPlayer(RoomGameScenario.SECOND_SLOT));
            SessionRoster roster = SessionRoster.of(peers, peerPlayers, peer);
            NetworkSession session;

            if (exchange == InputExchange.TURN_BASED) {
                session = new LockstepSession(game, transports.getTransport(peer), scenario.getCommands(), roster,
                                              scenario.getSettings().createSchedule(scenario.getSettings().getDefaultTurnRate()),
                                              new NetworkEvents());
            } else {
                session = new RollbackSession(game, transports.getTransport(peer), scenario.getCommands(), roster, SessionRules.TICK_STAMPED_DEFAULTS,
                                              policy, InputPrediction.NO_COMMANDS, new NetworkEvents());
            }

            GameRecording recording = scenario.getReplayFormat().createRecording(GameFileStart.of(game), CHECKPOINT_INTERVAL);

            machines.add(new Machine(game, game.getPlayer(localSlot), session, recording));
        }

        int[] round = {0};

        RoomGameScenario.waitUntil(() -> machines.stream().allMatch(Machine::isDone), () -> {
            machines.get(0).step(scenario);

            if (round[0]++ % SLOW_PERIOD == 0) {
                machines.get(1).step(scenario);
            }
        });

        return machines;
    }

    /**
     * Creates the definition of the scenario's games with the local sight system of a slot added.
     */
    private static @NotNull GameDefinition createLocalDefinition(@NotNull RoomGameScenario scenario, int localSlot, boolean machineScoped) {
        return scenario.createDefinition()
                       .useSystem(LOCAL_SIGHT, context -> new LocalSightSystem(localSlot, machineScoped ? StateScope.MACHINE : StateScope.SHARED))
                       .addTickPhase(LOCAL_SIGHT)
                       .build();
    }

    private static void assertSameSharedGame(@NotNull RoomGameScenario scenario, @NotNull List<@NotNull Machine> machines) throws IOException {
        Machine first = machines.get(0);
        Machine second = machines.get(1);
        byte[] firstReplay = first.recording.write();
        List<Long> playedBack = scenario.playBack(scenario.getReplayFormat().readPlayback(firstReplay));

        Assertions.assertEquals(TICK_COUNT, first.sharedHashes.size(), "a state hash after every tick");
        Assertions.assertEquals(first.sharedHashes, second.sharedHashes, "the same shared state hash after every tick");
        Assertions.assertNotEquals(first.fullHashes, second.fullHashes, "the full state hashes follow the local player");
        Assertions.assertArrayEquals(firstReplay, second.recording.write(), "both machines record the same replay");
        Assertions.assertEquals(first.sharedHashes, playedBack.subList(0, TICK_COUNT), "the replay plays back on a game without the system");

        for (Machine machine : machines) {
            Assertions.assertTrue(machine.game.hasMachineState());
            Assertions.assertEquals(0, machine.session.getHashExchange().getDesyncMonitor().getDesyncCount());
        }
    }


    @Test
    void a_machine_scoped_system_keeps_a_turn_based_game_in_sync() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();

        assertSameSharedGame(scenario, play(scenario, InputExchange.TURN_BASED, InputMode.DELAY, true));
    }

    @Test
    void a_machine_scoped_system_keeps_a_tick_stamped_game_in_delay_mode_in_sync() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();

        assertSameSharedGame(scenario, play(scenario, InputExchange.TICK_STAMPED, InputMode.DELAY, true));
    }

    @Test
    void a_machine_scoped_system_keeps_a_tick_stamped_game_in_rollback_mode_in_sync() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();
        List<Machine> machines = play(scenario, InputExchange.TICK_STAMPED, InputMode.ROLLBACK, true);

        assertSameSharedGame(scenario, machines);
        Assertions.assertTrue(machines.getFirst().session.getStatistics().getRollbackCount() > 0, "the faster machine rolls back");
    }

    @Test
    void a_shared_system_that_follows_the_local_player_is_reported_as_a_desync() throws IOException {
        for (Machine machine : play(new RoomGameScenario(), InputExchange.TICK_STAMPED, InputMode.DELAY, false)) {
            Assertions.assertFalse(machine.game.hasMachineState());
            Assertions.assertTrue(machine.session.getHashExchange().getDesyncMonitor().getDesyncCount() > 0);
        }
    }
}
