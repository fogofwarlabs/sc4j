package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.*;
import org.fogofwarlabs.sc4j.engine.animation.instruction.*;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;

/**
 * Tests running animation programs on the visual state of units: wait timing, calls and returns, the call stack through the context, the end,
 * the failure limits, random draws, instructions and effect services a game adds, successor tables, bounded updates and nested updates.
 */
final class AnimationRunnerTest {
    private static final int INSTRUCTION_LIMIT = 100;
    private static final int CALL_STACK_CAPACITY = 1;
    private static final int LARGE_CALL_STACK_CAPACITY = 2;
    /**
     * The instructions one update of the nested update programs runs: three of the outer entity and two of the other entity.
     */
    private static final int NESTED_UPDATE_INSTRUCTIONS = 5;
    private static final @NotNull AnimationServices NO_SERVICES = new AnimationServices.Builder().build();

    /**
     * A game's effect service: sums the amounts of the tally instructions and keeps the last entity that counted.
     */
    private interface TallyEffects extends AnimationService {
        void count(@NotNull Animated animated, int amount);
    }

    /**
     * The game's implementation of {@link TallyEffects}.
     */
    private static final class StandardTallyEffects implements TallyEffects {
        private @Nullable Game game;

        private @Nullable Entity lastEntity;
        private int total;

        private StandardTallyEffects() {
            this.game = null;

            this.lastEntity = null;
            this.total      = 0;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.game = game;
        }

        @Override
        public void count(@NotNull Animated animated, int amount) {
            this.lastEntity = animated.getEntity();
            this.total += amount;
        }
    }

    /**
     * A game's instruction that counts its amount through {@link TallyEffects}.
     */
    private static final class Tally extends AnimationInstruction {
        private final int amount;

        private Tally(int amount) {
            this.amount = amount;
        }

        @Override
        public @NotNull AnimationStep execute(@NotNull AnimationContext context) {
            context.require(TallyEffects.class).count(context.getAnimated(), this.amount);

            return AnimationStep.CONTINUE;
        }
    }

    /**
     * A game's instruction with single-slot call semantics: it replaces the call stack with the next position and jumps.
     */
    private static final class SlotCall extends AnimationInstruction {
        private final int targetPosition;

        private SlotCall(int targetPosition) {
            this.targetPosition = targetPosition;
        }

        @Override
        public @NotNull AnimationStep execute(@NotNull AnimationContext context) {
            CallStack stack = context.getCallStack();

            stack.clear();
            stack.push(context.getProgram().getNextPosition(context.getPosition()));
            context.jump(this.targetPosition);

            return AnimationStep.CONTINUE;
        }
    }

    /**
     * A game's instruction that returns to the bottom call stack entry without popping it.
     */
    private static final class SlotReturn extends AnimationInstruction {
        @Override
        public @NotNull AnimationStep execute(@NotNull AnimationContext context) {
            context.jump(context.getCallStack().get(0));

            return AnimationStep.CONTINUE;
        }
    }

    /**
     * A game's instruction that shows the frame after the frame its entity shows.
     */
    private static final class ShowNextFrame extends AnimationInstruction {
        @Override
        public @NotNull AnimationStep execute(@NotNull AnimationContext context) {
            Animated animated = context.getAnimated();

            animated.showFrame(animated.getFrame() + 1);

            return AnimationStep.CONTINUE;
        }
    }

    /**
     * A test instruction that hands the context to an inspection.
     */
    private static final class InspectContext extends AnimationInstruction {
        private final @NotNull Consumer<@NotNull AnimationContext> inspection;

        private InspectContext(@NotNull Consumer<@NotNull AnimationContext> inspection) {
            this.inspection = inspection;
        }

        @Override
        public @NotNull AnimationStep execute(@NotNull AnimationContext context) {
            this.inspection.accept(context);

            return AnimationStep.CONTINUE;
        }
    }

    /**
     * A game's instruction that updates the animation of another entity from inside an update: with the context's budget, or with the runner's
     * own update that shares the budget of the enclosing update.
     */
    private static final class UpdateOther extends AnimationInstruction {
        private final @NotNull AnimationRunner runner;
        private final boolean contextBudget;

