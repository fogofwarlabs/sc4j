package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.ColumnTable;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.*;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a pool layout gives every game its own unit factory, slot policy and growth, that a raw write of the policy's free list steers which
 * slot the unit lifecycle takes, that the lifecycle listeners hear the units of such a pool, also those the game allocates itself, that a growing
 * zero-based pool takes the capacity of a restored snapshot, and that a game grows its pool by a count it computes while its policy follows the
 * links that game memory writes change in a declared column.
 */
final class PoolLayoutTest {
    private static final @NotNull SystemKey<NativeUnits> NATIVE_UNITS = SystemKey.of("native-units", NativeUnits.class);

    private static final int NO_LINK = -1;
    private static final @NotNull ColumnKey<IntColumn> NEXT_FREE = ColumnKey.ofInt("native-next-free", NO_LINK, ColumnReset.KEEP);

    private static final int UNIT_CAPACITY = 4;
    private static final int GROWN_CAPACITY = 2 * UNIT_CAPACITY;

    private static final int STEERED_SLOT = 3;
    private static final int DYING_TICKS = 5;
    private static final int CHAIN_LENGTH = 2;

    /**
     * Keeps the per-game state of the native unit layout and hears the unit lifecycle.
     */
    private static final class NativeUnits implements GameSystem, UnitLifecycleListener {
        private final @NotNull List<@NotNull Integer> spawnedSlots;

        private @Nullable FreeListPolicy policy;
        private @Nullable EntityAllocator<Unit> allocator;
        private int chainLength;

        private NativeUnits() {
            this.spawnedSlots = new ArrayList<>();

            this.policy      = null;
            this.allocator   = null;
            this.chainLength = 0;
        }

        @Override
        public void declareColumns(@NotNull ColumnRegistrar registrar) {
            registrar.addColumn(Unit.KIND, NEXT_FREE);
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void onSpawned(@NotNull Unit unit) {
            this.spawnedSlots.add(unit.getIndex());
        }
    }

    /**
     * Links the free slots in ascending order and keeps the free list of its pool.
     */
    private static final class FreeListPolicy implements SlotPolicy {
        private @Nullable SlotList freeSlots;

        private FreeListPolicy() {
            this.freeSlots = null;
        }

        @Override
        public void initialize(@NotNull SlotList freeSlots, int capacity) {
            this.freeSlots = freeSlots;

            for (int index = 1; index <= capacity; index++) {
                freeSlots.addLast(index);
            }
        }

        @Override
        public void release(@NotNull SlotList freeSlots, int index) {
            freeSlots.addFirst(index);
        }
    }

    /**
     * Keeps the free list of a zero-based pool as a native list does: the next free entity of every free entity in a column, by entity index; the
     * head of the free list follows the link of the unlinked head, and a grown chain goes in front.
     */
    private static final class ChainPolicy implements SlotPolicy {
        private @Nullable IntColumn nextFree;

        private ChainPolicy() {
            this.nextFree = null;
        }

        @Override
        public void onColumnsCreated(@NotNull ColumnTable columns) {
            this.nextFree = columns.get(NEXT_FREE);
        }

        @Override
        public void initialize(@NotNull SlotList freeSlots, int capacity) {
            IntColumn links = this.requireLinks();

            for (int slot = 1; slot <= capacity; slot++) {
                freeSlots.addLast(slot);
                links.set(slot - 1, slot < capacity ? slot : NO_LINK);
            }
        }

        @Override
        public void unlink(@NotNull SlotList freeSlots, int index) {
            int next = this.requireLinks().get(index - 1);

            freeSlots.remove(index);

            if (next != NO_LINK && freeSlots.getFirst() != next + 1) {
                freeSlots.remove(next + 1);
                freeSlots.addFirst(next + 1);
            }
        }

        @Override
        public void release(@NotNull SlotList freeSlots, int index) {
            int head = freeSlots.getFirst();

            this.requireLinks().set(index - 1, head != SlotList.NONE ? head - 1 : NO_LINK);
            freeSlots.addFirst(index);
        }

        @Override
        public void append(@NotNull SlotList freeSlots, int firstIndex, int lastIndex) {
            IntColumn links = this.requireLinks();
            int head = freeSlots.getFirst();
            int headLink = head != SlotList.NONE ? head - 1 : NO_LINK;

            for (int slot = lastIndex; slot >= firstIndex; slot--) {
                links.set(slot - 1, slot < lastIndex ? slot : headLink);
                freeSlots.addFirst(slot);
            }
        }

