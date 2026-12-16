package org.fogofwarlabs.sc4j.engine.client.host;

import org.fogofwarlabs.sc4j.engine.profile.Profile;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSection;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the frame profile a {@link ClientHost} measures the frames of a {@link HostApplication} in ({@link ClientHost#run}): the profile with
 * the {@value ClientHost#EVENTS_SECTION} section of the polls and the {@value ClientHost#PACE_SECTION} section of the wait under the frame rate
 * limit, the profile's idle section. The owner of the profile's section layout adds both sections, the application's own sections between them.
 */
public final class HostProfile {
    /**
     * The name of the loop of a detached profile in its reports.
     */
    public static final @NotNull String DETACHED_LOOP_NAME = "host";

    /**
     * Creates a {@link HostProfile} instance over a new profile that only the host measures, for an application that reads no profile.
     *
     * @return the created {@link HostProfile} instance
     */
    public static @NotNull HostProfile createDetached() {
        Profile profile = new Profile(DETACHED_LOOP_NAME, Profile.DEFAULT_REPORT_INTERVAL);
        ProfileSection events = profile.addSection(ClientHost.EVENTS_SECTION);
        ProfileSection pace = profile.addSection(ClientHost.PACE_SECTION);

        return new HostProfile(profile, events, pace);
    }

    private final @NotNull Profile profile;
    private final @NotNull ProfileSection eventsSection;
    private final @NotNull ProfileSection paceSection;

    /**
     * Creates a {@link HostProfile} instance over the sections of a profile; the pace section becomes the profile's idle section
     * ({@link Profile#setIdleSection}).
     *
     * @param profile       the profile of the frames
     * @param eventsSection the section of the polls of the window events, {@value ClientHost#EVENTS_SECTION}
     * @param paceSection   the section of the wait under the frame rate limit, {@value ClientHost#PACE_SECTION}
     */
    public HostProfile(@NotNull Profile profile, @NotNull ProfileSection eventsSection, @NotNull ProfileSection paceSection) {
        this.profile       = profile;
        this.eventsSection = eventsSection;
        this.paceSection   = paceSection;

        profile.setIdleSection(paceSection);
    }

    /**
     * @return the profile of the frames
     */
    public @NotNull Profile getProfile() {
        return this.profile;
    }

    /**
     * @return the section of the polls of the window events
     */
    public @NotNull ProfileSection getEventsSection() {
        return this.eventsSection;
    }

    /**
     * @return the section of the wait under the frame rate limit, the profile's idle section
     */
    public @NotNull ProfileSection getPaceSection() {
        return this.paceSection;
    }
}
