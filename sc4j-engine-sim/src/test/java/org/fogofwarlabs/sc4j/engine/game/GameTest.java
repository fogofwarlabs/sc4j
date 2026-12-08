package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.ColumnMarker;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.system.SystemScope;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.random.RandomState;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests an engine-only game without a mod: an empty map, three players, the engine default random generator and one
 * trivial system that spawns, moves and removes units with a column of the definition, run headless for 1000 ticks. A second game with a
 * counting system tests that a system without a snapshot form in its game keeps the game from writing and reading snapshots, and that the
 * shared state hash leaves out a pool and a system of the machine scope, which the full state hash and the snapshot keep. A creation that fails
 * after the systems' attach began closes the attached systems that are closeable in reverse attach order.
 */
final class GameTest {
    private static final int FRAME_COUNT = 1000;
    private static final int HALF_FRAME_COUNT = FRAME_COUNT / 2;
    private static final long SEED = 0x5eed_2026L;
    private static final int UNIT_LIMIT = 48;
    private static final int MAP_SIZE = 2048;

    private static final @NotNull ColumnKey<IntColumn> ENERGY = ColumnKey.ofInt("energy", 120, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> LIVES = ColumnKey.ofInt("lives", 0, ColumnReset.KEEP);
    private static final @NotNull SystemKey<WanderSystem> WANDER = SystemKey.of("wander", WanderSystem.class);
    private static final @NotNull SystemKey<CountingSystem> COUNTING = SystemKey.of("counting", CountingSystem.class);
    private static final @NotNull SystemKey<GameSystem> PLAIN = SystemKey.of("plain", GameSystem.class);
    private static final @NotNull SystemKey<ClosingSystem> FIRST_CLOSING = SystemKey.of("first closing", ClosingSystem.class);
    private static final @NotNull SystemKey<ClosingSystem> SECOND_CLOSING = SystemKey.of("second closing", ClosingSystem.class);
    private static final @NotNull SystemKey<AttachCountingSystem> ATTACH_COUNTING = SystemKey.of("attach counting", AttachCountingSystem.class);
    private static final @NotNull SystemKey<ClosingSystem> THIRD_CLOSING = SystemKey.of("third closing", ClosingSystem.class);
    private static final @NotNull HookPoint<ProbeHook> PROBE = HookPoint.of("test.probe", ProbeHook.class, HookComposition.EVERY_IN_ORDER);
    private static final @NotNull EntityKind<ColumnMarker> MARKER_KIND = new EntityKind<>("markers", ColumnMarker::new);
    private static final int MARKER_CAPACITY = 4;
    private static final int LOCAL_COUNT = 9;
    private static final @NotNull UnitType @NotNull [] UNIT_TYPES = {
            new UnitType(ContentId.of("test", "first")), new UnitType(ContentId.of("test", "second")),
            new UnitType(ContentId.of("test", "third")), new UnitType(ContentId.of("test", "fourth"))
    };

    /**
     * Spawns units at random places, moves every unit a random step per tick, drains its energy and removes it when
     * the energy is gone; counts the uses of each slot in a column that survives reuse.
     */
    private static final class WanderSystem implements GameSystem, TickPhase, StateHashContributor {
        private static final int SPAWN_CHANCE = 3;
        private static final int MAXIMUM_STEP = 6;
        private static final int MAXIMUM_DRAIN = 4;

        private static <T> @NotNull T requireValue(@Nullable T value) {
            Assertions.assertNotNull(value, "The system is not attached.");

            return value;
        }

        private final int playerCount;

        private @Nullable EntityPool<Unit> units;
        private @Nullable IntColumn energy;
        private @Nullable IntColumn lives;
        private @Nullable DeterministicRandom random;

        private int spawnCount;
        private int removeCount;
        private final @NotNull List<@NotNull String> lifecycle;

        private WanderSystem(@NotNull GameSetup setup) {
            this.playerCount = setup.getPlayers().size();

            this.units  = null;
            this.energy = null;
            this.lives  = null;
            this.random = null;

            this.spawnCount  = 0;
            this.removeCount = 0;
            this.lifecycle   = new ArrayList<>();
        }

        @Override
        public void attach(@NotNull Game game) {
            this.units  = game.getPool(Unit.KIND);
            this.energy = game.getPool(Unit.KIND).getColumn(ENERGY);
            this.lives  = game.getPool(Unit.KIND).getColumn(LIVES);
            this.random = game.getRandom();
        }

        @Override
        public void run(@NotNull Game game) {
            EntityPool<Unit> pool = requireValue(this.units);
            IntColumn energyColumn = requireValue(this.energy);
            IntColumn livesColumn = requireValue(this.lives);
            DeterministicRandom generator = requireValue(this.random);

            if (generator.nextRange(0, SPAWN_CHANCE) == 0) {
                Player owner = game.getPlayer(generator.nextRange(0, this.playerCount - 1));
                int positionX = generator.nextRange(0, MAP_SIZE - 1);
                int positionY = generator.nextRange(0, MAP_SIZE - 1);
                Unit unit = game.getUnitLifecycle().spawn(owner, UNIT_TYPES[this.spawnCount % UNIT_TYPES.length], positionX, positionY);

                if (unit != null) {
                    livesColumn.set(unit.getIndex(), livesColumn.get(unit.getIndex()) + 1);
                    this.spawnCount++;
                    this.lifecycle.add("+" + unit.getIndex());
                }
            }

            Unit unit = pool.getFirstUsed();

            while (unit != null) {
                Unit next = pool.getNextUsed(unit);
                int index = unit.getIndex();
                int stepX = generator.nextRange(-MAXIMUM_STEP, MAXIMUM_STEP);
                int stepY = generator.nextRange(-MAXIMUM_STEP, MAXIMUM_STEP);
                int remaining = energyColumn.get(index) - generator.nextRange(1, MAXIMUM_DRAIN);

                unit.setPosition(Math.floorMod(unit.getPositionX() + stepX, MAP_SIZE), Math.floorMod(unit.getPositionY() + stepY, MAP_SIZE));
                energyColumn.set(index, remaining);

                if (remaining <= 0) {
                    game.getUnitLifecycle().remove(unit, RemovalCause.REMOVED);
                    this.removeCount++;
                    this.lifecycle.add("-" + index);
                }

                unit = next;
            }
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash) {
            hash.mix(this.spawnCount);
            hash.mix(this.removeCount);
        }
    }

    /**
     * Counts the ticks and writes the count in the snapshot while its state has a snapshot form in the game.
     */
    private static final class CountingSystem implements GameSystem, TickPhase, StateHashContributor, SnapshotContributor {
        private int count;

        private boolean snapshotForm;

        private CountingSystem() {
            this.count = 0;

            this.snapshotForm = true;
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void run(@NotNull Game game) {
            this.count++;
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash) {
            hash.mix(this.count);
        }

        @Override
        public boolean canSnapshot() {
            return this.snapshotForm;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.count);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.count = reader.readInt();
        }
    }

    /**
     * Marks a hook of the probe point.
     */
    private interface ProbeHook {
    }

    /**
     * Records its close in a shared list; its attach or its close fails on request.
     */
    private static final class ClosingSystem implements GameSystem, ProbeHook, AutoCloseable {
        private final @NotNull String name;
        private final @NotNull List<@NotNull String> closes;

        private final boolean attachFailing;
        private final boolean closeFailing;

        private ClosingSystem(@NotNull String name, @NotNull List<@NotNull String> closes, boolean attachFailing, boolean closeFailing) {
            this.name   = name;
            this.closes = closes;

            this.attachFailing = attachFailing;
            this.closeFailing  = closeFailing;
        }

        @Override
        public void attach(@NotNull Game game) {
            if (this.attachFailing) {
                throw Exceptions.newIllegalStateException(this.name);
            }
        }

        @Override
        public void close() throws IOException {
            this.closes.add(this.name);

            if (this.closeFailing) {
                throw Exceptions.newIOException(this.name);
            }
        }
    }

    /**
     * Counts its attaches.
     */
    private static final class AttachCountingSystem implements GameSystem, ProbeHook {
        private int attaches;

        @Override
        public void attach(@NotNull Game game) {
            this.attaches++;
        }
    }

    @Test
    void engine_only_game_hash_is_stable_across_two_runs() {
        Game first = createGame(SEED);
        Game second = createGame(SEED);
        long[] firstHashes = runTicks(first, FRAME_COUNT);
        long[] secondHashes = runTicks(second, FRAME_COUNT);
        WanderSystem wander = first.getSystem(WANDER);

        Assertions.assertArrayEquals(firstHashes, secondHashes);
        Assertions.assertEquals(wander.lifecycle, second.getSystem(WANDER).lifecycle);
        Assertions.assertEquals(FRAME_COUNT, first.getClock().getGameTime());
        Assertions.assertTrue(wander.spawnCount > UNIT_LIMIT, () -> "spawned only " + wander.spawnCount);
        Assertions.assertTrue(wander.removeCount > 0, "no unit was removed");
        Assertions.assertTrue(Arrays.stream(firstHashes).distinct().count() > FRAME_COUNT / 2, "the hash hardly changes");
        Assertions.assertNotEquals(firstHashes[FRAME_COUNT - 1], runTicks(createGame(SEED + 1L), FRAME_COUNT)[FRAME_COUNT - 1]);
    }

    @Test
    void restoring_the_saved_random_state_keeps_the_remaining_ticks_equal() {
        long[] expected = runTicks(createGame(SEED), FRAME_COUNT);
        Game restored = createGame(SEED);
        Game disturbed = createGame(SEED);

        runTicks(restored, HALF_FRAME_COUNT);
        runTicks(disturbed, HALF_FRAME_COUNT);

        RandomState saved = restored.getRandom().saveState();

        drawOutsideFrames(restored.getRandom());
        restored.getRandom().restoreState(saved);
        drawOutsideFrames(disturbed.getRandom());

        long[] restoredHashes = runTicks(restored, HALF_FRAME_COUNT);
        long[] disturbedHashes = runTicks(disturbed, HALF_FRAME_COUNT);

        Assertions.assertArrayEquals(Arrays.copyOfRange(expected, HALF_FRAME_COUNT, FRAME_COUNT), restoredHashes);
        Assertions.assertNotEquals(expected[FRAME_COUNT - 1], disturbedHashes[HALF_FRAME_COUNT - 1]);
    }

    @Test
    void state_snapshot_refuses_a_system_that_hashes_state_it_does_not_write() {
        Game game = createGame(SEED);

        runTicks(game, HALF_FRAME_COUNT);

        Assertions.assertThrows(IllegalStateException.class, () -> StateSnapshot.capture(game));
    }

    /**
     * A refused restore reads nothing: the game keeps its own tick and state.
     */
    @Test
    void game_cannot_snapshot_while_a_system_cannot_write_its_state() {
        Game game = createCountingGame();
        CountingSystem counting = game.getSystem(COUNTING);

        runTicks(game, 3);

        StateSnapshot snapshot = StateSnapshot.capture(game);

        Assertions.assertTrue(game.canSnapshot());

        runTicks(game, 2);

        long hash = game.computeStateHash();

        counting.snapshotForm = false;

        Assertions.assertFalse(game.canSnapshot());
        Assertions.assertThrows(IllegalStateException.class, () -> StateSnapshot.capture(game));
        Assertions.assertThrows(IllegalStateException.class, () -> snapshot.restore(game));
        Assertions.assertEquals(5, counting.count);
        Assertions.assertEquals(5, game.getTick());
        Assertions.assertEquals(hash, game.computeStateHash());
    }

    @Test
    void shared_state_hash_leaves_out_the_pool_and_the_system_of_the_machine_scope() throws IOException {
        GameDefinition definition = createMarkedDefinition(true);
        Game game = Game.create(definition, createSetup(SEED));
        Game other = Game.create(definition, createSetup(SEED));

        runTicks(game, 3);
        runTicks(other, 3);

        Assertions.assertSame(PoolScope.MACHINE, definition.getPoolScope(MARKER_KIND));
        Assertions.assertSame(SystemScope.MACHINE, definition.getSystemScope(COUNTING));
        Assertions.assertSame(PoolScope.SHARED, definition.getPoolScope(Unit.KIND), "a pool is shared unless another scope is set");
        Assertions.assertSame(PoolScope.MACHINE, game.getPoolScope(MARKER_KIND));
        Assertions.assertTrue(game.hasMachineState());
        Assertions.assertEquals(other.computeStateHash(), game.computeStateHash());

        Assertions.assertNotNull(game.claimAllocator(MARKER_KIND).allocate());
        game.getSystem(COUNTING).count = LOCAL_COUNT;

        Assertions.assertEquals(other.computeSharedStateHash(), game.computeSharedStateHash(), "the machine parts are out of the shared hash");
        Assertions.assertNotEquals(other.computeStateHash(), game.computeStateHash(), "the machine parts are in the full hash");

        StateSnapshot.capture(game).restore(other);

        Assertions.assertEquals(game.computeStateHash(), other.computeStateHash(), "the snapshot keeps the machine parts");
        Assertions.assertEquals(LOCAL_COUNT, other.getSystem(COUNTING).count);
    }

    @Test
    void shared_state_hash_equals_the_full_hash_without_machine_parts() {
        Game game = Game.create(createMarkedDefinition(false), createSetup(SEED));
        long before = game.computeSharedStateHash();

        Assertions.assertFalse(game.hasMachineState());
        Assertions.assertEquals(game.computeStateHash(), before);

        Assertions.assertNotNull(game.claimAllocator(MARKER_KIND).allocate());

        Assertions.assertEquals(game.computeStateHash(), game.computeSharedStateHash());
        Assertions.assertNotEquals(before, game.computeSharedStateHash(), "a shared pool is in the shared hash");
    }

    @Test
    void system_scope_should_refuse_a_system_that_is_not_registered() {
        GameDefinition.Builder builder = new GameDefinition.Builder();

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setSystemScope(COUNTING, SystemScope.MACHINE));

        GameDefinition definition = builder.useSystem(COUNTING, context -> new CountingSystem()).build();

        Assertions.assertSame(SystemScope.SHARED, definition.getSystemScope(COUNTING));
        Assertions.assertThrows(IllegalArgumentException.class, () -> definition.getSystemScope(PLAIN));
    }

