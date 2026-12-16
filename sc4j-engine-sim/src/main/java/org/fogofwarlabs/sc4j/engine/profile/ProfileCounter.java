package org.fogofwarlabs.sc4j.engine.profile;

import org.jetbrains.annotations.NotNull;

/**
 * Counts one named kind of event in the frames of a {@link Profile}, such as the ticks that ran or the rollbacks. A {@link Profile} creates its
 * counters ({@link Profile#addCounter}).
 * <p>
 * A counter is used from the thread of its profile's loop only.
 */
public final class ProfileCounter {
    private final @NotNull Profile profile;
    private final @NotNull String name;
    private final int index;

    /**
     * Creates a {@link ProfileCounter} instance.
     *
     * @param profile the profile the counter belongs to
     * @param name    the name of the counter in the reports
     * @param index   the index of the counter in its profile
     */
    ProfileCounter(@NotNull Profile profile, @NotNull String name, int index) {
        this.profile = profile;
        this.name    = name;
        this.index   = index;
    }

    /**
     * @return the name of the counter in the reports
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the index of the counter in its profile
     */
    int getIndex() {
        return this.index;
    }


    /**
     * Adds an amount to the counter's count of the frame.
     *
     * @param amount the amount, a negative amount counts as none
     */
    public void add(long amount) {
        this.profile.addCount(this, amount);
    }

    /**
     * Adds one to the counter's count of the frame.
     */
    public void increment() {
        this.profile.addCount(this, 1L);
    }

    /**
     * @return the name of the counter
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
