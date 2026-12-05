package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Names the columns of the visual component ({@link VisualState}) that an animation system declares for the kinds it animates: one key per
 * value, for call stacks of one capacity and one reset rule. Columns that reset on allocation ({@link ColumnReset#ON_ALLOCATE}) give a new or
 * reused slot no visual and no animation; columns that keep their values ({@link ColumnReset#KEEP}) hold what the previous use of the slot left
 * until the game initializes the slot. Kinds that share an instance share its keys, each kind in its own pool.
 * <p>
 * A pool of a game gets the columns from the system that declares them ({@link #declare}); a pool outside a game, such as a system's private
 * pool, is created with the keys ({@link #getKeys()}, {@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator}).
 */
public final class VisualColumns {
    private static final int NO_INDEX = TypeRegistry.NO_INDEX;

    private final int callStackCapacity;
    private final @NotNull ColumnReset reset;

    private final @NotNull ColumnKey<IntColumn> visualType;
    private final @NotNull ColumnKey<IntColumn> frame;

    private final @NotNull ColumnKey<IntColumn> animationSet;
    private final @NotNull ColumnKey<IntColumn> animationKind;
    private final @NotNull ColumnKey<IntColumn> program;
    private final @NotNull ColumnKey<IntColumn> position;
    private final @NotNull ColumnKey<IntColumn> waitTimer;
    private final @NotNull ColumnKey<IntColumn> callDepth;
    private final @NotNull ColumnKey<IntColumn> callStack;
    private final @NotNull ColumnKey<BooleanColumn> running;

    private final @NotNull List<@NotNull ColumnKey<?>> keys;

    /**
     * Creates a {@link VisualColumns} instance.
     *
     * @param callStackCapacity the number of return positions each call stack holds, at least {@code 1}
     * @param reset             what happens to the values of a slot when it is allocated again
     * @throws IllegalArgumentException if the capacity is below {@code 1}
     */
    public VisualColumns(int callStackCapacity, @NotNull ColumnReset reset) {
        if (callStackCapacity < 1) {
            throw Exceptions.newIllegalArgumentException("The call stack capacity must be positive: {0}", callStackCapacity);
        }

        this.callStackCapacity = callStackCapacity;
        this.reset             = reset;

        this.visualType = ColumnKey.ofInt("visual.type", NO_INDEX, reset);
        this.frame      = ColumnKey.ofInt("visual.frame", 0, reset);

        this.animationSet  = ColumnKey.ofInt("visual.animation-set", NO_INDEX, reset);
        this.animationKind = ColumnKey.ofInt("visual.animation-kind", NO_INDEX, reset);
        this.program       = ColumnKey.ofInt("visual.program", NO_INDEX, reset);
        this.position      = ColumnKey.ofInt("visual.position", 0, reset);
        this.waitTimer     = ColumnKey.ofInt("visual.wait", 0, reset);
        this.callDepth     = ColumnKey.ofInt("visual.call-depth", 0, reset);
        this.callStack     = ColumnKey.ofInts("visual.call-stack", callStackCapacity, 0, reset);
        this.running       = ColumnKey.ofBoolean("visual.running", false, reset);

        this.keys = List.of(this.visualType, this.frame,
                            this.animationSet, this.animationKind, this.program, this.position, this.waitTimer,
                            this.callDepth, this.running, this.callStack);
    }

    /**
     * @return the number of return positions each call stack holds
     */
    public int getCallStackCapacity() {
        return this.callStackCapacity;
    }

    /**
     * @return what happens to the values of a slot when it is allocated again
     */
    public @NotNull ColumnReset getReset() {
        return this.reset;
    }

    /**
     * @return the keys of the visual columns in declaration order, unmodifiable; a pool outside a game is created with them
     */
    public @NotNull List<@NotNull ColumnKey<?>> getKeys() {
        return this.keys;
    }


    /**
     * Declares the visual columns for an entity kind, in the order of {@link #getKeys()}. The animation system that animates the entities of the
     * kind calls this from its own column declaration.
     *
     * @param registrar receives the columns
     * @param kind      the entity kind whose entities show a visual
     */
    public void declare(@NotNull ColumnRegistrar registrar, @NotNull EntityKind<?> kind) {
        for (ColumnKey<?> key : this.keys) {
            registrar.addColumn(kind, key);
        }
    }

    @NotNull ColumnKey<IntColumn> getVisualType() {
        return this.visualType;
    }

    @NotNull ColumnKey<IntColumn> getFrame() {
        return this.frame;
    }

    @NotNull ColumnKey<IntColumn> getAnimationSet() {
        return this.animationSet;
    }

    @NotNull ColumnKey<IntColumn> getAnimationKind() {
        return this.animationKind;
    }

    @NotNull ColumnKey<IntColumn> getProgram() {
        return this.program;
    }

    @NotNull ColumnKey<IntColumn> getPosition() {
        return this.position;
    }

    @NotNull ColumnKey<IntColumn> getWaitTimer() {
        return this.waitTimer;
    }

    @NotNull ColumnKey<IntColumn> getCallDepth() {
        return this.callDepth;
    }

    @NotNull ColumnKey<IntColumn> getCallStack() {
        return this.callStack;
    }

    @NotNull ColumnKey<BooleanColumn> getRunning() {
        return this.running;
    }
}
