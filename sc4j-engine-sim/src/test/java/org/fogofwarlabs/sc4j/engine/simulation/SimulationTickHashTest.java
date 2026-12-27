package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.ColumnMarker;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHashBreakdown;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Tests that a prepared tick of a {@link Simulation} takes its shared state hash once up to its command point, and that the hash point
 * listener hears the hash ticks.
 */
final class SimulationTickHashTest {
    private static final @NotNull EntityKind<ColumnMarker> MARKER_KIND = new EntityKind<>("markers", ColumnMarker::new);
    private static final int MARKER_CAPACITY = 8;
    private static final long SEED = 0x5eed_2026L;

    private static final int HASH_INTERVAL = 2;
    private static final int TICK_COUNT = 6;

    /**
     * Allocates one marker per command.
     */
    private static final class MarkerType implements CommandType<Integer> {
        private final @NotNull EntityAllocator<ColumnMarker> markers;

        private MarkerType(@NotNull EntityAllocator<ColumnMarker> markers) {
            this.markers = markers;
        }

        @Override
        public int getId() {
            return 0;
        }

        @Override
        public @NotNull Integer read(@NotNull CommandInput input) throws IOException {
            return input.readInt();
        }

        @Override
        public void write(@NotNull Integer command, @NotNull CommandOutput output) {
            output.writeInt(command);
        }

        @Override
        public void execute(@NotNull Game game, @NotNull Player player, @NotNull Integer command) {
            Assertions.assertNotNull(this.markers.allocate());
        }
    }

    /**
     * Takes the tick hash before and after one marker command at each command point.
     */
    private static final class HashingInputs implements TickInputs {
        private final @NotNull Simulation simulation;
        private final @NotNull MarkerType type;

        private final @NotNull List<Long> hashes;
        private final @NotNull List<Long> stateHashes;

        private HashingInputs(@NotNull Simulation simulation, @NotNull MarkerType type) {
            this.simulation = simulation;
            this.type       = type;

            this.hashes      = new ArrayList<>();
            this.stateHashes = new ArrayList<>();
        }

        /**
         * @return the tick hashes taken, before and after the command at each command point
         */
        private @NotNull List<Long> getHashes() {
            return this.hashes;
        }

        /**
         * @return the shared state hashes taken with each tick hash
         */
        private @NotNull List<Long> getStateHashes() {
            return this.stateHashes;
        }


        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            this.hashes.add(this.simulation.computeSharedTickHash());
            this.stateHashes.add(game.computeSharedStateHash());

            sink.submit(game.getPlayer(0), this.type, tick);

            this.hashes.add(this.simulation.computeSharedTickHash());
            this.stateHashes.add(game.computeSharedStateHash());
        }
    }

    private static @NotNull Game createGame() {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .setSeed(SEED)
                .build();
        GameDefinition definition = new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                                                .setPoolCapacity(MARKER_KIND, MARKER_CAPACITY)
                                                                .build();

        return Game.create(definition, setup);
    }

    @Test
    void a_prepared_tick_keeps_its_first_shared_hash_up_to_its_command_point() {
        Game game = createGame();
        Simulation simulation = new Simulation(game);
        EntityAllocator<ColumnMarker> markers = game.claimAllocator(MARKER_KIND);
        long unprepared = simulation.computeSharedTickHash();

        Assertions.assertNotNull(markers.allocate());
        Assertions.assertEquals(game.computeSharedStateHash(), simulation.computeSharedTickHash(), "an unprepared tick keeps no hash");
        Assertions.assertNotEquals(unprepared, simulation.computeSharedTickHash());

        simulation.prepareTick();

        long prepared = simulation.computeSharedTickHash();

        Assertions.assertNotNull(markers.allocate());
        Assertions.assertEquals(prepared, simulation.computeSharedTickHash(), "the prepared tick returns its first hash again");
        Assertions.assertNotEquals(prepared, game.computeSharedStateHash());

        simulation.tick();

        Assertions.assertEquals(game.computeSharedStateHash(), simulation.computeSharedTickHash(), "the run of the tick drops its hash");
    }

    @Test
    void the_first_command_of_a_tick_drops_its_shared_hash() {
        Game game = createGame();
        Simulation simulation = new Simulation(game);
        HashingInputs inputs = new HashingInputs(simulation, new MarkerType(game.claimAllocator(MARKER_KIND)));

        simulation.setInputs(inputs);
        simulation.prepareTick();

        long prepared = simulation.computeSharedTickHash();

        simulation.tick();

        Assertions.assertEquals(inputs.getStateHashes(), inputs.getHashes(), "each hash is the hash of the state it is taken at");
        Assertions.assertEquals(prepared, inputs.getHashes().getFirst(), "the command point returns the prepared hash");
        Assertions.assertNotEquals(inputs.getHashes().getFirst(), inputs.getHashes().getLast());
    }

    @Test
    void a_restore_drops_the_shared_hash_of_the_prepared_tick() throws IOException {
        Game game = createGame();
        Simulation simulation = new Simulation(game);
        EntityAllocator<ColumnMarker> markers = game.claimAllocator(MARKER_KIND);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

        snapshot.capture(game, false);
        Assertions.assertNotNull(markers.allocate());
        simulation.prepareTick();

        long prepared = simulation.computeSharedTickHash();

        simulation.restore(snapshot, false);

        Assertions.assertEquals(game.computeSharedStateHash(), simulation.computeSharedTickHash());
        Assertions.assertNotEquals(prepared, simulation.computeSharedTickHash());
    }

    @Test
    void the_hash_point_listener_hears_the_hash_ticks_and_takes_the_breakdown_of_the_tick() {
        Game game = createGame();
        Simulation simulation = new Simulation(game);
        EntityAllocator<ColumnMarker> markers = game.claimAllocator(MARKER_KIND);
        List<Integer> ticks = new ArrayList<>();
        List<StateHashBreakdown> breakdowns = new ArrayList<>();
        List<StateHashBreakdown> expected = new ArrayList<>();

        simulation.setHashPointListener(tick -> {
            ticks.add(tick);
            breakdowns.add(simulation.computeSharedTickHashBreakdown());
            expected.add(game.computeSharedStateHashBreakdown());
        }, HashSchedule.every(HASH_INTERVAL));

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            Assertions.assertNotNull(markers.allocate());
            simulation.tick();
        }

        Assertions.assertEquals(IntStream.range(1, TICK_COUNT).filter(tick -> tick % HASH_INTERVAL == 0).boxed().toList(), ticks);

        for (int index = 0; index < ticks.size(); index++) {
            StateHashBreakdown breakdown = breakdowns.get(index);
            StateHashBreakdown direct = expected.get(index);

            Assertions.assertEquals(direct.getStateHash(), breakdown.getStateHash());
            Assertions.assertEquals(direct.getParts(), breakdown.getParts());
        }
    }

    @Test
    void the_hash_listener_hears_the_full_state_hash_of_each_hash_tick() {
        Game game = createGame();
        Simulation simulation = new Simulation(game);
        List<Long> hashes = new ArrayList<>();
        List<Long> expected = new ArrayList<>();

        simulation.setHashListener((tick, hash) -> {
            hashes.add(hash);
            expected.add(game.computeStateHash());
        }, HashSchedule.EVERY_TICK);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(TICK_COUNT - 1, hashes.size());
        Assertions.assertEquals(expected, hashes);
    }
}
