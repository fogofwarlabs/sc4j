package org.fogofwarlabs.sc4j.engine.profile;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Feeds measurements taken elsewhere into a {@link Profile}: at the end of each frame it reads cumulative totals and adds their changes to the
 * profile's sections and counters ({@link #sample}), and at each report it describes a state that is not a time ({@link #describe}), which the
 * report holds under the source's name ({@link #getName}, {@link ProfileNote}). A profile calls its sources on its loop's thread
 * ({@link Profile#addSource}).
 */
public interface ProfileSource {
    /**
     * @return the name of the source in the reports, such as {@code "network"}
     */
    @NotNull String getName();


    /**
     * Adds what changed since the last frame to the profile's sections and counters. The default adds nothing.
     *
     * @param profile the profile whose frame ends
     */
    default void sample(@NotNull Profile profile) {
    }

    /**
     * Describes the source's state for a report of the report interval. The default describes nothing.
     *
     * @return a short text such as {@code "tick 1200, confirmed 1196"}, one line or several separated by line breaks, or {@code null} for nothing
     */
    default @Nullable String describe() {
        return null;
    }

    /**
     * Describes the source's state for the report of a whole session. The default is {@link #describe()}.
     *
     * @return a short text, one line or several separated by line breaks, or {@code null} for nothing
     */
    default @Nullable String describeSession() {
        return this.describe();
    }
}