    @Test
    void create_should_refuse_the_machine_scope_of_a_system_that_contributes_to_no_state_hash() {
        GameDefinition definition = new GameDefinition.Builder().useSystem(PLAIN, context -> game -> {
                                                                })
                                                                .setSystemScope(PLAIN, SystemScope.MACHINE)
                                                                .build();

        Assertions.assertThrows(IllegalArgumentException.class, () -> Game.create(definition, createSetup(SEED)));
    }

    @Test
    void create_should_close_the_attached_systems_in_reverse_attach_order_when_an_attach_fails() {
        List<String> closes = new ArrayList<>();
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(FIRST_CLOSING, context -> new ClosingSystem("first", closes, false, false))
                .useSystem(PLAIN, context -> game -> {
                })
                .useSystem(SECOND_CLOSING, context -> new ClosingSystem("second", closes, true, false))
                .useSystem(THIRD_CLOSING, context -> new ClosingSystem("third", closes, false, false))
                .build();
        IllegalStateException failure = Assertions.assertThrows(IllegalStateException.class, () -> Game.create(definition, createSetup(SEED)));

        Assertions.assertEquals("second", failure.getMessage());
        Assertions.assertEquals(List.of("second", "first"), closes, "the failed system and the ones before it, never one not attached");
        Assertions.assertEquals(0, failure.getSuppressed().length);
    }

