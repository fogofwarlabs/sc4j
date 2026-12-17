package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that a reference column of a game pool resolves a freed or reused target to {@code null} and keeps its references through a state
 * snapshot, also to the highest slots of a pool grown past {@code 65535} slots with generations past {@code 16} bits.
 */
final class EntityRefColumnTest {
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> TARGET = EntityRefColumn.key("test.target", Unit.KIND, ColumnReset.ON_ALLOCATE);

    private static final int UNIT_CAPACITY = 4;
    private static final int GROWN_CAPACITY = 70_000;
    private static final int HIGH_GENERATION = 0x1_2345;
    private static final int LOW_GENERATION_BITS = 0xFFFF;

    /**
     * Lays out a unit pool that grows to the capacities its owner asks for.
     */
    private static final class RequestedGrowth implements PoolLayout<Unit> {
        @Override
        public @NotNull EntityFactory<? extends Unit> createFactory(@NotNull SystemContext context) {
            return Unit::new;
        }

        @Override
        public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
            return StandardSlotPolicy.REUSE_RECENT;
        }

        @Override
        public @NotNull PoolGrowth createGrowth(@NotNull SystemContext context) {
            return PoolGrowth.ON_REQUEST;
        }
    }

    @Test
    void get_should_return_null_once_the_target_is_freed_or_its_slot_is_reused() {
        Game game = createGame();
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        EntityRefColumn<Unit> targets = units.getColumn(TARGET);
        Unit unit = allocate(units);
        Unit target = allocate(units);

        targets.set(unit.getIndex(), target);

        Assertions.assertSame(target, targets.get(unit.getIndex()));
        Assertions.assertEquals(units.encodeRef(target), targets.getEncoded(unit.getIndex()));
        Assertions.assertSame(Unit.KIND, targets.getTarget());

        units.free(target);

        Assertions.assertNull(targets.get(unit.getIndex()));
        Assertions.assertSame(target, units.allocate());
        Assertions.assertNull(targets.get(unit.getIndex()), "the reused slot holds another entity");

        targets.set(unit.getIndex(), null);

        Assertions.assertEquals(EntityRef.NONE, targets.getEncoded(unit.getIndex()));
        Assertions.assertNull(targets.get(unit.getIndex()));
    }

    @Test
    void references_should_survive_a_state_snapshot_round_trip() throws IOException {
        Game game = createGame();
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        EntityRefColumn<Unit> targets = units.getColumn(TARGET);
        Unit unit = allocate(units);
        Unit target = allocate(units);

        targets.set(unit.getIndex(), target);

        StateSnapshot snapshot = StateSnapshot.capture(game);

        units.free(target);
        targets.set(unit.getIndex(), null);

        snapshot.restore(game);

        Assertions.assertTrue(units.isAllocated(target.getIndex()));
        Assertions.assertSame(target, targets.get(unit.getIndex()));
        Assertions.assertEquals(snapshot.getStateHash(), game.computeStateHash());
    }

    @Test
    void references_to_the_highest_slots_of_a_pool_grown_past_16_bits_survive_the_hash_and_a_snapshot() throws IOException {
        Game game = createGame(new RequestedGrowth());
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        EntityRefColumn<Unit> targets = units.getColumn(TARGET);

        units.grow(GROWN_CAPACITY);

        for (int count = 0; count < GROWN_CAPACITY; count++) {
            allocate(units);
        }

        Unit lowest = units.get(1);
        Unit highest = units.get(GROWN_CAPACITY);

        units.setGeneration(highest.getIndex(), HIGH_GENERATION);
        targets.set(lowest.getIndex(), highest);
        targets.set(highest.getIndex(), units.get(GROWN_CAPACITY - 1));

        long encoded = targets.getEncoded(lowest.getIndex());

        Assertions.assertEquals(GROWN_CAPACITY, EntityRef.decodeSlotIndex(encoded));
        Assertions.assertEquals(HIGH_GENERATION, EntityRef.decodeGeneration(encoded));
        Assertions.assertEquals(units.createRef(highest), EntityRef.decode(encoded));

        long hash = game.computeStateHash();
        StateSnapshot snapshot = StateSnapshot.capture(game);
        Game restored = createGame(new RequestedGrowth());
        EntityPool<Unit> restoredUnits = restored.getPool(Unit.KIND);
        EntityRefColumn<Unit> restoredTargets = restoredUnits.getColumn(TARGET);

        snapshot.restore(restored);

        Assertions.assertEquals(hash, snapshot.getStateHash());
        Assertions.assertEquals(GROWN_CAPACITY, restoredUnits.getCapacity());
        Assertions.assertSame(restoredUnits.get(GROWN_CAPACITY), restoredTargets.get(1));
        Assertions.assertSame(restoredUnits.get(GROWN_CAPACITY - 1), restoredTargets.get(GROWN_CAPACITY));
        Assertions.assertEquals(hash, restored.computeStateHash());

        restoredUnits.setGeneration(GROWN_CAPACITY, HIGH_GENERATION & LOW_GENERATION_BITS);

        Assertions.assertNull(restoredTargets.get(1), "a generation equal in its low 16 bits is another generation");
        Assertions.assertNotEquals(hash, restored.computeStateHash());
    }

    private static @NotNull Unit allocate(@NotNull EntityPool<Unit> units) {
        Unit unit = units.allocate();

        Assertions.assertNotNull(unit);

        return unit;
    }

    private static @NotNull Game createGame() {
        GameDefinition definition = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_CAPACITY).addColumn(Unit.KIND, TARGET).build();

        return Game.create(definition, new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build());
    }

    private static @NotNull Game createGame(@NotNull PoolLayout<Unit> layout) {
        GameDefinition definition = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_CAPACITY)
                                                                .setPoolLayout(Unit.KIND, layout)
                                                                .addColumn(Unit.KIND, TARGET)
                                                                .build();

        return Game.create(definition, new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build());
    }
}
