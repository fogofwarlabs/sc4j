package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.animation.*;
import org.fogofwarlabs.sc4j.engine.animation.instruction.*;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.StandardSlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests the visual state of an entity kind as columns of its pool: the visual type that resets or keeps the animation, starting with a cleared
 * or a kept call stack, typed or raw, stopping, the wait countdown, the writers of every animation value with raw values, the pool membership,
 * slot reuse, a state snapshot round trip of animated units and the visual state of a pool outside a game.
 */
final class VisualStateTest {
    private static final int CALL_STACK_CAPACITY = 1;
    private static final int LARGE_CALL_STACK_CAPACITY = 2;
    private static final int RETURN_POSITION = 2;
    private static final int RAW_SET = 0x0301;
    private static final int RAW_KIND = 0x0B;
    private static final int RAW_PROGRAM = 0x1234;
    private static final int RAW_POSITION = 0x01A0;
    private static final int RAW_WAIT = 2;
    private static final int INSTRUCTION_LIMIT = 100;
    private static final int SHOWN_FRAME = 3;
    private static final int SNAPSHOT_TICK = 5;
    private static final int TICK_COUNT = 12;
    private static final int OUTSIDE_POOL_CAPACITY = 2;
    private static final @NotNull AnimationServices NO_SERVICES = new AnimationServices.Builder().build();

    private static @NotNull AnimationScenario createScenario() {
        return new AnimationScenario(AnimationScenario.createProgram(List.of(new ShowFrame(SHOWN_FRAME), new Wait(2), End.INSTANCE)),
                                     NO_SERVICES, CALL_STACK_CAPACITY);
    }

    @Test
    void set_visual_type_should_reset_the_frame_and_the_animation() {
        AnimationScenario scenario = createScenario();
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        AnimationRunner runner = new AnimationRunner(NO_SERVICES, new PcgRandom(AnimationScenario.SEED, PcgRandom.DEFAULT_STREAM), INSTRUCTION_LIMIT);

        state.setVisualType(unit, scenario.getVisualType());
        runner.start(state, unit, scenario.getSet(), AnimationKind.IDLE);
        runner.update(state, unit);

        Assertions.assertSame(scenario.getVisualType(), state.getVisualType(unit));
        Assertions.assertEquals(SHOWN_FRAME, state.getFrame(unit));
        Assertions.assertSame(scenario.getSet(), state.getAnimationSet(unit));
        Assertions.assertSame(AnimationKind.IDLE, state.getAnimationKind(unit));
        Assertions.assertSame(scenario.getProgram(), state.getProgram(unit));
        Assertions.assertEquals(2, state.getPosition(unit));
        Assertions.assertEquals(1, state.getWait(unit));
        Assertions.assertTrue(state.isRunning(unit));

        state.setVisualType(unit, scenario.getOtherVisualType());

        Assertions.assertSame(scenario.getOtherVisualType(), state.getVisualType(unit));
        Assertions.assertEquals(0, state.getFrame(unit));
        Assertions.assertNull(state.getAnimationSet(unit));
        Assertions.assertNull(state.getAnimationKind(unit));
        Assertions.assertNull(state.getProgram(unit));
        Assertions.assertEquals(0, state.getPosition(unit));
        Assertions.assertEquals(0, state.getWait(unit));
        Assertions.assertFalse(state.isRunning(unit));

        state.setVisualType(unit, null);

        Assertions.assertNull(state.getVisualType(unit));
    }

    @Test
    void set_visual_type_keeping_animation_should_keep_the_frame_and_the_animation() {
        AnimationScenario scenario = createScenario();
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);

        state.setVisualType(unit, scenario.getVisualType());
        state.setFrame(unit, SHOWN_FRAME);
        state.start(unit, scenario.getSet(), AnimationKind.IDLE, scenario.getProgram(), 1);
        state.setVisualTypeKeepingAnimation(unit, scenario.getOtherVisualType());