    @Test
    void create_should_add_a_failure_while_closing_as_suppressed_and_close_each_system_once() {
        List<String> closes = new ArrayList<>();
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(FIRST_CLOSING, context -> new ClosingSystem("first", closes, false, true))
                .useSystem(SECOND_CLOSING, context -> new ClosingSystem("second", closes, false, false))
                .addHook(PROBE, context -> new ClosingSystem("hook", closes, false, false))
                .addHook(PROBE, SECOND_CLOSING)
                .addInitializer(game -> {
                    throw Exceptions.newIllegalArgumentException("initializer");
                })
                .build();
        IllegalArgumentException failure = Assertions.assertThrows(IllegalArgumentException.class, () -> Game.create(definition, createSetup(SEED)));

        Assertions.assertEquals("initializer", failure.getMessage());
        Assertions.assertEquals(List.of("hook", "second", "first"), closes, "the hooks before the systems, a system that is a hook as a system");
        Assertions.assertEquals(1, failure.getSuppressed().length);
        Assertions.assertInstanceOf(IOException.class, failure.getSuppressed()[0]);
        Assertions.assertEquals("first", failure.getSuppressed()[0].getMessage());
    }

    @Test
    void a_system_registered_as_a_hook_should_attach_once() {
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(ATTACH_COUNTING, context -> new AttachCountingSystem())
                .addHook(PROBE, ATTACH_COUNTING)
                .build();
        Game game = Game.create(definition, createSetup(SEED));

        Assertions.assertEquals(1, game.getSystem(ATTACH_COUNTING).attaches);
        Assertions.assertSame(game.getSystem(ATTACH_COUNTING), game.getHooks(PROBE).get(0));
    }