        private @NotNull IntColumn requireLinks() {
            IntColumn links = this.nextFree;

            Assertions.assertNotNull(links, "the pool hands its columns before it links slots");

            return links;
        }
    }

    /**
     * A unit that knows the native unit state of its game.
     */
    private static final class NativeUnit extends Unit {
        private final @NotNull NativeUnits owner;

        private NativeUnit(@NotNull NativeUnits owner, int index) {
            super(index);

            this.owner = owner;
        }
    }

    /**
     * Creates the native unit factory and policy of every game and hands them and the allocator to the game's native unit system.
     */
    private static final class NativeLayout implements PoolLayout<Unit> {
        private final int indexBase;
        private final @NotNull PoolGrowth growth;

        private NativeLayout(int indexBase, @NotNull PoolGrowth growth) {
            this.indexBase = indexBase;
            this.growth    = growth;
        }

        @Override
        public int getIndexBase() {
            return this.indexBase;
        }


        @Override
        public @NotNull EntityFactory<? extends Unit> createFactory(@NotNull SystemContext context) {
            NativeUnits units = context.require(NATIVE_UNITS);

            return index -> new NativeUnit(units, index);
        }

        @Override
        public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
            FreeListPolicy policy = new FreeListPolicy();

            context.require(NATIVE_UNITS).policy = policy;

            return policy;
        }

        @Override
        public @NotNull PoolGrowth createGrowth(@NotNull SystemContext context) {
            return this.growth;
        }


