package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;

/**
 * Marks a section of the calling thread that must not wait for the user, such as the frame loop of a client or a simulation tick. Code that would
 * wait reads {@link #isActive()} and refuses at once instead. Sections nest; each closes once, on the thread that entered it. Entering allocates
 * nothing after the first section of a thread:
 * {@snippet lang = "java":
 * try (var ignored = NoWaitSection.enter()) {
 *     runFrames();
 * }
 *}
 */
public final class NoWaitSection implements AutoCloseable {
    /**
     * The section inside another one of its thread, which changes nothing.
     */
    private static final @NotNull NoWaitSection NESTED = new NoWaitSection();
    /**
     * The outermost section of each thread.
     */
    private static final @NotNull ThreadLocal<@NotNull NoWaitSection> OUTERMOST = ThreadLocal.withInitial(NoWaitSection::new);

    /**
     * @return {@code true} if the calling thread is inside a section, {@code false} otherwise
     */
    public static boolean isActive() {
        return OUTERMOST.get().active;
    }

    /**
     * Enters a section on the calling thread.
     *
     * @return the section, which the caller closes
     */
    public static @NotNull NoWaitSection enter() {
        NoWaitSection section = OUTERMOST.get();

        if (section.active) {
            return NESTED;
        }

        section.active = true;

        return section;
    }


    private boolean active;

    private NoWaitSection() {
        this.active = false;
    }

    /**
     * Leaves the section. A section inside another one and a call on another thread change nothing.
     */
    @Override
    public void close() {
        if (OUTERMOST.get() == this) {
            this.active = false;
        }
    }
}
