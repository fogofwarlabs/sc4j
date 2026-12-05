package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the visual component of the entities of one pool: the visual type each entity shows and its frame, and the running animation that
 * shows the frames (the animation set and kind that were started, the running program, the position of the next instruction, the wait timer,
 * the call stack and the running flag). The values are columns of the pool that the animation system declares for each animated kind
 * ({@link VisualColumns}); the pool hashes and snapshots them with the pool and resets them when a slot is allocated, unless the kind keeps
 * them ({@link VisualBinding#getColumnReset()}): then a reused slot holds what its previous use left until the game initializes it.
 * <p>
 * The state is the contract between the animation system, its interpreter ({@link AnimationInterpreter}) and the client. The client draws an
 * entity from {@link #getVisualType} and {@link #getFrame}; the interpreter reads and writes every animation value. The engine
 * {@link AnimationRunner} keeps the set, kind and program as registry indices of the content's {@link AnimationLibrary} and the positions as
 * program positions. A game's own interpreter may keep values of its own in the same columns, such as its own program identity and byte
 * offsets, and reads and writes them raw ({@link #getRawProgram}, {@link #setRawProgram}, {@link #startRaw}); {@link #getAnimationSet},
 * {@link #getAnimationKind} and {@link #getProgram} resolve library indices only. Reads and writes are array accesses that allocate nothing.
 * <p>
 * A pool outside a game, such as a system's private pool, has a visual state too: the pool is created with the keys of the visual columns
 * ({@link VisualColumns#getKeys()}), and the state takes the visual types and the animation library of the content definition, which the
 * games of the content share ({@link #VisualState(EntityPool, ContentDefinition, VisualColumns)}), or a registry and a library of its own, such
 * as a frozen registry of a fixed list of visual types ({@link TypeRegistry#of}) and {@link AnimationLibrary#EMPTY}.
 */
public final class VisualState {
    private static final int NO_INDEX = TypeRegistry.NO_INDEX;

    private final @NotNull EntityPool<?> pool;
    private final @NotNull TypeRegistry<VisualType> visualTypes;
    private final @NotNull AnimationLibrary library;
    private final @NotNull VisualColumns columns;

    private final @NotNull IntColumn visualType;
    private final @NotNull IntColumn frame;

    private final @NotNull IntColumn animationSet;
    private final @NotNull IntColumn animationKind;
    private final @NotNull IntColumn program;
    private final @NotNull IntColumn position;
    private final @NotNull IntColumn waitTimer;
    private final @NotNull IntColumn callDepth;
    private final @NotNull IntColumn callStack;
    private final @NotNull BooleanColumn running;

    /**
     * Creates a {@link VisualState} instance over the visual columns of a pool with the visual types and the animation library of a content
     * definition: the pool of a game, or a pool outside a game that shares them with the games of the content.
     *
     * @param pool    the pool whose kind declares the visual columns, or that was created with their keys
     * @param content the content definition whose visual type registry and animation library the state uses
     * @param columns the keys of the visual columns of the pool
     * @throws IllegalArgumentException if the pool has no visual columns of the keys or the content has no visual type registry
     */
    public VisualState(@NotNull EntityPool<?> pool, @NotNull ContentDefinition content, @NotNull VisualColumns columns) {
        this(pool, content.getTypes(VisualType.KIND), content.getAnimations(), columns);
    }

    /**
     * Creates a {@link VisualState} instance over the visual columns of a pool ({@link VisualColumns#declare}, {@link VisualColumns#getKeys()}).
     *
     * @param pool        the pool whose kind declares the visual columns, or that was created with their keys
     * @param visualTypes the visual type registry: the one of the game's content, or one of its own for a pool outside a game
     * @param library     the animation library whose sets, kinds and programs the engine runner runs, {@link AnimationLibrary#EMPTY} for a pool whose programs only a game's own interpreter runs
     * @param columns     the keys of the visual columns of the pool
     * @throws IllegalArgumentException if the pool has no visual columns of the keys
     */
    public VisualState(@NotNull EntityPool<?> pool,
                       @NotNull TypeRegistry<VisualType> visualTypes, @NotNull AnimationLibrary library,
                       @NotNull VisualColumns columns) {
        this.pool        = pool;
        this.visualTypes = visualTypes;
        this.library     = library;
        this.columns     = columns;

        this.visualType = pool.getColumn(columns.getVisualType());
        this.frame      = pool.getColumn(columns.getFrame());

        this.animationSet  = pool.getColumn(columns.getAnimationSet());
        this.animationKind = pool.getColumn(columns.getAnimationKind());
        this.program       = pool.getColumn(columns.getProgram());
        this.position      = pool.getColumn(columns.getPosition());
        this.waitTimer     = pool.getColumn(columns.getWaitTimer());
        this.callDepth     = pool.getColumn(columns.getCallDepth());
        this.callStack     = pool.getColumn(columns.getCallStack());
        this.running       = pool.getColumn(columns.getRunning());
    }

    /**
     * @return the pool whose entities the state holds
     */
    public @NotNull EntityPool<?> getPool() {
        return this.pool;
    }

    /**
     * @return the animation library whose sets, kinds and programs the engine runner runs
     */
    public @NotNull AnimationLibrary getLibrary() {
        return this.library;
    }

    /**
     * @return the keys of the visual columns, which say whether the values reset when a slot is allocated
     */
    public @NotNull VisualColumns getColumns() {
        return this.columns;
    }

    /**
     * @return the number of return positions each call stack holds
     */
    public int getCallStackCapacity() {
        return this.callStack.getWidth();
    }

    /**
     * Checks whether an entity is an entity of the pool of this state.
     *
     * @param entity the entity
     * @return {@code true} if the entity is the pool's entity of its slot, {@code false} otherwise
     */
    public boolean contains(@NotNull Entity entity) {
        return this.pool.contains(entity);
    }


    /**
     * Returns the visual type an entity shows.
     *
     * @param entity the entity of the pool
     * @return the visual type, or {@code null} for none
     */
    public @Nullable VisualType getVisualType(@NotNull Entity entity) {
        return this.visualTypes.resolve(this.visualType.get(entity.getIndex()));
    }

    /**
     * Sets the visual type an entity shows; the entity starts at frame {@code 0} without running animation.
     *
     * @param entity the entity of the pool
     * @param type   the visual type, registered in the game content, or {@code null} for none
     * @throws IllegalArgumentException if the visual type is not registered
     */
    public void setVisualType(@NotNull Entity entity, @Nullable VisualType type) {
        int index = entity.getIndex();

        this.visualType.set(index, this.visualTypes.requireIndex(type));
        this.frame.set(index, 0);

        this.animationSet.set(index, NO_INDEX);
        this.animationKind.set(index, NO_INDEX);
        this.program.set(index, NO_INDEX);
        this.position.set(index, 0);
        this.waitTimer.set(index, 0);
        this.callDepth.set(index, 0);
        this.running.set(index, false);
    }

    /**
     * Sets the visual type an entity shows and keeps its frame and its animation, for a game whose rule changes the picture of a running
     * animation.
     *
     * @param entity the entity of the pool
     * @param type   the visual type, registered in the game content, or {@code null} for none
     * @throws IllegalArgumentException if the visual type is not registered
     */
    public void setVisualTypeKeepingAnimation(@NotNull Entity entity, @Nullable VisualType type) {
        this.visualType.set(entity.getIndex(), this.visualTypes.requireIndex(type));
    }

    /**
     * Returns the frame an entity's visual shows.
     *
     * @param entity the entity of the pool
     * @return the frame number
     */
    public int getFrame(@NotNull Entity entity) {
        return this.frame.get(entity.getIndex());
    }

    /**
     * Sets the frame an entity's visual shows.
     *
     * @param entity the entity of the pool
     * @param frame  the frame number
     */
    public void setFrame(@NotNull Entity entity, int frame) {
        this.frame.set(entity.getIndex(), frame);
    }


    /**
     * Returns the animation set an entity was started with.
     *
     * @param entity the entity of the pool
     * @return the set, or {@code null} if no animation was started since the entity got its visual
     * @throws IndexOutOfBoundsException if the column holds a value of a game's own interpreter that is no registry index of the library
     */
    public @Nullable AnimationSet getAnimationSet(@NotNull Entity entity) {
        return this.library.getSets().resolve(this.animationSet.get(entity.getIndex()));
    }

    /**
     * Returns the value of the animation set column of an entity.
     *
     * @param entity the entity of the pool
     * @return the registry index of the set in the library, {@link TypeRegistry#NO_INDEX} for none, or a value of a game's own interpreter
     */
    public int getRawAnimationSet(@NotNull Entity entity) {
        return this.animationSet.get(entity.getIndex());
    }

    /**
     * Sets the value of the animation set column of an entity, for a game's own interpreter.
     *
     * @param entity the entity of the pool
     * @param value  the registry index of a set in the library, {@link TypeRegistry#NO_INDEX} for none, or a value of the game's own
     */
    public void setRawAnimationSet(@NotNull Entity entity, int value) {
        this.animationSet.set(entity.getIndex(), value);
    }

    /**
     * Returns the kind of the animation an entity was started with.
     *
     * @param entity the entity of the pool
     * @return the kind, or {@code null} if no animation was started since the entity got its visual
     * @throws IndexOutOfBoundsException if the column holds a value of a game's own interpreter that is no registry index of the library
     */
    public @Nullable AnimationKind getAnimationKind(@NotNull Entity entity) {
        return this.library.getKinds().resolve(this.animationKind.get(entity.getIndex()));
    }

    /**
     * Returns the value of the animation kind column of an entity.
     *
     * @param entity the entity of the pool
     * @return the registry index of the kind in the library, {@link TypeRegistry#NO_INDEX} for none, or a value of a game's own interpreter
     */
    public int getRawAnimationKind(@NotNull Entity entity) {
        return this.animationKind.get(entity.getIndex());
    }

    /**
     * Sets the value of the animation kind column of an entity, for a game's own interpreter.
     *
     * @param entity the entity of the pool
     * @param value  the registry index of a kind in the library, {@link TypeRegistry#NO_INDEX} for none, or a value of the game's own
     */
    public void setRawAnimationKind(@NotNull Entity entity, int value) {
        this.animationKind.set(entity.getIndex(), value);
    }

    /**
     * Returns the running program of an entity.
     *
     * @param entity the entity of the pool
     * @return the program, or {@code null} if no animation was started since the entity got its visual
     * @throws IndexOutOfBoundsException if the column holds a value of a game's own interpreter that is no registry index of the library
     */
    public @Nullable AnimationProgram getProgram(@NotNull Entity entity) {
        return this.getProgram(entity.getIndex());
    }

    /**
     * Returns the value of the program column of an entity.
     *
     * @param entity the entity of the pool
     * @return the registry index of the program in the library, {@link TypeRegistry#NO_INDEX} for none, or a value of a game's own interpreter, such as its own program identity
     */
    public int getRawProgram(@NotNull Entity entity) {
        return this.program.get(entity.getIndex());
    }

    /**
     * Sets the value of the program column of an entity, for a game's own interpreter.
     *
     * @param entity the entity of the pool
     * @param value  the registry index of a program in the library, {@link TypeRegistry#NO_INDEX} for none, or a value of the game's own, such as its own program identity
     */
    public void setRawProgram(@NotNull Entity entity, int value) {
        this.program.set(entity.getIndex(), value);
    }

    /**
     * Returns the position of the next instruction of an entity.
     *
     * @param entity the entity of the pool
     * @return the position: a program position for the engine runner, which may be the program length after the last instruction paused or ended the program, or a value of a game's own interpreter, such as a byte offset
     */
    public int getPosition(@NotNull Entity entity) {
        return this.position.get(entity.getIndex());
    }

    /**
     * Sets the position of the next instruction of an entity.
     *
     * @param entity   the entity of the pool
     * @param position the position: a program position for the engine runner, or a value of a game's own interpreter, such as a byte offset
     */
    public void setPosition(@NotNull Entity entity, int position) {
        this.position.set(entity.getIndex(), position);
    }

    /**
     * Returns the wait timer of an entity.
     *
     * @param entity the entity of the pool
     * @return the number of later updates that only count down before the program goes on
     */
    public int getWait(@NotNull Entity entity) {
        return this.waitTimer.get(entity.getIndex());
    }

    /**
     * Sets the wait timer of an entity.
     *
     * @param entity the entity of the pool
     * @param wait   the number of later updates that only count down before the program goes on, at least {@code 0}
     * @throws IllegalArgumentException if the wait is negative
     */
    public void setWait(@NotNull Entity entity, int wait) {
        if (wait < 0) {
            throw Exceptions.newIllegalArgumentException("A wait timer cannot be negative: {0}", wait);
        }

        this.waitTimer.set(entity.getIndex(), wait);
    }

    /**
     * Returns the call depth of an entity.
     *
     * @param entity the entity of the pool
     * @return the number of return positions on its call stack
     */
    public int getCallDepth(@NotNull Entity entity) {
        return this.callDepth.get(entity.getIndex());
    }

    /**
     * Sets the call depth of an entity; the entries below the depth are the return positions in use.
     *
     * @param entity the entity of the pool
     * @param depth  the number of return positions on its call stack, {@code 0} up to {@link #getCallStackCapacity()}
     * @throws IllegalArgumentException if the depth is out of range
     */
    public void setCallDepth(@NotNull Entity entity, int depth) {
        if (depth < 0 || depth > this.callStack.getWidth()) {
            throw Exceptions.newIllegalArgumentException("The call depth must be 0..{0}: {1}", this.callStack.getWidth(), depth);
        }

        this.callDepth.set(entity.getIndex(), depth);
    }

    /**
     * Returns one return position on the call stack of an entity.
     *
     * @param entity the entity of the pool
     * @param level  the level, {@code 0} (the oldest) up to {@link #getCallStackCapacity()} minus one
     * @return the return position, in use or not
     * @throws IndexOutOfBoundsException if the level is out of range
     */
    public int getCallEntry(@NotNull Entity entity, int level) {
        return this.getCallEntry(entity.getIndex(), level);
    }

    /**
     * Sets one return position on the call stack of an entity; the call depth stays.
     *
     * @param entity         the entity of the pool
     * @param level          the level, {@code 0} (the oldest) up to {@link #getCallStackCapacity()} minus one
     * @param returnPosition the return position
     * @throws IndexOutOfBoundsException if the level is out of range
     */
    public void setCallEntry(@NotNull Entity entity, int level, int returnPosition) {
        this.checkCallLevel(level);

        this.callStack.set(entity.getIndex(), level, returnPosition);
    }

    /**
     * Checks whether an entity runs its program.
     *
     * @param entity the entity of the pool
     * @return {@code true} if the program runs, {@code false} if it ended, was stopped or never started
     */
    public boolean isRunning(@NotNull Entity entity) {
        return this.running.get(entity.getIndex());
    }

    /**
     * Sets whether an entity runs its program; the other values stay.
     *
     * @param entity  the entity of the pool
     * @param running whether the program runs
     */
    public void setRunning(@NotNull Entity entity, boolean running) {
        this.running.set(entity.getIndex(), running);
    }


    /**
     * Starts an animation on an entity: sets its set, kind, program and position, clears its wait timer and call stack and marks it running. No
     * instruction runs.
     *
     * @param entity        the entity of the pool
     * @param set           the animation set, registered in the library
     * @param kind          the kind, registered in the library
     * @param program       the program, registered in the library
     * @param startPosition the start position in the program
     * @throws IllegalArgumentException if the position lies outside the program or the set, kind or program is not registered in the library
     */
    public void start(@NotNull Entity entity,
                      @NotNull AnimationSet set, @NotNull AnimationKind kind, @NotNull AnimationProgram program, int startPosition) {
        this.begin(entity, set, kind, program, startPosition, false);
    }

    /**
     * Starts an animation on an entity as {@link #start} does but keeps its call stack, for a game whose rule keeps the return positions across
     * the starts of its animations. No instruction runs.
     *
     * @param entity        the entity of the pool
     * @param set           the animation set, registered in the library
     * @param kind          the kind, registered in the library
     * @param program       the program, registered in the library
     * @param startPosition the start position in the program
     * @throws IllegalArgumentException if the position lies outside the program or the set, kind or program is not registered in the library
     */
    public void startKeepingCallStack(@NotNull Entity entity,
                                      @NotNull AnimationSet set, @NotNull AnimationKind kind, @NotNull AnimationProgram program, int startPosition) {
        this.begin(entity, set, kind, program, startPosition, true);
    }

    /**
     * Starts an animation on an entity with raw values, for a game's own interpreter that addresses its programs by values of its own: sets the
     * set, kind and program columns and the position as they are, clears the wait timer, clears the call stack unless it is kept, and marks the
     * entity running. No value is checked against the library and no instruction runs.
     *
     * @param entity        the entity of the pool
     * @param set           the value of the animation set column: a registry index of the library, {@link TypeRegistry#NO_INDEX} or a value of the game's own
     * @param kind          the value of the animation kind column, as the set
     * @param program       the value of the program column, as the set, such as the game's own program identity
     * @param position      the position of the first instruction: a program position, or a value of the game's own, such as a byte offset
     * @param keepCallStack {@code true} to keep the call depth and entries, for a game whose rule keeps the return positions across the starts of its animations; {@code false} to clear the call stack
     */
    public void startRaw(@NotNull Entity entity, int set, int kind, int program, int position, boolean keepCallStack) {
        int index = entity.getIndex();

        this.animationSet.set(index, set);
        this.animationKind.set(index, kind);
        this.program.set(index, program);
        this.position.set(index, position);
        this.waitTimer.set(index, 0);
        this.running.set(index, true);

        if (!keepCallStack) {
            this.callDepth.set(index, 0);
        }
    }

    /**
     * Stops the animation of an entity; it keeps the frame it shows.
     *
     * @param entity the entity of the pool
     */
    public void stop(@NotNull Entity entity) {
        this.running.set(entity.getIndex(), false);
    }

    /**
     * Counts the wait timer of an entity down if it runs its program and the timer is above {@code 0}: the part of an update that runs no
     * instruction. An interpreter calls it first in each update; a caller that prepares something for the instructions of an update (the state
     * they act on) calls it first and skips the preparation for a waiting entity.
     *
     * @param entity the entity of the pool
     * @return {@code true} if the entity waited and its timer was counted down, {@code false} if an update would run instructions or the entity does not run its program
     */
    public boolean countDown(@NotNull Entity entity) {
        return this.countDown(entity.getIndex());
    }

    int getFrame(int index) {
        return this.frame.get(index);
    }

    void setFrame(int index, int frame) {
        this.frame.set(index, frame);
    }

    @Nullable VisualType getVisualType(int index) {
        return this.visualTypes.resolve(this.visualType.get(index));
    }

    @Nullable AnimationProgram getProgram(int index) {
        return this.library.getPrograms().resolve(this.program.get(index));
    }

    int getPosition(int index) {
        return this.position.get(index);
    }

    void storePosition(int index, int position) {
        this.position.set(index, position);
    }

    void storeEnd(int index, int position) {
        this.position.set(index, position);
        this.running.set(index, false);
    }

    void setWait(int index, int wait) {
        this.waitTimer.set(index, wait);
    }

    boolean isRunning(int index) {
        return this.running.get(index);
    }

    boolean countDown(int index) {
        int wait = this.waitTimer.get(index);

        if (wait <= 0 || !this.running.get(index)) {
            return false;
        }

        this.waitTimer.set(index, wait - 1);

        return true;
    }

    int getCallDepth(int index) {
        return this.callDepth.get(index);
    }

    void setCallDepth(int index, int depth) {
        this.callDepth.set(index, depth);
    }

    int getCallEntry(int index, int level) {
        this.checkCallLevel(level);

        return this.callStack.get(index, level);
    }

    void setCallEntry(int index, int level, int returnPosition) {
        this.callStack.set(index, level, returnPosition);
    }

    private void begin(@NotNull Entity entity,
                       @NotNull AnimationSet set, @NotNull AnimationKind kind, @NotNull AnimationProgram program, int startPosition,
                       boolean keepCallStack) {
        if (!program.contains(startPosition)) {
            throw Exceptions.newIllegalArgumentException("The position {0} lies outside the program {1}.", startPosition, program);
        }

        int setIndex = this.library.getSets().requireIndex(set);
        int kindIndex = this.library.getKinds().requireIndex(kind);
        int programIndex = this.library.getPrograms().requireIndex(program);

        this.startRaw(entity, setIndex, kindIndex, programIndex, startPosition, keepCallStack);
    }

    private void checkCallLevel(int level) {
        if (level < 0 || level >= this.callStack.getWidth()) {
            throw Exceptions.newIndexOutOfBoundsException("The call stack level must be 0..{0}: {1}", this.callStack.getWidth() - 1, level);
        }
    }
}