        @Override
        public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<Unit> allocator) {
            context.require(NATIVE_UNITS).allocator = allocator;
        }
    }

    /**
     * Lays out a zero-based pool whose free list is a native chain: the growth of every game adds the chain length its native unit system holds
     * plus one slot.
     */
    private static final class ChainLayout implements PoolLayout<Unit> {
        private ChainLayout() {
        }

        @Override
        public int getIndexBase() {
            return 0;
        }


        @Override
        public @NotNull EntityFactory<? extends Unit> createFactory(@NotNull SystemContext context) {
            NativeUnits units = context.require(NATIVE_UNITS);

            return index -> new NativeUnit(units, index);
        }

        @Override
        public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
            return new ChainPolicy();
        }

        @Override
        public @NotNull PoolGrowth createGrowth(@NotNull SystemContext context) {
            NativeUnits units = context.require(NATIVE_UNITS);

            return capacity -> capacity + units.chainLength + 1;
        }


        @Override
        public void onPoolCreated(@NotNull SystemContext context, @NotNull EntityAllocator<Unit> allocator) {
            context.require(NATIVE_UNITS).allocator = allocator;
        }
    }

    private final @NotNull UnitType soldier;

    PoolLayoutTest() {
        this.soldier = new UnitType(ContentId.of("test", "soldier"));
    }

    @Test
    void every_game_gets_its_own_factory_policy_and_allocator() {
        GameDefinition definition = this.createDefinition(new NativeLayout(1, PoolGrowth.FIXED));
        Game first = Game.create(definition, createSetup());
        Game second = Game.create(definition, createSetup());
        NativeUnits firstUnits = first.getSystem(NATIVE_UNITS);
        NativeUnits secondUnits = second.getSystem(NATIVE_UNITS);

        Assertions.assertNotSame(firstUnits.policy, secondUnits.policy);
        Assertions.assertSame(firstUnits.policy, first.getPool(Unit.KIND).getPolicy());
        Assertions.assertSame(first.getPool(Unit.KIND), firstUnits.allocator != null ? firstUnits.allocator.getPool() : null);
        Assertions.assertSame(firstUnits, ((NativeUnit) first.getPool(Unit.KIND).get(1)).owner);
        Assertions.assertSame(secondUnits, ((NativeUnit) second.getPool(Unit.KIND).get(1)).owner);
    }

    @Test
    void a_raw_free_list_write_steers_the_slot_the_lifecycle_spawns() {
        Game game = Game.create(this.createDefinition(new NativeLayout(1, PoolGrowth.FIXED)), createSetup());
        NativeUnits units = game.getSystem(NATIVE_UNITS);
        FreeListPolicy policy = units.policy;

        Assertions.assertNotNull(policy);

        SlotList freeSlots = policy.freeSlots;

        Assertions.assertNotNull(freeSlots);

        freeSlots.remove(STEERED_SLOT);
        freeSlots.addFirst(STEERED_SLOT);

        Unit unit = game.getUnitLifecycle().spawn(game.getPlayer(0), this.soldier, 0, 0);

        Assertions.assertNotNull(unit);
        Assertions.assertEquals(STEERED_SLOT, unit.getIndex());
        Assertions.assertEquals(List.of(STEERED_SLOT), units.spawnedSlots);
        Assertions.assertSame(unit, game.getPool(Unit.KIND).getFirstUsed());
    }

    @Test
    void a_unit_the_game_allocates_itself_is_announced_and_stays_dying_until_released() {
        Game game = Game.create(this.createDefinition(new NativeLayout(1, PoolGrowth.FIXED)), createSetup());
        NativeUnits units = game.getSystem(NATIVE_UNITS);
        EntityAllocator<Unit> allocator = units.allocator;
        UnitLifecycle lifecycle = game.getUnitLifecycle();

        Assertions.assertNotNull(allocator);

        EntityPool<Unit> pool = allocator.getPool();
        Unit unit = pool.getFirstFree();

        Assertions.assertNotNull(unit);

        allocator.commit(unit);

        Assertions.assertFalse(unit.isInGame());

        lifecycle.announceSpawn(unit, game.getPlayer(0), this.soldier);
        lifecycle.complete(unit);

        Assertions.assertTrue(unit.isComplete());
        Assertions.assertSame(game.getPlayer(0), unit.getOwner());
        Assertions.assertEquals(List.of(unit.getIndex()), units.spawnedSlots);
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, game.getPlayer(0), this.soldier));
        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.announceSpawn(unit, game.getPlayer(0), this.soldier));

        lifecycle.removeUntilReleased(unit, RemovalCause.DEATH);
        runTicks(game, DYING_TICKS);

        Assertions.assertEquals(UnitLifecycleState.DYING, unit.getLifecycleState());
        Assertions.assertTrue(pool.isRetired(unit.getIndex()));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, game.getPlayer(0), this.soldier));

        lifecycle.release(unit);

        Assertions.assertEquals(UnitLifecycleState.REMOVED, unit.getLifecycleState());
        Assertions.assertFalse(pool.isRetired(unit.getIndex()));
        Assertions.assertSame(unit, pool.getFirstFree());
    }

    @Test
    void a_unit_the_game_announces_without_player_counts_for_no_player_until_it_is_transferred() {
        Game game = Game.create(this.createDefinition(new NativeLayout(1, PoolGrowth.FIXED)), createSetup());
        EntityAllocator<Unit> allocator = game.getSystem(NATIVE_UNITS).allocator;
        UnitLifecycle lifecycle = game.getUnitLifecycle();

        Assertions.assertNotNull(allocator);

        Unit unit = allocator.getPool().getFirstFree();

        Assertions.assertNotNull(unit);

        allocator.commit(unit);
        lifecycle.announceSpawn(unit, null, this.soldier);
        lifecycle.complete(unit);

        Assertions.assertTrue(unit.isInGame());
        Assertions.assertNull(unit.getOwner());
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, game.getPlayer(0), this.soldier));

        lifecycle.transfer(unit, game.getPlayer(0));

        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, game.getPlayer(0), this.soldier));
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND)
                                       .get(PlayerProperties.COMPLETED_UNIT_COUNT, game.getPlayer(0), this.soldier));
    }

    @Test
    void a_growing_zero_based_pool_takes_the_capacity_of_a_restored_snapshot() throws IOException {
        Game game = Game.create(this.createDefinition(new NativeLayout(0, PoolGrowth.ofStep(UNIT_CAPACITY, GROWN_CAPACITY))), createSetup());
        NativeUnits units = game.getSystem(NATIVE_UNITS);
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.spawnUnits(game, UNIT_CAPACITY);

        StateSnapshot snapshot = StateSnapshot.capture(game);

        this.spawnUnits(game, 1);

        long grownHash = game.computeStateHash();

        Assertions.assertEquals(List.of(0, 1, 2, 3, 4), units.spawnedSlots);
        Assertions.assertEquals(GROWN_CAPACITY, pool.getCapacity());
        Assertions.assertSame(units, ((NativeUnit) pool.get(GROWN_CAPACITY - 1)).owner);

        snapshot.restore(game);

        Assertions.assertEquals(UNIT_CAPACITY, pool.getCapacity());
        Assertions.assertEquals(snapshot.getStateHash(), game.computeStateHash());

        this.spawnUnits(game, 1);

        Assertions.assertEquals(GROWN_CAPACITY, pool.getCapacity());
        Assertions.assertEquals(grownHash, game.computeStateHash());
    }

    @Test
    void a_game_grows_its_pool_by_a_computed_chain_in_front_and_its_policy_follows_memory_written_links() {
        Game game = Game.create(this.createDefinition(new ChainLayout()), createSetup());
        NativeUnits units = game.getSystem(NATIVE_UNITS);
        EntityAllocator<Unit> allocator = units.allocator;

        Assertions.assertNotNull(allocator);

        EntityPool<Unit> pool = allocator.getPool();
        IntColumn nextFree = pool.getColumn(NEXT_FREE);

        this.spawnUnits(game, UNIT_CAPACITY);

        units.chainLength = CHAIN_LENGTH;

        this.spawnUnits(game, 1);

        Assertions.assertEquals(UNIT_CAPACITY + CHAIN_LENGTH + 1, pool.getCapacity(), "the game's growth reads its own chain length");
        Assertions.assertEquals(List.of(0, 1, 2, 3, 4), units.spawnedSlots);

        int firstAdded = pool.getCapacity();
        int requestedCapacity = firstAdded + CHAIN_LENGTH;

        allocator.grow(requestedCapacity);

        Unit head = pool.getFirstFree();

        Assertions.assertEquals(requestedCapacity, pool.getCapacity());
        Assertions.assertNotNull(head);
        Assertions.assertEquals(firstAdded, head.getIndex(), "the requested slots go in front of the free list");
        Assertions.assertEquals(firstAdded + 1, nextFree.get(firstAdded));

        long hash = game.computeStateHash();

        nextFree.set(firstAdded, UNIT_CAPACITY + 1);

        Assertions.assertNotEquals(hash, game.computeStateHash(), "the link column is game state");

        this.spawnUnits(game, 2);

        Assertions.assertEquals(List.of(0, 1, 2, 3, 4, firstAdded, UNIT_CAPACITY + 1), units.spawnedSlots, "the written link names the next head");
    }

    @Test
    void a_pool_that_grows_on_request_does_not_grow_by_itself_and_a_fixed_one_refuses_a_request() {
        Game game = Game.create(this.createDefinition(new NativeLayout(0, PoolGrowth.ON_REQUEST)), createSetup());
        EntityAllocator<Unit> allocator = game.getSystem(NATIVE_UNITS).allocator;
        Game fixed = Game.create(this.createDefinition(new NativeLayout(1, PoolGrowth.FIXED)), createSetup());
        EntityAllocator<Unit> fixedAllocator = fixed.getSystem(NATIVE_UNITS).allocator;

        Assertions.assertNotNull(allocator);
        Assertions.assertNotNull(fixedAllocator);

        this.spawnUnits(game, UNIT_CAPACITY);

        Assertions.assertNull(game.getUnitLifecycle().spawn(game.getPlayer(0), this.soldier, 0, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> allocator.grow(UNIT_CAPACITY));

        allocator.grow(GROWN_CAPACITY);

        Assertions.assertEquals(GROWN_CAPACITY, allocator.getPool().getCapacity());
        Assertions.assertThrows(IllegalStateException.class, () -> fixedAllocator.grow(GROWN_CAPACITY));
    }

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                            .build();
    }

    private static void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }

    private void spawnUnits(@NotNull Game game, int count) {
        for (int spawn = 0; spawn < count; spawn++) {
            Assertions.assertNotNull(game.getUnitLifecycle().spawn(game.getPlayer(0), this.soldier, 0, 0));
        }
    }

    private @NotNull GameDefinition createDefinition(@NotNull PoolLayout<Unit> layout) {
        GameDefinition.Builder builder = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_CAPACITY)
                                                                     .useSystem(NATIVE_UNITS, context -> new NativeUnits())
                                                                     .setPoolLayout(Unit.KIND, layout);

        builder.getContent().register(this.soldier);

        return builder.build();
    }
}