        Assertions.assertSame(scenario.getOtherVisualType(), state.getVisualType(unit));
        Assertions.assertEquals(SHOWN_FRAME, state.getFrame(unit));
        Assertions.assertSame(AnimationKind.IDLE, state.getAnimationKind(unit));
        Assertions.assertSame(scenario.getProgram(), state.getProgram(unit));
        Assertions.assertEquals(1, state.getPosition(unit));
        Assertions.assertTrue(state.isRunning(unit));
    }

    @Test
    void start_keeping_call_stack_should_keep_its_depth_and_entries() {
        AnimationProgram program = AnimationScenario.createProgram(List.of(new ShowFrame(SHOWN_FRAME), new Wait(2), End.INSTANCE));
        AnimationScenario scenario = new AnimationScenario(program, NO_SERVICES, LARGE_CALL_STACK_CAPACITY);
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);

        state.setVisualType(unit, scenario.getVisualType());
        state.setCallEntry(unit, 0, RETURN_POSITION);
        state.setCallDepth(unit, 1);
        state.setWait(unit, RAW_WAIT);
        state.startKeepingCallStack(unit, scenario.getSet(), AnimationKind.IDLE, program, 1);

        Assertions.assertEquals(1, state.getPosition(unit));
        Assertions.assertEquals(0, state.getWait(unit));
        Assertions.assertTrue(state.isRunning(unit));
        Assertions.assertEquals(1, state.getCallDepth(unit));
        Assertions.assertEquals(RETURN_POSITION, state.getCallEntry(unit, 0));

        state.start(unit, scenario.getSet(), AnimationKind.IDLE, program, 0);

        Assertions.assertEquals(0, state.getCallDepth(unit));
    }

    @Test
    void start_raw_should_set_the_values_as_they_are_and_keep_or_clear_the_call_stack() {
        AnimationProgram program = AnimationScenario.createProgram(List.of(new ShowFrame(SHOWN_FRAME), new Wait(2), End.INSTANCE));
        AnimationScenario scenario = new AnimationScenario(program, NO_SERVICES, LARGE_CALL_STACK_CAPACITY);
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);

        state.setCallEntry(unit, 0, RETURN_POSITION);
        state.setCallDepth(unit, 1);
        state.setWait(unit, RAW_WAIT);
        state.startRaw(unit, RAW_SET, RAW_KIND, RAW_PROGRAM, RAW_POSITION, true);

        Assertions.assertEquals(RAW_SET, state.getRawAnimationSet(unit));
        Assertions.assertEquals(RAW_KIND, state.getRawAnimationKind(unit));
        Assertions.assertEquals(RAW_PROGRAM, state.getRawProgram(unit));
        Assertions.assertEquals(RAW_POSITION, state.getPosition(unit));
        Assertions.assertEquals(0, state.getWait(unit));
        Assertions.assertTrue(state.isRunning(unit));
        Assertions.assertEquals(1, state.getCallDepth(unit));
        Assertions.assertEquals(RETURN_POSITION, state.getCallEntry(unit, 0));

        state.startRaw(unit, TypeRegistry.NO_INDEX, RAW_KIND, RAW_PROGRAM, 0, false);

        Assertions.assertNull(state.getAnimationSet(unit));
        Assertions.assertEquals(0, state.getPosition(unit));
        Assertions.assertEquals(0, state.getCallDepth(unit));
    }

    @Test
    void count_down_should_count_only_a_waiting_running_entity_down() {
        AnimationScenario scenario = createScenario();
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        Unit other = scenario.spawnUnit(0, 0);

        state.start(unit, scenario.getSet(), AnimationKind.IDLE, scenario.getProgram(), 0);

        Assertions.assertFalse(state.countDown(unit));

        state.setWait(unit, RAW_WAIT);

        Assertions.assertTrue(state.countDown(unit));
        Assertions.assertTrue(state.countDown(unit));
        Assertions.assertEquals(0, state.getWait(unit));
        Assertions.assertFalse(state.countDown(unit));

        state.setWait(unit.getIndex(), -1);

        Assertions.assertFalse(state.countDown(unit), "a timer below 0, written raw, lets the update run instructions");
        Assertions.assertEquals(-1, state.getWait(unit));

        state.setWait(other, RAW_WAIT);

        Assertions.assertFalse(state.countDown(other), "an entity that does not run its program does not count down");
        Assertions.assertEquals(RAW_WAIT, state.getWait(other));
    }

    @Test
    void writers_should_set_every_animation_value_raw() {
        AnimationScenario scenario = createScenario();
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);

        state.setRawAnimationSet(unit, RAW_SET);
        state.setRawAnimationKind(unit, RAW_KIND);
        state.setRawProgram(unit, RAW_PROGRAM);
        state.setPosition(unit, RAW_POSITION);
        state.setWait(unit, RAW_WAIT);
        state.setCallEntry(unit, 0, RAW_POSITION);
        state.setCallDepth(unit, 1);
        state.setRunning(unit, true);

        Assertions.assertEquals(RAW_SET, state.getRawAnimationSet(unit));
        Assertions.assertEquals(RAW_KIND, state.getRawAnimationKind(unit));
        Assertions.assertEquals(RAW_PROGRAM, state.getRawProgram(unit));
        Assertions.assertEquals(RAW_POSITION, state.getPosition(unit));
        Assertions.assertEquals(RAW_WAIT, state.getWait(unit));
        Assertions.assertEquals(1, state.getCallDepth(unit));
        Assertions.assertEquals(RAW_POSITION, state.getCallEntry(unit, 0));
        Assertions.assertTrue(state.isRunning(unit));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> state.getProgram(unit), "a raw program is no library index");

        state.setRunning(unit, false);

        Assertions.assertFalse(state.isRunning(unit));
        Assertions.assertEquals(RAW_POSITION, state.getPosition(unit));
    }

    @Test
    void writers_should_reject_values_out_of_range() {
        AnimationScenario scenario = createScenario();
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);

        Assertions.assertThrows(IllegalArgumentException.class, () -> state.setWait(unit, -1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> state.setCallDepth(unit, -1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> state.setCallDepth(unit, CALL_STACK_CAPACITY + 1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> state.setCallEntry(unit, -1, 0));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> state.setCallEntry(unit, CALL_STACK_CAPACITY, 0));
        Assertions.assertEquals(0, state.getWait(unit));
        Assertions.assertEquals(0, state.getCallDepth(unit));
    }

    @Test
    void start_should_set_the_animation_and_reject_a_position_outside_the_program() {
        AnimationScenario scenario = createScenario();
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        int pastTheEnd = scenario.getProgram().getLength();

        state.start(unit, scenario.getSet(), AnimationKind.IDLE, scenario.getProgram(), 1);

        Assertions.assertEquals(1, state.getPosition(unit));
        Assertions.assertEquals(0, state.getCallDepth(unit));
        Assertions.assertTrue(state.isRunning(unit));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> state.start(unit, scenario.getSet(), AnimationKind.IDLE, scenario.getProgram(), pastTheEnd));

        state.stop(unit);

        Assertions.assertFalse(state.isRunning(unit));
        Assertions.assertEquals(1, state.getPosition(unit));
    }

    @Test
    void contains_should_accept_only_the_entities_of_its_pool() {
        AnimationScenario scenario = createScenario();
        AnimationScenario other = createScenario();
        Unit unit = scenario.spawnUnit(0, 0);
        Unit otherUnit = other.spawnUnit(0, 0);

        Assertions.assertEquals(unit.getIndex(), otherUnit.getIndex());
        Assertions.assertTrue(scenario.getState().contains(unit));
        Assertions.assertFalse(scenario.getState().contains(otherUnit));
        Assertions.assertSame(scenario.getGame().getPool(Unit.KIND), scenario.getState().getPool());
    }

    @Test
    void columns_should_reset_when_a_slot_is_allocated_again() {
        AnimationScenario scenario = createScenario();
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);

        state.setVisualType(unit, scenario.getVisualType());
        state.setFrame(unit, SHOWN_FRAME);
        state.start(unit, scenario.getSet(), AnimationKind.IDLE, scenario.getProgram(), 1);
        scenario.getGame().getUnitLifecycle().remove(unit, RemovalCause.REMOVED);

        Unit reused = scenario.spawnUnit(0, 0);

        Assertions.assertSame(ColumnReset.ON_ALLOCATE, state.getColumns().getReset());
        Assertions.assertSame(unit, reused);
        Assertions.assertNull(state.getVisualType(reused));
        Assertions.assertEquals(0, state.getFrame(reused));
        Assertions.assertNull(state.getAnimationKind(reused));
        Assertions.assertFalse(state.isRunning(reused));
    }

    @Test
    void visual_columns_round_trip_through_a_state_snapshot() throws IOException {
        List<AnimationInstruction> instructions = List.of(new ShowFrame(0), new Wait(2), new ShowFrame(1), new WaitRandom(1, 3), new Call(6),
                                                          new Jump(0), new ShowFrame(2), new Wait(1), Return.INSTANCE);
        AnimationScenario scenario = new AnimationScenario(AnimationScenario.createProgram(instructions), NO_SERVICES, CALL_STACK_CAPACITY);
        Game game = scenario.getGame();
        VisualState state = scenario.getState();
        Simulation simulation = new Simulation(game);
        Unit first = scenario.spawnUnit(0, 0);
        Unit second = scenario.spawnUnit(0, 0);
        long[] hashes = new long[TICK_COUNT - SNAPSHOT_TICK];

        for (int tick = 0; tick < SNAPSHOT_TICK; tick++) {
            simulation.tick();
        }

        StateSnapshot snapshot = StateSnapshot.capture(game);
        long capturedHash = game.computeStateHash();
        int capturedFrame = state.getFrame(first);
        int capturedPosition = state.getPosition(first);
        int capturedWait = state.getWait(second);

        for (int tick = 0; tick < hashes.length; tick++) {
            simulation.tick();
            hashes[tick] = game.computeStateHash();
        }

        state.setVisualType(second, scenario.getOtherVisualType());
        snapshot.restore(game);

        Assertions.assertEquals(capturedHash, game.computeStateHash());
        Assertions.assertSame(scenario.getVisualType(), state.getVisualType(second));
        Assertions.assertSame(AnimationKind.IDLE, state.getAnimationKind(second));
        Assertions.assertTrue(state.isRunning(second));
        Assertions.assertEquals(capturedFrame, state.getFrame(first));
        Assertions.assertEquals(capturedPosition, state.getPosition(first));
        Assertions.assertEquals(capturedWait, state.getWait(second));

        for (int tick = 0; tick < hashes.length; tick++) {
            simulation.tick();

            Assertions.assertEquals(hashes[tick], game.computeStateHash(), "tick " + (SNAPSHOT_TICK + tick));
        }
    }

    @Test
    void a_pool_outside_a_game_has_a_visual_state_over_the_keys_of_its_columns() {
        AnimationScenario scenario = createScenario();
        VisualColumns columns = new VisualColumns(CALL_STACK_CAPACITY, ColumnReset.KEEP);
        EntityAllocator<Unit> sharing = new EntityAllocator<>(OUTSIDE_POOL_CAPACITY, Unit::new, StandardSlotPolicy.REUSE_RECENT, columns.getKeys());
        EntityAllocator<Unit> listed = new EntityAllocator<>(OUTSIDE_POOL_CAPACITY, Unit::new, StandardSlotPolicy.REUSE_RECENT, columns.getKeys());
        VisualState sharingState = new VisualState(sharing.getPool(), scenario.getGame().getContentDefinition(), columns);
        TypeRegistry<VisualType> visualTypes = TypeRegistry.of("visual type", List.of(scenario.getOtherVisualType()));
        VisualState listedState = new VisualState(listed.getPool(), visualTypes, AnimationLibrary.EMPTY, columns);
        Unit sharingUnit = sharing.allocate();
        Unit listedUnit = listed.allocate();

        Assertions.assertNotNull(sharingUnit);
        Assertions.assertNotNull(listedUnit);

        sharingState.setVisualType(sharingUnit, scenario.getVisualType());
        sharingState.start(sharingUnit, scenario.getSet(), AnimationKind.IDLE, scenario.getProgram(), 1);
        listedState.setVisualType(listedUnit, scenario.getOtherVisualType());
        listedState.startRaw(listedUnit, RAW_SET, RAW_KIND, RAW_PROGRAM, RAW_POSITION, false);

        Assertions.assertSame(scenario.getVisualType(), sharingState.getVisualType(sharingUnit));
        Assertions.assertSame(scenario.getProgram(), sharingState.getProgram(sharingUnit));
        Assertions.assertSame(scenario.getOtherVisualType(), listedState.getVisualType(listedUnit));
        Assertions.assertEquals(RAW_POSITION, listedState.getPosition(listedUnit));
        Assertions.assertTrue(listedState.isRunning(listedUnit));
        Assertions.assertThrows(IllegalArgumentException.class, () -> listedState.setVisualType(listedUnit, scenario.getVisualType()));

        listed.free(listedUnit);

        Assertions.assertSame(listedUnit, listed.allocate());
        Assertions.assertEquals(RAW_POSITION, listedState.getPosition(listedUnit), "kept columns hold the values of the previous use");
    }
}
