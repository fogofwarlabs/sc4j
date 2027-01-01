package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Describes a dedicated thread of a work service: its name, lowercase kebab-case and chosen by the owner, its priority, its stack size, the
 * state bound to it and whether its name is numbered. A spec is immutable; each {@code with} method returns a changed copy.
 */
public final class ThreadSpec {
    /**
     * The stack size that leaves the choice to the Java runtime.
     */
    public static final long DEFAULT_STACK_SIZE = 0L;

    /**
     * Creates a {@link ThreadSpec} instance of a thread of normal priority with the default stack size, no binding and no number.
     *
     * @param name the thread's name, such as {@code lan-network}
     * @return the created {@link ThreadSpec} instance
     * @throws IllegalArgumentException if the name is blank
     */
    public static @NotNull ThreadSpec named(@NotNull String name) {
        if (name.isBlank()) {
            throw Exceptions.newIllegalArgumentException("The thread name is blank.");
        }

        return new ThreadSpec(name, WorkPriority.NORMAL, DEFAULT_STACK_SIZE, null, false);
    }


    private final @NotNull String name;
    private final @NotNull WorkPriority priority;
    private final long stackSize;
    private final @Nullable ThreadBinding binding;
    private final boolean numbered;

    private ThreadSpec(@NotNull String name, @NotNull WorkPriority priority, long stackSize, @Nullable ThreadBinding binding, boolean numbered) {
        this.name      = name;
        this.priority  = priority;
        this.stackSize = stackSize;
        this.binding   = binding;
        this.numbered  = numbered;
    }

    /**
     * @return the thread's name, without the number of a numbered spec
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the thread's priority
     */
    public @NotNull WorkPriority getPriority() {
        return this.priority;
    }

    /**
     * @return the thread's stack size in bytes, {@link #DEFAULT_STACK_SIZE} for the Java runtime's choice
     */
    public long getStackSize() {
        return this.stackSize;
    }

    /**
     * @return the state the work service attaches on the thread, or {@code null} for none
     */
    public @Nullable ThreadBinding findBinding() {
        return this.binding;
    }

    /**
     * @return {@code true} if each thread of the spec's name gets the suffix {@code -N} with a number counted per name, {@code false} otherwise
     */
    public boolean isNumbered() {
        return this.numbered;
    }


    /**
     * Creates a {@link ThreadSpec} instance with the values of this spec and another priority.
     *
     * @param priority the thread's priority
     * @return the created {@link ThreadSpec} instance
     */
    public @NotNull ThreadSpec withPriority(@NotNull WorkPriority priority) {
        return new ThreadSpec(this.name, priority, this.stackSize, this.binding, this.numbered);
    }

    /**
     * Creates a {@link ThreadSpec} instance with the values of this spec and another stack size.
     *
     * @param stackSize the thread's stack size in bytes, {@link #DEFAULT_STACK_SIZE} for the Java runtime's choice
     * @return the created {@link ThreadSpec} instance
     * @throws IllegalArgumentException if the stack size is negative
     */
    public @NotNull ThreadSpec withStackSize(long stackSize) {
        if (stackSize < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid thread stack size: {0}", stackSize);
        }

        return new ThreadSpec(this.name, this.priority, stackSize, this.binding, this.numbered);
    }

    /**
     * Creates a {@link ThreadSpec} instance with the values of this spec and the state bound to the thread.
     *
     * @param binding the state the work service attaches on the thread before its body and detaches after it
     * @return the created {@link ThreadSpec} instance
     */
    public @NotNull ThreadSpec withBinding(@NotNull ThreadBinding binding) {
        return new ThreadSpec(this.name, this.priority, this.stackSize, binding, this.numbered);
    }

    /**
     * Creates a {@link ThreadSpec} instance with the values of this spec and numbered threads: each gets the suffix {@code -N}, numbered from
     * {@code 1} per name in the work service.
     *
     * @return the created {@link ThreadSpec} instance
     */
    public @NotNull ThreadSpec withNumbering() {
        return new ThreadSpec(this.name, this.priority, this.stackSize, this.binding, true);
    }
}