        private @Nullable VisualState state;
        private @Nullable Entity other;

        private UpdateOther(@NotNull AnimationRunner runner, boolean contextBudget) {
            this.runner        = runner;
            this.contextBudget = contextBudget;

            this.state = null;
            this.other = null;
        }

        private void setOther(@NotNull VisualState state, @NotNull Entity other) {
            this.state = state;
            this.other = other;
        }

        @Override
        public @NotNull AnimationStep execute(@NotNull AnimationContext context) {
            VisualState otherState = this.state;
            Entity otherEntity = this.other;

            if (otherState == null || otherEntity == null) {
                throw Exceptions.newIllegalStateException("The other entity is not set.");
            }

            if (this.contextBudget) {
                this.runner.update(otherState, otherEntity, context.getInstructionBudget());
            } else {
                this.runner.update(otherState, otherEntity);
            }

            return AnimationStep.CONTINUE;
        }
    }

    private static @NotNull AnimationScenario createScenario(@NotNull List<@NotNull AnimationInstruction> instructions) {
        return new AnimationScenario(AnimationScenario.createProgram(instructions), NO_SERVICES, CALL_STACK_CAPACITY);
    }

    private static @NotNull AnimationRunner createRunner(@NotNull AnimationServices services, int instructionLimit) {
        return new AnimationRunner(services, new PcgRandom(AnimationScenario.SEED, PcgRandom.DEFAULT_STREAM), instructionLimit);
    }

    private static void start(@NotNull AnimationRunner runner, @NotNull AnimationScenario scenario, @NotNull Unit unit) {
        Assertions.assertTrue(runner.start(scenario.getState(), unit, scenario.getSet(), AnimationKind.IDLE));
    }

    /**
     * Checks the call stack of a context with the capacity {@link #LARGE_CALL_STACK_CAPACITY} and leaves the position {@code 6} on it.
     */
    private static void inspectCallStack(@NotNull AnimationContext context) {
        CallStack stack = context.getCallStack();

        Assertions.assertEquals(LARGE_CALL_STACK_CAPACITY, stack.getCapacity());
        Assertions.assertEquals(0, stack.getDepth());
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> stack.get(0));
        Assertions.assertThrows(IllegalStateException.class, stack::pop);

        stack.push(5);
        stack.push(7);

        Assertions.assertEquals(2, stack.getDepth());
        Assertions.assertEquals(5, stack.get(0));
        Assertions.assertEquals(7, stack.get(1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> stack.get(2));
        Assertions.assertThrows(IllegalStateException.class, () -> stack.push(9));
        Assertions.assertEquals(7, stack.pop());
        Assertions.assertEquals(1, stack.getDepth());

        stack.push(8);
        stack.clear();

        Assertions.assertEquals(0, stack.getDepth());

        stack.push(6);
    }

    @Test
    void update_should_resume_in_the_update_wait_ticks_later() {
        AnimationScenario scenario = createScenario(List.of(new ShowFrame(1), new Wait(3), new ShowFrame(2), End.INSTANCE));
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);
        int[] frames = new int[5];

        start(runner, scenario, unit);

        for (int update = 0; update < frames.length; update++) {
            runner.update(state, unit);
            frames[update] = state.getFrame(unit);
        }

