package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationService;
import org.fogofwarlabs.sc4j.engine.animation.AnimationServices;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.definition.VisualProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Gives the entities of the bound kinds their visuals and runs their animations, the engine default {@link AnimationSystem} and its own tick
 * phase: a game registers it under {@link AnimationSystem#KEY} and adds the phase where the animations run in its tick, usually after every
 * phase that changes what the units do.
 * {@snippet :
 * AnimationServices services = new AnimationServices.Builder()
 *         .add(SoundEffects.class, new StandardSoundEffects())
 *         .add(MovementEffects.class, new StandardMovementEffects(motionModel))
 *         .add(WeaponEffects.class, new StandardWeaponEffects())
 *         .build();
 *
 * builder.useSystem(AnimationSystem.KEY, context -> new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding())
 *                                                                                         .addBinding(new ProjectileVisualBinding())
 *                                                                                         .setServices(services)
 *                                                                                         .build());
 * builder.addTickPhase(AnimationSystem.KEY);
 *}
 * The services belong to one game, so the system factory creates them for each game.
 * <p>
 * Each {@link VisualBinding} names a kind the system animates; the system declares the visual columns of that kind ({@link VisualState}), reset
 * on allocation or kept as the binding says ({@link VisualBinding#getColumnReset()}), when the game has a pool of it. Every tick the phase goes
 * through the bound kinds in binding order, the used slots of each pool in pool order and then its retired slots in retire order (the dying
 * units, which play their death), taking the next slot before each entity, so an update may free its own entity. For each entity it gives the
 * entity the visual type the binding finds (a new visual type starts at frame {@code 0} without animation, which is how a new or reused slot gets
 * its visual, unless the binding keeps the animation across a change, {@link VisualBinding#isAnimationKeptOnVisualChange()}), starts the
 * animation the binding selects when it differs from the started one ({@link AnimationKind#IDLE} for a kind the entity's set does not have), and
 * updates the entity's program. The set of an entity is the set its visual type names ({@link VisualProperties#ANIMATION_SET}).
 * <p>
 * The programs run on the system's interpreter, the engine {@link AnimationRunner} unless the builder sets the factory of a game's own
 * ({@link Builder#setInterpreter}); the system creates it when it is attached.
 * <p>
 * Determinism contract: the bindings read game state only; the programs draw from the game generator and change the game only through the
 * effect services; the visual state is columns of the pools, hashed and snapshotted with them.
 */
public final class StandardAnimationSystem implements AnimationSystem, TickPhase {
    /**
     * The number of return positions each call stack holds unless the builder sets another capacity.
     */
    public static final int DEFAULT_CALL_STACK_CAPACITY = 1;

    /**
     * Builds {@link StandardAnimationSystem} instances.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull VisualBinding<?>> bindings;
        private @NotNull AnimationServices services;
        private @NotNull AnimationInterpreter.Factory interpreter;

        private int callStackCapacity;
        private int instructionLimit;

        /**
         * Creates a {@link Builder} instance of a system that animates no kind, without effect services, on the engine runner, with call stacks
         * of {@value StandardAnimationSystem#DEFAULT_CALL_STACK_CAPACITY} and updates of at most
         * {@value AnimationRunner#DEFAULT_INSTRUCTION_LIMIT} instructions.
         */
        public Builder() {
            this.bindings    = new ArrayList<>();
            this.services    = new AnimationServices.Builder().build();
            this.interpreter = AnimationRunner.FACTORY;

            this.callStackCapacity = DEFAULT_CALL_STACK_CAPACITY;
            this.instructionLimit  = AnimationRunner.DEFAULT_INSTRUCTION_LIMIT;
        }

        /**
         * Adds a kind the system animates; the kinds are updated in the order they are added.
         *
         * @param binding the binding of the kind
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind is already bound
         */
        public @NotNull Builder addBinding(@NotNull VisualBinding<?> binding) {
            for (VisualBinding<?> added : this.bindings) {
                if (added.getKind() == binding.getKind()) {
                    throw Exceptions.newIllegalArgumentException("The entity kind {0} is bound twice.", binding.getKind());
                }
            }

            this.bindings.add(binding);

            return this;
        }

        /**
         * Sets the effect services the instructions use.
         *
         * @param services the services of the game
         * @return this instance for chaining
         */
        public @NotNull Builder setServices(@NotNull AnimationServices services) {
            this.services = services;

            return this;
        }

        /**
         * Sets the interpreter that runs the programs: the factory the system creates it with, for each game, when it is attached.
         *
         * @param interpreter the factory of the interpreter, {@link AnimationRunner#FACTORY} for the engine runner
         * @return this instance for chaining
         */
        public @NotNull Builder setInterpreter(@NotNull AnimationInterpreter.Factory interpreter) {
            this.interpreter = interpreter;

            return this;
        }

        /**
         * Sets the number of return positions each call stack holds.
         *
         * @param callStackCapacity the capacity, at least {@code 1}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the capacity is below {@code 1}
         */
        public @NotNull Builder setCallStackCapacity(int callStackCapacity) {
            if (callStackCapacity < 1) {
                throw Exceptions.newIllegalArgumentException("The call stack capacity must be positive: {0}", callStackCapacity);
            }

            this.callStackCapacity = callStackCapacity;

            return this;
        }

        /**
         * Sets the number of instructions one update of an entity may run, the nested updates its instructions start included.
         *
         * @param instructionLimit the limit, at least {@code 1}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the limit is below {@code 1}
         */
        public @NotNull Builder setInstructionLimit(int instructionLimit) {
            if (instructionLimit < 1) {
                throw Exceptions.newIllegalArgumentException("The instruction limit must be positive: {0}", instructionLimit);
            }

            this.instructionLimit = instructionLimit;

            return this;
        }


        /**
         * Builds a {@link StandardAnimationSystem} instance of the bindings, services, interpreter and limits.
         *
         * @return the built {@link StandardAnimationSystem} instance
         */
        public @NotNull StandardAnimationSystem build() {
            return new StandardAnimationSystem(this);
        }
    }

    private final @NotNull VisualBinding<?> @NotNull [] bindings;
    private final @NotNull VisualColumns @NotNull [] columns;
    private final boolean @NotNull [] animationsKept;

    private final @NotNull AnimationServices services;
    private final @NotNull AnimationInterpreter.Factory interpreterFactory;
    private final int instructionLimit;

    private final @Nullable VisualState @NotNull [] visuals;
    private @Nullable Game game;
    private @Nullable TypeTable<VisualType> visualTypes;
    private @Nullable AnimationInterpreter interpreter;

    private StandardAnimationSystem(@NotNull Builder builder) {
        VisualColumns resetColumns = new VisualColumns(builder.callStackCapacity, ColumnReset.ON_ALLOCATE);
        VisualColumns keptColumns = new VisualColumns(builder.callStackCapacity, ColumnReset.KEEP);

        this.bindings       = builder.bindings.toArray(new VisualBinding<?>[0]);
        this.columns        = new VisualColumns[this.bindings.length];
        this.animationsKept = new boolean[this.bindings.length];

        this.services           = builder.services;
        this.interpreterFactory = builder.interpreter;
        this.instructionLimit   = builder.instructionLimit;

        this.visuals     = new VisualState[this.bindings.length];
        this.game        = null;
        this.visualTypes = null;
        this.interpreter = null;

        for (int index = 0; index < this.bindings.length; index++) {
            VisualBinding<?> binding = this.bindings[index];

            this.columns[index]        = binding.getColumnReset() == ColumnReset.KEEP ? keptColumns : resetColumns;
            this.animationsKept[index] = binding.isAnimationKeptOnVisualChange();
        }
    }

    /**
     * @return the animation library of the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull AnimationLibrary getLibrary() {
        return this.requireGame().getContent().getDefinition().getAnimations();
    }

    /**
     * @return the number of instructions one update of an entity may run, the nested updates its instructions start included
     */
    @Override
    public int getInstructionLimit() {
        return this.instructionLimit;
    }


    /**
     * Declares the columns this system keeps per entity, such as its per-unit state; the game creates them in its pools after the columns of
     * the game definition, in system registration order. Called once per game, after every system is created and before the pools exist; the
     * default declares nothing.
     * <p>
     * Declares the visual columns of every bound kind the game has a pool of, reset on allocation or kept as its binding says.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        for (int index = 0; index < this.bindings.length; index++) {
            EntityKind<?> kind = this.bindings[index].getKind();

            if (registrar.hasKind(kind)) {
                this.columns[index].declare(registrar, kind);
            }
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Creates the visual state of every bound kind the game has a pool of, attaches its binding and the effect services, and creates the
     * interpreter.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        ContentDefinition definition = game.getContent().getDefinition();

        for (int index = 0; index < this.bindings.length; index++) {
            VisualBinding<?> binding = this.bindings[index];

            if (game.hasPool(binding.getKind())) {
                this.visuals[index] = new VisualState(game.getPool(binding.getKind()), definition, this.columns[index]);

                binding.attach(game);
            }
        }

        this.services.attach(game);

        this.game        = game;
        this.visualTypes = game.getContent().getTable(VisualType.KIND);
        this.interpreter = this.interpreterFactory.create(game, this.services, this.instructionLimit);
    }

    /**
     * Finds an effect service the system gives its instructions.
     *
     * @param <S>  the service interface
     * @param type the service interface
     * @return the service, or {@code null} if the system has none of the interface
     */
    @Override
    public <S extends AnimationService> @Nullable S findService(@NotNull Class<S> type) {
        return this.services.find(type);
    }

    /**
     * Finds the visual component of an entity kind, which the client draws from.
     *
     * @param kind the entity kind
     * @return the visual state of the kind's pool, or {@code null} if the system does not animate the kind or is not attached
     */
    @Override
    public @Nullable VisualState findVisuals(@NotNull EntityKind<?> kind) {
        for (int index = 0; index < this.bindings.length; index++) {
            if (this.bindings[index].getKind() == kind) {
                return this.visuals[index];
            }
        }

        return null;
    }

    /**
     * Starts an animation of the set of an entity's visual; the first instruction runs in the next update of the entity.
     *
     * @param entity the allocated entity of an animated kind
     * @param kind   the kind
     * @return {@code true} if the entity's set has the animation and it was started, {@code false} if the entity has no visual, its visual no set or the set no animation of the kind
     * @throws IllegalArgumentException if the system does not animate the entity's kind
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public boolean play(@NotNull Entity entity, @NotNull AnimationKind kind) {
        AnimationInterpreter attachedInterpreter = this.requireInterpreter();
        VisualState state = this.requireVisuals(entity);
        AnimationSet set = this.findAnimationSet(state.getVisualType(entity));

        return set != null && attachedInterpreter.start(state, entity, set, kind);
    }

    /**
     * Stops the animation of an entity; it keeps the frame it shows.
     *
     * @param entity the entity of an animated kind
     * @throws IllegalArgumentException if the system does not animate the entity's kind
     */
    @Override
    public void stop(@NotNull Entity entity) {
        this.requireVisuals(entity).stop(entity);
    }

    /**
     * Checks whether an entity runs its animation program.
     *
     * @param entity the entity of an animated kind
     * @return {@code true} if the program runs, {@code false} if it ended, was stopped or never started
     * @throws IllegalArgumentException if the system does not animate the entity's kind
     */
    @Override
    public boolean isPlaying(@NotNull Entity entity) {
        return this.requireVisuals(entity).isRunning(entity);
    }

    /**
     * Updates the animation of one entity outside the tick phase, for example right after it is started; an update that an instruction starts
     * runs inside the budget of the instruction's update.
     *
     * @param entity the entity of an animated kind
     * @throws IllegalArgumentException if the system does not animate the entity's kind
     * @throws IllegalStateException    if the system is not attached, the update uses up its budget or runs past the end of the program, or an instruction fails
     */
    @Override
    public void update(@NotNull Entity entity) {
        this.requireInterpreter().update(this.requireVisuals(entity), entity);
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Gives every used and retired slot of every bound kind its visual and animation and updates its program, as the class description says.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached, or an update fails
     */
    @Override
    public void run(@NotNull Game game) {
        for (int index = 0; index < this.bindings.length; index++) {
            VisualState state = this.visuals[index];

            if (state != null) {
                this.animate(this.bindings[index], this.animationsKept[index], state);
            }
        }
    }

    private <E extends Entity> void animate(@NotNull VisualBinding<E> binding, boolean animationKept, @NotNull VisualState state) {
        AnimationInterpreter attachedInterpreter = this.requireInterpreter();
        EntityPool<E> pool = this.requireGame().getPool(binding.getKind());
        E entity = pool.getFirstUsed();

        while (entity != null) {
            E next = pool.getNextUsed(entity);

            this.animate(attachedInterpreter, binding, animationKept, state, entity);

            entity = next;
        }

        entity = pool.getFirstRetired();

        while (entity != null) {
            E next = pool.getNextRetired(entity);

            this.animate(attachedInterpreter, binding, animationKept, state, entity);

            entity = next;
        }
    }

    private <E extends Entity> void animate(@NotNull AnimationInterpreter attachedInterpreter,
                                            @NotNull VisualBinding<E> binding, boolean animationKept,
                                            @NotNull VisualState state, @NotNull E entity) {
        VisualType type = binding.findVisualType(entity);

        if (type != state.getVisualType(entity)) {
            if (animationKept) {
                state.setVisualTypeKeepingAnimation(entity, type);
            } else {
                state.setVisualType(entity, type);
            }
        }

        if (type == null) {
            return;
        }

        AnimationKind selected = binding.selectAnimation(entity);

        if (selected != null) {
            this.select(attachedInterpreter, state, entity, type, selected);
        }

        attachedInterpreter.update(state, entity);
    }

    private void select(@NotNull AnimationInterpreter attachedInterpreter,
                        @NotNull VisualState state, @NotNull Entity entity,
                        @NotNull VisualType type, @NotNull AnimationKind selected) {
        AnimationSet set = this.findAnimationSet(type);

        if (set == null) {
            return;
        }

        AnimationKind wanted = set.contains(selected) ? selected : AnimationKind.IDLE;

        if (wanted != state.getAnimationKind(entity)) {
            attachedInterpreter.start(state, entity, set, wanted);
        }
    }

    private @Nullable AnimationSet findAnimationSet(@Nullable VisualType type) {
        TypeTable<VisualType> attachedVisualTypes = this.visualTypes;

        if (attachedVisualTypes == null) {
            throw Exceptions.newIllegalStateException("The animation system is not attached.");
        }

        return type != null ? attachedVisualTypes.get(VisualProperties.ANIMATION_SET, type) : null;
    }

    private @NotNull VisualState requireVisuals(@NotNull Entity entity) {
        for (VisualState state : this.visuals) {
            if (state != null && state.contains(entity)) {
                return state;
            }
        }

        throw Exceptions.newIllegalArgumentException("The animation system does not animate the entity {0}.", entity.getIndex());
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The animation system is not attached.");
        }

        return attached;
    }

    private @NotNull AnimationInterpreter requireInterpreter() {
        AnimationInterpreter attached = this.interpreter;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The animation system is not attached.");
        }

        return attached;
    }
}
