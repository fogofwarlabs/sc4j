package org.fogofwarlabs.sc4j.engine.profile;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * Measures one named part of the frames of a {@link Profile}, such as the drawing or the ticks. A section's time in a frame is the time between
 * its {@link #begin()} and {@link #end()} calls plus the time added to it ({@link #add}); its self time leaves out the time of the sections that
 * began and ended inside it and the time added to its children. A {@link Profile} creates its sections ({@link Profile#addSection}).
 * <p>
 * A section is used from the thread of its profile's loop only.
 */
public final class ProfileSection {
    private final @NotNull Profile profile;
    private final @NotNull String name;
    private final @Nullable ProfileSection parent;
    private final int index;

    /**
     * Creates a {@link ProfileSection} instance.
     *
     * @param profile the profile the section belongs to
     * @param name    the name of the section in the reports
     * @param parent  the section whose time contains this section's time, or {@code null} for a section of the whole frame
     * @param index   the index of the section in its profile
     */
    ProfileSection(@NotNull Profile profile, @NotNull String name, @Nullable ProfileSection parent, int index) {
        this.profile = profile;
        this.name    = name;
        this.parent  = parent;
        this.index   = index;
    }

    /**
     * @return the name of the section in the reports
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the section whose time contains this section's time, or {@code null} for a section of the whole frame
     */
    public @Nullable ProfileSection getParent() {
        return this.parent;
    }

    /**
     * @return the moving average of the section's time per frame in nanoseconds, over all frames of the profile, also outside sessions
     */
    public long getRecentNanoseconds() {
        return this.profile.getRecentNanoseconds(this);
    }

    /**
     * @return the profile the section belongs to
     */
    @NotNull Profile getProfile() {
        return this.profile;
    }

    /**
     * @return the index of the section in its profile
     */
    int getIndex() {
        return this.index;
    }


    /**
     * Begins a measured stretch of the section. The caller runs the matching {@link #end()} in a {@code finally} block.
     *
     * @throws IllegalStateException if {@value Profile#MAXIMUM_SECTIONS} measured stretches are open
     */
    public void begin() {
        this.profile.beginSection(this);
    }

    /**
     * Ends the measured stretch the last {@link #begin()} began and adds its time to the section's time of the frame. Sections begun inside it
     * and left open, such as by an exception, end with it.
     *
     * @throws IllegalStateException if the section is not open
     */
    public void end() {
        this.profile.endSection(this);
    }

    /**
     * Runs work as one measured stretch of the section: {@link #begin()}, the work, then {@link #end()} also if the work fails. Allocates nothing
     * itself; a caller on a path that runs every frame passes work it created once.
     *
     * @param work the work
     * @throws IllegalStateException if {@value Profile#MAXIMUM_SECTIONS} measured stretches are open
     */
    public void measure(@NotNull Runnable work) {
        this.begin();

        try {
            work.run();
        } finally {
            this.end();
        }
    }

    /**
     * Runs work that answers as one measured stretch of the section, as {@link #measure(Runnable)} does, and returns its answer.
     *
     * @param work the work
     * @return what the work returned
     * @throws IllegalStateException if {@value Profile#MAXIMUM_SECTIONS} measured stretches are open
     */
    public boolean measure(@NotNull BooleanSupplier work) {
        this.begin();

        try {
            return work.getAsBoolean();
        } finally {
            this.end();
        }
    }

    /**
     * Adds time measured elsewhere to the section's time of the frame, such as the time of a part of a tick read from cumulative totals. The time
     * lies within the parent's time: the parent's self time drops by it.
     *
     * @param nanoseconds the time in nanoseconds, a negative time counts as none
     */
    public void add(long nanoseconds) {
        this.profile.addTime(this, nanoseconds);
    }

    /**
     * @return the name of the section
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
