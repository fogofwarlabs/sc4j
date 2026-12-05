package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Reuses the contexts of the nested updates of an interpreter ({@link AnimationInterpreter}): one context per nesting level, created the first
 * time the level is entered and entered again by every later update at that level, so updating allocates nothing once each level was reached.
 * <p>
 * An update enters the next level when it starts to run instructions ({@link #enter()}) and leaves it when it returns, also when it fails
 * ({@link #exit()}, in a {@code finally} block). An update that an instruction starts while another one runs, of another entity or of the same
 * one, is the next level; the update that started it holds the current context until then ({@link #findCurrent()}), for example to share its
 * instruction budget. The engine {@link AnimationRunner} keeps its contexts in one; a game's own interpreter keeps its contexts in another.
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
     * @param factory creates the context of a level the first time the level is entered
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
     * Returns the context of the innermost entered level: the update that runs now, which starts a nested one.
     *
     * @return the context, or {@code null} if no level is entered
     */
    public @Nullable C findCurrent() {
        return this.depth > 0 ? this.contexts.get(this.depth - 1) : null;
    }


    /**
     * Enters the next level: takes its context, creating it the first time the level is entered.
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
     * Leaves the innermost entered level; its context stays for the next update at the level.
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