    @Test
    void units_reuse_slots_in_the_fixed_pool_order() {
        Game game = createGame(SEED);
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        IntColumn lives = units.getColumn(LIVES);

        runTicks(game, FRAME_COUNT);

        List<String> lifecycle = game.getSystem(WANDER).lifecycle;
        List<Integer> freeOrder = new ArrayList<>();
        int nextUnusedIndex = 1;

        for (String event : lifecycle) {
            int index = Integer.parseInt(event.substring(1));

            if (event.startsWith("-")) {
                freeOrder.addFirst(index);
            } else if (freeOrder.isEmpty()) {
                Assertions.assertEquals(nextUnusedIndex, index, "a spawn without freed slots takes the lowest unused slot");
                nextUnusedIndex++;
            } else {
                int expectedIndex = freeOrder.removeFirst();

                Assertions.assertEquals(expectedIndex, index, "a spawn reuses the most recently freed slot");
            }
        }

        int totalLives = 0;

        for (int index = 1; index <= units.getCapacity(); index++) {
            totalLives += lives.get(index);
        }

        Assertions.assertEquals(game.getSystem(WANDER).spawnCount, totalLives);
    }

    @Test
    void every_player_slot_has_one_player_object() {
        Game game = createGame(SEED);

        Assertions.assertEquals(3, game.getPlayerCount());
        Assertions.assertSame(game.getPlayer(2), game.getPlayer(2));
        Assertions.assertEquals(1, game.getPlayer(1).getIndex());
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> game.getPlayer(3));
    }

    private static @NotNull Game createGame(long seed) {
        GameDefinition.Builder builder = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                                                                     .addColumn(Unit.KIND, ENERGY)
                                                                     .addColumn(Unit.KIND, LIVES)
                                                                     .useSystem(WANDER, context -> new WanderSystem(context.getSetup()))
                                                                     .addTickPhase(WANDER);

        for (UnitType type : UNIT_TYPES) {
            builder.getContent().register(type);
        }

        return Game.create(builder.build(), createSetup(seed));
    }

    private static @NotNull Game createCountingGame() {
        GameDefinition definition = new GameDefinition.Builder().useSystem(COUNTING, context -> new CountingSystem())
                                                                .addTickPhase(COUNTING)
                                                                .build();

        return Game.create(definition, createSetup(SEED));
    }

    /**
     * Creates the definition of a counting game with a pool of markers, whose pool and counting system have the machine scope or are shared.
     */
    private static @NotNull GameDefinition createMarkedDefinition(boolean machine) {
        return new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                           .setPoolCapacity(MARKER_KIND, MARKER_CAPACITY)
                                           .setPoolScope(MARKER_KIND, machine ? PoolScope.MACHINE : PoolScope.SHARED)
                                           .useSystem(COUNTING, context -> new CountingSystem())
                                           .setSystemScope(COUNTING, machine ? SystemScope.MACHINE : SystemScope.SHARED)
                                           .addTickPhase(COUNTING)
                                           .build();
    }

    private static @NotNull GameSetup createSetup(long seed) {
        return new GameSetup.Builder(new MapReference("empty", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, 1, 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, 2, 2, null))
                .setSeed(seed)
                .build();
    }

    private static long @NotNull [] runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);
        long[] hashes = new long[count];

        for (int index = 0; index < count; index++) {
            simulation.tick();

            hashes[index] = game.computeStateHash();
        }

        return hashes;
    }

    private static void drawOutsideFrames(@NotNull DeterministicRandom random) {
        boolean previous = random.setActive(true);

        for (int draw = 0; draw < 10; draw++) {
            random.next();
        }

        random.setActive(previous);
    }
}
