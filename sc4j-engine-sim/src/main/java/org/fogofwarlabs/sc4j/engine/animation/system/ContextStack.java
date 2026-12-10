package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Reuses the contexts of the nested updates of an {@link AnimationInterpreter}: one context per nesting level, created the first time the
 * level is entered. Once each level was reached, entering allocates nothing.
 * <p>
 * An update enters the next level before it runs instructions ({@link #enter()}) and leaves it when it returns or fails ({@link #exit()}). An
 * update started by an instruction of another update runs one level deeper; {@link #findCurrent()} returns the context of the starting
 * update.
 *
 * @param <C> the context type
 */
public final class ContextStack<C> {
    /**
     * The number of levels the stack holds before it grows.
     */
    private static final int INITIAL_CAPACITY = 4;

    private final @NotNull Supplier<? extends @NotNull C> factory;

    private final @NotNull List<@NotNull C> contexts;
    private int depth;

    /**
     * Creates a {@link ContextStack} instance without entered levels.
     *
     * @param factory the factory of the context of a level, called the first time the level is entered
     */
    public ContextStack(@NotNull Supplier<? extends @NotNull C> factory) {
        this.factory = factory;

        this.contexts = new ArrayList<>(INITIAL_CAPACITY);
        this.depth    = 0;
    }

    /**
     * @return the number of entered levels: {@code 0} while no update runs, one more for each nested update
     */
    public int getDepth() {
        return this.depth;
    }

    /**
     * Returns the context of the innermost entered level.
     *
     * @return the context, or {@code null} if no level is entered
     */
    public @Nullable C findCurrent() {
        return this.depth > 0 ? this.contexts.get(this.depth - 1) : null;
    }


    /**
     * Enters the next level, creating its context the first time.
     *
     * @return the context of the level, as the previous update at the level left it
     */
    public @NotNull C enter() {
        int level = this.depth;

        if (level == this.contexts.size()) {
            this.contexts.add(this.factory.get());
        }

        this.depth = level + 1;

        return this.contexts.get(level);
    }

    /**
     * Leaves the innermost entered level; its context is kept for reuse.
     *
     * @throws IllegalStateException if no level is entered
     */
    public void exit() {
        if (this.depth == 0) {
            throw Exceptions.newIllegalStateException("No level of the context stack is entered.");
        }

        this.depth--;
    }
}
