package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.*;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs the animation programs of the content's animation library on the visual components of a game ({@link VisualState}), the engine default
 * {@link AnimationInterpreter}: starts animations and updates entities one at a time, with reused {@link AnimationContext}s
 * ({@link ContextStack}), so running allocates nothing. The context of an update holds the entity and its state, so no instruction looks them up.
 * <p>
 * An update of an entity that runs its program does exactly one of these:
 * <ul>
 *     <li>with a wait timer above {@code 0}, counts it down by one and runs no instruction ({@link VisualState#countDown});</li>
 *     <li>otherwise runs instructions from the stored position, each going on at the program's next position
 *     ({@link AnimationProgram#getNextPosition}) unless it jumps, until one returns {@link AnimationStep#WAIT} (the timer becomes the
 *     instruction's ticks minus one and the position the next one) or {@link AnimationStep#END} (the entity stops running, the position is the
 *     one after the instruction).</li>
 * </ul>
 * So a {@code Wait} of {@code n} ticks lets the program go on in the {@code n}-th update after the one that ran it.
 * <p>
 * An instruction may start a nested update of another entity, or of the same one, on the same runner, for example when it launches a projectile
 * whose first animation runs at once: each nesting level has its own context, and the outer update goes on from its own position when the
 * nested one returns.
 * <p>
 * The run budget stays inside the runner: an outer update takes each instruction from the runner's budget of {@link #getInstructionLimit()}
 * instructions, and a nested update shares the budget of the update that started it, so the whole update stays within one limit. A caller with
 * a budget of its own passes it ({@link #update(VisualState, Entity, InstructionBudget)}). The position of each instruction is stored before it
 * runs, so that nested updates see where the entity is and a failure leaves the position at the failing instruction; a used-up budget fails
 * with an {@link InstructionBudgetExhaustedException} before the instruction runs.
 * <p>
 * Determinism contract: instructions run in program order and draw only from the game generator; the runner itself draws nothing. An update
 * that runs past the end of its program fails with an {@link IllegalStateException}; the stored wait timer is then the one before the update,
 * while call stack changes and what the instructions did to the game remain.
 */
public final class AnimationRunner implements AnimationInterpreter {
    /**
     * The default number of instructions one update may run, the nested updates its instructions start included.
     */
    public static final int DEFAULT_INSTRUCTION_LIMIT = 65_536;
    /**
     * The factory of the engine runner, the default interpreter of the {@link StandardAnimationSystem}: it creates an {@link AnimationRunner}
     * instance for the animation system of one game, drawing from the game generator.
     */
    public static final @NotNull AnimationInterpreter.Factory FACTORY = AnimationRunner::create;

    /**
     * The context of one nesting level of a runner: the running animation of the entity being updated at that level. It is the
     * {@link Animated} entity and the {@link CallStack} of its update too.
     */
    private static final class RunnerContext implements AnimationContext, Animated, CallStack {
        private final @NotNull AnimationRunner runner;

        private @Nullable VisualState state;
        private @Nullable Entity entity;
        private int index;
        private @Nullable AnimationProgram program;
        private @Nullable InstructionBudget budget;

        private int position;
        private int nextPosition;
        private int waitTicks;

        private RunnerContext(@NotNull AnimationRunner runner) {
            this.runner = runner;

            this.state   = null;
            this.entity  = null;
            this.index   = 0;
            this.program = null;
            this.budget  = null;

            this.position     = 0;
            this.nextPosition = 0;
            this.waitTicks    = 1;
        }

        private void enter(@NotNull VisualState state, @NotNull Entity entity, @NotNull AnimationProgram program, @NotNull InstructionBudget budget) {
            this.state   = state;
            this.entity  = entity;
            this.index   = entity.getIndex();
            this.program = program;
            this.budget  = budget;
        }

        private void begin(@NotNull AnimationProgram program, int position) {
            this.position     = position;
            this.nextPosition = program.getNextPosition(position);
            this.waitTicks    = 1;
        }

        private @NotNull VisualState requireState() {
            VisualState running = this.state;

            if (running == null) {
                throw Exceptions.newIllegalStateException("No animation program runs.");
            }

            return running;
        }

        /**
         * @return the animated entity; the context holds it for the whole update, so an instruction reads no pool
         */
        @Override
        public @NotNull Animated getAnimated() {
            return this;
        }

        /**
         * @return the running program
         */
        @Override
        public @NotNull AnimationProgram getProgram() {
            AnimationProgram running = this.program;

            if (running == null) {
                throw Exceptions.newIllegalStateException("No animation program runs.");
            }

            return running;
        }

        /**
         * @return the position of the executing instruction in the program
         */
        @Override
        public int getPosition() {
            return this.position;
        }

        /**
         * @return the call stack of the animated entity
         */
        @Override
        public @NotNull CallStack getCallStack() {
            return this;
        }

        /**
         * @return the budget of the update, shared with the nested updates the instruction starts; an instruction that hands a limit to another part of the game reads the remaining count
         */
        @Override
        public @NotNull InstructionBudget getInstructionBudget() {
            InstructionBudget running = this.budget;

            if (running == null) {
                throw Exceptions.newIllegalStateException("No animation program runs.");
            }

            return running;
        }

        /**
         * @return the random generator of the game, the stream every instruction draws from
         */
        @Override
        public @NotNull DeterministicRandom getRandom() {
            return this.runner.random;
        }

        /**
         * @return the animated entity; an effect checks its class, such as {@code Unit}, to reach the rest of its state
         */
        @Override
        public @NotNull Entity getEntity() {
            Entity running = this.entity;

            if (running == null) {
                throw Exceptions.newIllegalStateException("No animation program runs.");
            }

            return running;
        }

        /**
         * @return the visual type the entity shows, or {@code null} for none
         */
        @Override
        public @Nullable VisualType getVisualType() {
            return this.requireState().getVisualType(this.index);
        }

        /**
         * @return the frame the entity's visual shows
         */
        @Override
        public int getFrame() {
            return this.requireState().getFrame(this.index);
        }

        /**
         * @return the number of return positions the stack holds at most
         */
        @Override
        public int getCapacity() {
            return this.requireState().getCallStackCapacity();
        }

        /**
         * @return the number of return positions on the stack
         */
        @Override
        public int getDepth() {
            return this.requireState().getCallDepth(this.index);
        }

        /**
         * Returns one return position on the stack.
         *
         * @param level the level, {@code 0} (the oldest) up to {@link #getDepth()} minus one
         * @return the return position
         * @throws IndexOutOfBoundsException if the stack holds no position at the level
         */
        @Override
        public int get(int level) {
            VisualState running = this.requireState();
            int depth = running.getCallDepth(this.index);

            if (level < 0 || level >= depth) {
                throw Exceptions.newIndexOutOfBoundsException("The call stack of entity {0} holds {1} positions: {2}", this.index, depth, level);
            }

            return running.getCallEntry(this.index, level);
        }


        /**
         * Sets the position the program continues at after this instruction, instead of the next position.
         *
         * @param position the position, {@code 0} up to the program length minus one
         * @throws IndexOutOfBoundsException if the position is outside the program
         */
        @Override
        public void jump(int position) {
            AnimationProgram running = this.getProgram();

            if (!running.contains(position)) {
                throw Exceptions.newIndexOutOfBoundsException("The jump target {0} lies outside the program {1}.", position, running);
            }

            this.nextPosition = position;
        }

        /**
         * Sets how long a {@link AnimationStep#WAIT} pauses the program: it goes on in the update {@code ticks} updates after this one, and the
         * updates in between only count the wait timer down.
         *
         * @param ticks the number of updates, at least {@code 1}
         * @throws IllegalArgumentException if the ticks are below {@code 1}
         */
        @Override
        public void setWait(int ticks) {
            if (ticks < 1) {
                throw Exceptions.newIllegalArgumentException("A wait lasts at least 1 tick: {0}", ticks);
            }

            this.waitTicks = ticks;
        }

        /**
         * Finds an effect service of the game.
         *
         * @param <S>  the service interface
         * @param type the service interface
         * @return the service, or {@code null} if the game has none of the interface
         */
        @Override
        public <S extends AnimationService> @Nullable S find(@NotNull Class<S> type) {
            return this.runner.services.find(type);
        }

        /**
         * Returns an effect service of the game.
         *
         * @param <S>  the service interface
         * @param type the service interface
         * @return the service
         * @throws IllegalStateException if the game has no service of the interface
         */
        @Override
        public <S extends AnimationService> @NotNull S require(@NotNull Class<S> type) {
            return this.runner.services.require(type);
        }

        /**
         * Shows a frame on the entity's visual.
         *
         * @param frame the frame number of the visual; how it maps to a picture (facing, mirroring) is up to the client that draws it
         */
        @Override
        public void showFrame(int frame) {
            this.requireState().setFrame(this.index, frame);
        }

        /**
         * Pushes a return position.
         *
         * @param returnPosition the position a later {@link #pop} returns
         * @throws IllegalStateException if the stack is full
         */
        @Override
        public void push(int returnPosition) {
            VisualState running = this.requireState();
            int depth = running.getCallDepth(this.index);

            if (depth == running.getCallStackCapacity()) {
                throw Exceptions.newIllegalStateException("The call stack of entity {0} is full at position {1} of {2}.",
                                                          this.index, this.position, this.program);
            }

            running.setCallEntry(this.index, depth, returnPosition);
            running.setCallDepth(this.index, depth + 1);
        }

        /**
         * Pops the newest return position.
         *
         * @return the return position
         * @throws IllegalStateException if the stack is empty
         */
        @Override
        public int pop() {
            VisualState running = this.requireState();
            int depth = running.getCallDepth(this.index);

            if (depth == 0) {
                throw Exceptions.newIllegalStateException("The call stack of entity {0} is empty at position {1} of {2}.",
                                                          this.index, this.position, this.program);
            }

            running.setCallDepth(this.index, depth - 1);

            return running.getCallEntry(this.index, depth - 1);
        }

        /**
         * Removes every return position.
         */
        @Override
        public void clear() {
            this.requireState().setCallDepth(this.index, 0);
        }
    }

    private static @NotNull AnimationRunner create(@NotNull Game game, @NotNull AnimationServices services, int instructionLimit) {
        return new AnimationRunner(services, game.getRandom(), instructionLimit);
    }

    private final @NotNull AnimationServices services;
    private final @NotNull DeterministicRandom random;

    private final int instructionLimit;
    private final @NotNull InstructionBudget budget;

    private final @NotNull ContextStack<RunnerContext> contexts;

    /**
     * Creates an {@link AnimationRunner} instance.
     *
     * @param services         the effect services of the game
     * @param random           the random generator of the game
     * @param instructionLimit the number of instructions one update may run, the nested updates its instructions start included, at least {@code 1}
     * @throws IllegalArgumentException if the instruction limit is below {@code 1}
     */
    public AnimationRunner(@NotNull AnimationServices services, @NotNull DeterministicRandom random, int instructionLimit) {
        if (instructionLimit < 1) {
            throw Exceptions.newIllegalArgumentException("The instruction limit must be positive: {0}", instructionLimit);
        }

        this.services = services;
        this.random   = random;

        this.instructionLimit = instructionLimit;
        this.budget           = new InstructionBudget(instructionLimit);

        this.contexts = new ContextStack<>(() -> new RunnerContext(this));
    }

    /**
     * @return the number of instructions one update of an entity may run, the nested updates its instructions start included
     */
    @Override
    public int getInstructionLimit() {
        return this.instructionLimit;
    }

    /**
     * @return the effect services of the game
     */
    public @NotNull AnimationServices getServices() {
        return this.services;
    }


    /**
     * Starts an animation of a set on an entity ({@link VisualState#start}); no instruction runs until the next update.
     *
     * @param state  the visual state of the entity's pool
     * @param entity the entity
     * @param set    the animation set of the entity's visual
     * @param kind   the kind
     * @return {@code true} if the animation was started, {@code false} if the set has none of the kind and the state is unchanged
     */
    @Override
    public boolean start(@NotNull VisualState state, @NotNull Entity entity, @NotNull AnimationSet set, @NotNull AnimationKind kind) {
        AnimationProgram program = set.getProgram(kind);

        if (program == null) {
            return false;
        }

        state.start(entity, set, kind, program, set.getStartPosition(kind));

        return true;
    }

    /**
     * Updates one entity as the class description says, within the runner's budget or, for a nested update, the budget of the update that
     * started it; an entity that does not run its program is left as it is.
     *
     * @param state  the visual state of the entity's pool
     * @param entity the entity
     * @return {@code false} if an instruction of this update ended the program, {@code true} otherwise
     * @throws InstructionBudgetExhaustedException if the budget is used up before an instruction
     * @throws IllegalStateException               if the update runs past the end of the program, or an instruction fails
     */
    @Override
    public boolean update(@NotNull VisualState state, @NotNull Entity entity) {
        return this.run(state, entity, null);
    }

    /**
     * Updates one entity as the class description says, taking each instruction from the caller's budget; an entity that does not run its
     * program is left as it is and takes nothing from the budget.
     *
     * @param state  the visual state of the entity's pool
     * @param entity the entity
     * @param budget the budget of this update and of the nested updates its instructions start
     * @return {@code false} if an instruction of this update ended the program, {@code true} otherwise
     * @throws InstructionBudgetExhaustedException if the budget is used up before an instruction
     * @throws IllegalStateException               if the update runs past the end of the program, or an instruction fails
     */
    public boolean update(@NotNull VisualState state, @NotNull Entity entity, @NotNull InstructionBudget budget) {
        return this.run(state, entity, budget);
    }

    private boolean run(@NotNull VisualState state, @NotNull Entity entity, @Nullable InstructionBudget budget) {
        int index = entity.getIndex();

        if (!state.isRunning(index) || state.countDown(index)) {
            return true;
        }

        AnimationProgram program = state.getProgram(index);

        if (program == null) {
            throw Exceptions.newIllegalStateException("The running entity {0} has no animation program.", index);
        }

        InstructionBudget updateBudget = budget != null ? budget : this.takeBudget();
        RunnerContext running = this.contexts.enter();

        running.enter(state, entity, program, updateBudget);

        try {
            int position = state.getPosition(index);

            while (true) {
                if (position >= program.getLength()) {
                    throw Exceptions.newIllegalStateException("The entity {0} ran past the end of the program {1}.", index, program);
                }

                state.storePosition(index, position);

                if (!updateBudget.consume()) {
                    throw InstructionBudgetExhaustedException.create(index, position);
                }

                running.begin(program, position);

                AnimationStep step = program.get(position).execute(running);

                position = running.nextPosition;

                if (step == AnimationStep.WAIT) {
                    state.storePosition(index, position);
                    state.setWait(index, running.waitTicks - 1);

                    return true;
                }

                if (step == AnimationStep.END) {
                    state.storeEnd(index, position);

                    return false;
                }
            }
        } finally {
            this.contexts.exit();
        }
    }

    /**
     * Takes the budget of an update without a budget of its own: the budget of the enclosing update for a nested update, else the runner's
     * budget, refilled to the instruction limit.
     *
     * @return the budget
     */
    private @NotNull InstructionBudget takeBudget() {
        RunnerContext enclosing = this.contexts.findCurrent();

        if (enclosing != null) {
            return enclosing.getInstructionBudget();
        }

        this.budget.reset(this.instructionLimit);

        return this.budget;
    }
}