        Assertions.assertArrayEquals(new int[]{1, 1, 1, 2, 2}, frames);
        Assertions.assertFalse(state.isRunning(unit));
        Assertions.assertEquals(4, state.getPosition(unit));
    }

    @Test
    void call_and_return_should_resume_after_the_call() {
        AnimationScenario scenario = createScenario(List.of(new Call(4), new ShowFrame(2), new Wait(1), new Jump(0), new ShowFrame(1), new Wait(1),
                                                            Return.INSTANCE));
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);

        start(runner, scenario, unit);
        runner.update(state, unit);

        Assertions.assertEquals(1, state.getFrame(unit));
        Assertions.assertEquals(1, state.getCallDepth(unit));
        Assertions.assertEquals(1, state.getCallEntry(unit, 0));

        runner.update(state, unit);

        Assertions.assertEquals(2, state.getFrame(unit));
        Assertions.assertEquals(0, state.getCallDepth(unit));
    }

    @Test
    void call_should_fail_when_the_call_stack_is_full() {
        AnimationScenario scenario = createScenario(List.of(new Call(1), new Call(0)));
        Unit unit = scenario.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);

        start(runner, scenario, unit);

        Assertions.assertThrows(IllegalStateException.class, () -> runner.update(scenario.getState(), unit));
    }

    @Test
    void return_should_fail_when_the_call_stack_is_empty() {
        AnimationScenario scenario = createScenario(List.of(Return.INSTANCE));
        Unit unit = scenario.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);

        start(runner, scenario, unit);

        Assertions.assertThrows(IllegalStateException.class, () -> runner.update(scenario.getState(), unit));
    }

    @Test
    void call_stack_of_the_context_pushes_pops_and_clears_the_entity_entries() {
        List<AnimationInstruction> instructions = List.of(new InspectContext(AnimationRunnerTest::inspectCallStack), new Wait(1), End.INSTANCE);
        AnimationScenario scenario = new AnimationScenario(AnimationScenario.createProgram(instructions), NO_SERVICES, LARGE_CALL_STACK_CAPACITY);
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        Unit other = scenario.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);

        start(runner, scenario, unit);
        start(runner, scenario, other);
        runner.update(state, unit);

        Assertions.assertEquals(1, state.getCallDepth(unit));
        Assertions.assertEquals(6, state.getCallEntry(unit, 0));
        Assertions.assertEquals(0, state.getCallDepth(other));
    }

    @Test
    void update_should_fail_at_the_instruction_limit_and_past_the_end() {
        AnimationScenario looping = createScenario(List.of(new ShowFrame(0), new Jump(0)));
        AnimationScenario falling = createScenario(List.of(new ShowFrame(0)));
        Unit loopingUnit = looping.spawnUnit(0, 0);
        Unit fallingUnit = falling.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);

        start(runner, looping, loopingUnit);
        start(runner, falling, fallingUnit);

        Assertions.assertThrows(InstructionBudgetExhaustedException.class, () -> runner.update(looping.getState(), loopingUnit));
        Assertions.assertEquals(0, looping.getState().getPosition(loopingUnit));
        Assertions.assertThrows(IllegalStateException.class, () -> runner.update(falling.getState(), fallingUnit));
    }

    @Test
    void random_instructions_draw_once_each() {
        AnimationScenario scenario = createScenario(List.of(new RandomJump(0, 0), new RandomJump(RandomJump.CHANCE_RANGE, 2), new ShowFrame(0),
                                                            new WaitRandom(2, 5), End.INSTANCE));
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        PcgRandom random = new PcgRandom(AnimationScenario.SEED, PcgRandom.DEFAULT_STREAM);
        AnimationRunner runner = new AnimationRunner(NO_SERVICES, random, INSTRUCTION_LIMIT);

        start(runner, scenario, unit);
        random.setActive(true);
        runner.update(state, unit);

        int wait = state.getWait(unit);
        PcgRandom expected = new PcgRandom(AnimationScenario.SEED, PcgRandom.DEFAULT_STREAM);

        expected.setActive(true);
        expected.next();
        expected.next();
        expected.next();

        Assertions.assertEquals(expected.saveState(), random.saveState());
        Assertions.assertTrue(wait >= 1 && wait <= 4, () -> "wait timer " + wait);
        Assertions.assertEquals(4, state.getPosition(unit));
    }

    @Test
    void game_instructions_use_the_call_stack_and_the_animated_entity_through_the_context() {
        AnimationScenario scenario = createScenario(List.of(new ShowFrame(4), new SlotCall(5), new SlotCall(5), new Wait(1), End.INSTANCE,
                                                            new ShowNextFrame(), new SlotReturn()));
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);

        start(runner, scenario, unit);
        runner.update(state, unit);

        Assertions.assertEquals(6, state.getFrame(unit));
        Assertions.assertEquals(1, state.getCallDepth(unit));
        Assertions.assertEquals(3, state.getCallEntry(unit, 0));
        Assertions.assertEquals(4, state.getPosition(unit));
    }

    @Test
    void game_instructions_reach_the_game_effect_services_through_the_context() {
        StandardTallyEffects tally = new StandardTallyEffects();
        AnimationServices services = new AnimationServices.Builder().add(TallyEffects.class, tally).build();
        AnimationProgram program = AnimationScenario.createProgram(List.of(new Tally(2), new Tally(3), new Wait(1), End.INSTANCE));
        AnimationScenario scenario = new AnimationScenario(program, services, CALL_STACK_CAPACITY);
        Unit unit = scenario.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(services, INSTRUCTION_LIMIT);

        start(runner, scenario, unit);
        runner.update(scenario.getState(), unit);

        Assertions.assertSame(scenario.getGame(), tally.game);
        Assertions.assertSame(unit, tally.lastEntity);
        Assertions.assertEquals(5, tally.total);
    }

    @Test
    void require_should_fail_when_the_game_has_no_such_effect_service() {
        AnimationScenario tallying = createScenario(List.of(new Tally(1), End.INSTANCE));
        AnimationScenario sounding = createScenario(List.of(new PlaySound(new SoundType(ContentId.of("test", "click"))), End.INSTANCE));
        Unit tallyingUnit = tallying.spawnUnit(0, 0);
        Unit soundingUnit = sounding.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);

        start(runner, tallying, tallyingUnit);
        start(runner, sounding, soundingUnit);

        Assertions.assertThrows(IllegalStateException.class, () -> runner.update(tallying.getState(), tallyingUnit));
        Assertions.assertThrows(IllegalStateException.class, () -> runner.update(sounding.getState(), soundingUnit));
    }

    @Test
    void update_should_go_on_at_the_successor_table_positions() {
        AnimationProgram program = new AnimationProgram(ContentId.of("test", "native"),
                                                        List.of(new ShowFrame(1), new ShowFrame(9), new Wait(1), End.INSTANCE),
                                                        List.of(), new int[]{2, 3, 3, 4});
        AnimationScenario scenario = new AnimationScenario(program, NO_SERVICES, CALL_STACK_CAPACITY);
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);

        start(runner, scenario, unit);
        runner.update(state, unit);

        Assertions.assertEquals(1, state.getFrame(unit));
        Assertions.assertEquals(3, state.getPosition(unit));
        Assertions.assertTrue(state.isRunning(unit));
    }

    @Test
    void bounded_update_should_store_each_position_and_fail_before_the_instruction_past_its_budget() {
        AnimationScenario scenario = createScenario(List.of(new ShowFrame(1), new ShowFrame(2), new Wait(1), End.INSTANCE));
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);
        InstructionBudget budget = new InstructionBudget(2);

        start(runner, scenario, unit);

        InstructionBudgetExhaustedException failure = Assertions.assertThrows(InstructionBudgetExhaustedException.class,
                                                                              () -> runner.update(state, unit, budget));

        Assertions.assertEquals(unit.getIndex(), failure.getIndex());
        Assertions.assertEquals(2, failure.getPosition());
        Assertions.assertEquals(2, state.getPosition(unit));
        Assertions.assertEquals(2, state.getFrame(unit));
        Assertions.assertEquals(0, budget.getRemaining());

        budget.reset(1);
        runner.update(state, unit, budget);

        Assertions.assertEquals(3, state.getPosition(unit));
        Assertions.assertEquals(0, budget.getRemaining());
    }

    @Test
    void nested_updates_keep_their_own_positions_and_share_the_budget() {
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);
        UpdateOther updateOther = new UpdateOther(runner, true);
        AnimationScenario scenario = createScenario(List.of(updateOther, new ShowFrame(3), new Wait(1), End.INSTANCE));
        VisualState state = scenario.getState();
        Unit unit = scenario.spawnUnit(0, 0);
        Unit other = scenario.spawnUnit(0, 0);
        InstructionBudget budget = new InstructionBudget(INSTRUCTION_LIMIT);

        updateOther.setOther(state, other);
        start(runner, scenario, unit);
        state.start(other, scenario.getSet(), AnimationKind.IDLE, scenario.getProgram(), 1);
        runner.update(state, unit, budget);

        Assertions.assertEquals(3, state.getFrame(unit));
        Assertions.assertEquals(3, state.getFrame(other));
        Assertions.assertEquals(3, state.getPosition(unit));
        Assertions.assertEquals(3, state.getPosition(other));
        Assertions.assertEquals(INSTRUCTION_LIMIT - NESTED_UPDATE_INSTRUCTIONS, budget.getRemaining());
    }

    @Test
    void nested_update_should_share_the_budget_of_the_outer_update() {
        AnimationRunner exactRunner = createRunner(NO_SERVICES, NESTED_UPDATE_INSTRUCTIONS);
        AnimationRunner limitedRunner = createRunner(NO_SERVICES, NESTED_UPDATE_INSTRUCTIONS - 1);
        UpdateOther exactUpdate = new UpdateOther(exactRunner, false);
        UpdateOther limitedUpdate = new UpdateOther(limitedRunner, false);
        AnimationScenario exactScenario = createScenario(List.of(exactUpdate, new ShowFrame(3), new Wait(1), End.INSTANCE));
        AnimationScenario limitedScenario = createScenario(List.of(limitedUpdate, new ShowFrame(3), new Wait(1), End.INSTANCE));
        Unit exactUnit = exactScenario.spawnUnit(0, 0);
        Unit exactOther = exactScenario.spawnUnit(0, 0);
        Unit limitedUnit = limitedScenario.spawnUnit(0, 0);
        Unit limitedOther = limitedScenario.spawnUnit(0, 0);
        VisualState exactState = exactScenario.getState();
        VisualState limitedState = limitedScenario.getState();

        exactUpdate.setOther(exactState, exactOther);
        limitedUpdate.setOther(limitedState, limitedOther);

        for (int update = 0; update < 2; update++) {
            start(exactRunner, exactScenario, exactUnit);
            exactState.start(exactOther, exactScenario.getSet(), AnimationKind.IDLE, exactScenario.getProgram(), 1);
            exactRunner.update(exactState, exactUnit);

            Assertions.assertEquals(3, exactState.getPosition(exactUnit));
            Assertions.assertEquals(3, exactState.getPosition(exactOther));
        }

        start(limitedRunner, limitedScenario, limitedUnit);
        limitedState.start(limitedOther, limitedScenario.getSet(), AnimationKind.IDLE, limitedScenario.getProgram(), 1);

        InstructionBudgetExhaustedException failure = Assertions.assertThrows(InstructionBudgetExhaustedException.class,
                                                                              () -> limitedRunner.update(limitedState, limitedUnit));

        Assertions.assertEquals(limitedUnit.getIndex(), failure.getIndex());
        Assertions.assertEquals(2, failure.getPosition());
        Assertions.assertEquals(3, limitedState.getPosition(limitedOther));
    }

    @Test
    void start_should_report_a_kind_the_set_does_not_have() {
        AnimationScenario scenario = createScenario(List.of(End.INSTANCE));
        Unit unit = scenario.spawnUnit(0, 0);
        AnimationRunner runner = createRunner(NO_SERVICES, INSTRUCTION_LIMIT);
        AnimationSet empty = new AnimationSet.Builder(ContentId.of("test", "empty")).build();

        start(runner, scenario, unit);

        Assertions.assertFalse(runner.start(scenario.getState(), unit, empty, AnimationKind.IDLE));
        Assertions.assertFalse(runner.start(scenario.getState(), unit, scenario.getSet(), AnimationKind.WALK));
        Assertions.assertTrue(scenario.getState().isRunning(unit));
        Assertions.assertSame(AnimationKind.IDLE, scenario.getState().getAnimationKind(unit));
    }
}
