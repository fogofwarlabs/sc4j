package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.animation.AnimationScenario;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.animation.instruction.End;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests a game's own interpreter on the engine visual columns: a small interpreter of a byte script addressed by byte offset runs in place of
 * the engine runner, with raw program and kind values, a call stack of byte offsets that its starts keep, a visual type change that keeps the
 * animation and columns that keep their values when a slot is allocated again.
 */
final class AnimationInterpreterTest {
    private static final int SHOW = 1;
    private static final int PAUSE = 2;
    private static final int CALL = 3;
    private static final int RETURN = 4;
    private static final int GOTO = 5;
    private static final int END = 6;

    private static final int IDLE_OFFSET = 0;
    private static final int IDLE_PAUSE_END = 4;
    private static final int WALK_OFFSET = 6;
    private static final int RETURN_OFFSET = 8;
    private static final int END_NEXT_OFFSET = 11;
    private static final int CALLED_OFFSET = 12;
    private static final int CALLED_PAUSE_END = 16;

    private static final int IDLE_FRAME = 7;
    private static final int CALLED_FRAME = 8;
    private static final int END_FRAME = 9;
    private static final int IDLE_PAUSE = 2;

    /**
     * The script: the idle entry shows its frame and pauses in a loop; the walk entry calls a routine that shows a frame and pauses once, then
     * shows a last frame and ends.
     */
    private static final byte @NotNull [] SCRIPT = {SHOW, IDLE_FRAME, PAUSE, IDLE_PAUSE, GOTO, IDLE_OFFSET,
                                                    CALL, CALLED_OFFSET, SHOW, END_FRAME, END, 0,
                                                    SHOW, CALLED_FRAME, PAUSE, 1, RETURN};

    /**
     * The program identity the interpreter keeps in the program column, no index of the animation library.
     */
    private static final int SCRIPT_ID = 0x5C;
    private static final int IDLE_CODE = 0x00;
    private static final int WALK_CODE = 0x0B;

    private static final int CALL_STACK_CAPACITY = 2;
    private static final int INSTRUCTION_LIMIT = 64;

    /**
     * Runs {@link #SCRIPT} by byte offset on the engine columns: the program column holds {@link #SCRIPT_ID}, the kind column the script's own
     * animation code, the position and the call stack byte offsets. A start keeps the call stack, and an update keeps the offset in a local until
     * it pauses or ends.
     */
    private static final class ScriptInterpreter implements AnimationInterpreter {
        private final int instructionLimit;

        private ScriptInterpreter(int instructionLimit) {
            this.instructionLimit = instructionLimit;
        }

        @Override
        public int getInstructionLimit() {
            return this.instructionLimit;
        }

        @Override
        public boolean start(@NotNull VisualState state, @NotNull Entity entity, @NotNull AnimationSet set, @NotNull AnimationKind kind) {
            boolean walk = kind == AnimationKind.WALK;

            if (!walk && kind != AnimationKind.IDLE) {
                return false;
            }

            state.setRawProgram(entity, SCRIPT_ID);
            state.setRawAnimationKind(entity, walk ? WALK_CODE : IDLE_CODE);
            state.setPosition(entity, walk ? WALK_OFFSET : IDLE_OFFSET);
            state.setWait(entity, 0);
            state.setRunning(entity, true);

            return true;
        }

        @Override
        public boolean update(@NotNull VisualState state, @NotNull Entity entity) {
            if (!state.isRunning(entity)) {
                return true;
            }

            int wait = state.getWait(entity);

            if (wait > 0) {
                state.setWait(entity, wait - 1);

                return true;
            }

            int offset = state.getPosition(entity);

            for (int count = 0; count < this.instructionLimit; count++) {
                int operand = offset + 1 < SCRIPT.length ? SCRIPT[offset + 1] : 0;

                switch (SCRIPT[offset]) {
                    case SHOW -> {
                        state.setFrame(entity, operand);

                        offset += 2;
                    }
                    case PAUSE -> {
                        state.setWait(entity, operand - 1);
                        state.setPosition(entity, offset + 2);

                        return true;
                    }
                    case CALL -> {
                        int depth = state.getCallDepth(entity);

                        state.setCallEntry(entity, depth, offset + 2);
                        state.setCallDepth(entity, depth + 1);

                        offset = operand;
                    }
                    case RETURN -> {
                        int depth = state.getCallDepth(entity) - 1;

                        state.setCallDepth(entity, depth);

                        offset = state.getCallEntry(entity, depth);
                    }
                    case GOTO -> offset = operand;
                    default -> {
                        state.setPosition(entity, offset + 1);
                        state.setRunning(entity, false);

                        return false;
                    }
                }
            }

            throw InstructionBudgetExhaustedException.create(entity.getIndex(), offset);
        }
    }

    /**
     * Binds the units to the visual the test shows and selects no animation; the columns keep their values when a slot is allocated again, and
     * a visual type change keeps the animation.
     */
    private static final class ScriptBinding implements VisualBinding<Unit> {
        private @Nullable VisualType shown;

        private ScriptBinding() {
            this.shown = null;
        }

        private void show(@Nullable VisualType shown) {
            this.shown = shown;
        }

        @Override
        public @NotNull EntityKind<Unit> getKind() {
            return Unit.KIND;
        }

        @Override
        public @NotNull ColumnReset getColumnReset() {
            return ColumnReset.KEEP;
        }

        @Override
        public boolean isAnimationKeptOnVisualChange() {
            return true;
        }

        @Override
        public @Nullable VisualType findVisualType(@NotNull Unit entity) {
            return this.shown;
        }

        @Override
        public @Nullable AnimationKind selectAnimation(@NotNull Unit entity) {
            return null;
        }
    }

    @Test
    void a_byte_offset_interpreter_runs_on_the_engine_columns_in_place_of_the_engine_runner() {
        ScriptBinding binding = new ScriptBinding();
        ScriptInterpreter interpreter = new ScriptInterpreter(INSTRUCTION_LIMIT);
        StandardAnimationSystem.Builder animations = new StandardAnimationSystem.Builder().addBinding(binding)
                                                                                          .setInterpreter((game, services, limit) -> interpreter)
                                                                                          .setCallStackCapacity(CALL_STACK_CAPACITY);
        AnimationScenario scenario = new AnimationScenario(AnimationScenario.createProgram(List.of(End.INSTANCE)), animations);
        AnimationSystem system = scenario.getGame().getSystem(AnimationSystem.KEY);
        VisualState state = scenario.getState();
        Simulation simulation = new Simulation(scenario.getGame());
        Unit unit = scenario.spawnUnit(0, 0);

        binding.show(scenario.getVisualType());
        simulation.tick();

        Assertions.assertSame(ColumnReset.KEEP, state.getColumns().getReset());
        Assertions.assertSame(scenario.getVisualType(), state.getVisualType(unit));
        Assertions.assertTrue(system.play(unit, AnimationKind.IDLE));
        Assertions.assertEquals(SCRIPT_ID, state.getRawProgram(unit));
        Assertions.assertEquals(IDLE_CODE, state.getRawAnimationKind(unit));

        simulation.tick();

        Assertions.assertEquals(IDLE_FRAME, state.getFrame(unit));
        Assertions.assertEquals(IDLE_PAUSE_END, state.getPosition(unit));
        Assertions.assertEquals(IDLE_PAUSE - 1, state.getWait(unit));

        binding.show(scenario.getOtherVisualType());
        simulation.tick();

        Assertions.assertSame(scenario.getOtherVisualType(), state.getVisualType(unit), "the visual type changes");
        Assertions.assertEquals(IDLE_FRAME, state.getFrame(unit), "the change keeps the frame");
        Assertions.assertEquals(IDLE_PAUSE_END, state.getPosition(unit), "the change keeps the animation");
        Assertions.assertEquals(0, state.getWait(unit));
        Assertions.assertTrue(state.isRunning(unit));

        Assertions.assertTrue(system.play(unit, AnimationKind.WALK));

        simulation.tick();

        Assertions.assertEquals(WALK_CODE, state.getRawAnimationKind(unit));
        Assertions.assertEquals(CALLED_FRAME, state.getFrame(unit));
        Assertions.assertEquals(CALLED_PAUSE_END, state.getPosition(unit));
        Assertions.assertEquals(1, state.getCallDepth(unit));
        Assertions.assertEquals(RETURN_OFFSET, state.getCallEntry(unit, 0));

        Assertions.assertTrue(system.play(unit, AnimationKind.IDLE));
        Assertions.assertEquals(IDLE_OFFSET, state.getPosition(unit));
        Assertions.assertEquals(1, state.getCallDepth(unit), "the start keeps the call stack");
        Assertions.assertTrue(system.play(unit, AnimationKind.WALK));

        simulation.tick();
        simulation.tick();

        Assertions.assertEquals(END_FRAME, state.getFrame(unit));
        Assertions.assertEquals(END_NEXT_OFFSET, state.getPosition(unit));
        Assertions.assertEquals(1, state.getCallDepth(unit));
        Assertions.assertEquals(RETURN_OFFSET, state.getCallEntry(unit, 0));
        Assertions.assertFalse(system.isPlaying(unit));

        scenario.getGame().getUnitLifecycle().remove(unit, RemovalCause.REMOVED);

        Unit reused = scenario.spawnUnit(0, 0);

        Assertions.assertSame(unit, reused);
        Assertions.assertEquals(END_FRAME, state.getFrame(reused), "the slot keeps its values until the game initializes it");
        Assertions.assertEquals(SCRIPT_ID, state.getRawProgram(reused));
        Assertions.assertEquals(WALK_CODE, state.getRawAnimationKind(reused));
        Assertions.assertEquals(END_NEXT_OFFSET, state.getPosition(reused));
        Assertions.assertEquals(1, state.getCallDepth(reused));
    }
}
