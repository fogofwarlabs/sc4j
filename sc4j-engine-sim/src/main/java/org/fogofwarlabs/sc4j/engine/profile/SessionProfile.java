package org.fogofwarlabs.sc4j.engine.profile;

import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionStatus;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Measures one game session in a {@link Profile}: the ticks through a {@link PacerProfile}, the state of a network session
 * ({@link SessionProfileSource}) and the costs of its timeline ({@link SessionStatus#findTimelineCosts()}, {@link TimelineProfileSource}).
 * {@link #start} attaches them and starts a session of the profile unless one runs; {@link #end()} makes the report of the whole session with
 * them, then detaches them.
 * <p>
 * A client measures its game session in the client's profile under the update section. A headless loop, such as a network test, measures it in
 * a profile of its own: it begins and ends the profile's frames and runs the ticks through {@link PacerProfile#runTick}. It is used from the
 * thread of the profile's loop.
 */
public final class SessionProfile {
    private final @NotNull Profile profile;
    private final @NotNull PacerProfile pacerProfile;

    private @Nullable SimulationPacer pacer;
    private final @NotNull List<@NotNull ProfileSource> sources;
    private boolean measuring;

    /**
     * Creates a {@link SessionProfile} instance and adds the sections and counters of the ticks to a profile ({@link PacerProfile}).
     *
     * @param profile the profile
     * @param parent  the section the ticks run in, such as the update of a client's frame, or {@code null} for the whole frame
     * @throws IllegalArgumentException if the parent belongs to another profile or a section of the same name lies within another parent
     * @throws IllegalStateException    if the profile cannot hold more sections or counters
     */
    public SessionProfile(@NotNull Profile profile, @Nullable ProfileSection parent) {
        this.profile      = profile;
        this.pacerProfile = new PacerProfile(profile, parent);

        this.pacer     = null;
        this.sources   = new ArrayList<>();
        this.measuring = false;
    }

    /**
     * @return the profile the session is measured in
     */
    public @NotNull Profile getProfile() {
        return this.profile;
    }

    /**
     * @return the measure of the ticks, which a pacer runs its ticks through and a headless loop its own
     */
    public @NotNull PacerProfile getPacerProfile() {
        return this.pacerProfile;
    }

    /**
     * @return {@code true} if {@link #start} ran with no {@link #end()} or {@link #detach()} since, {@code false} otherwise
     */
    public boolean isMeasuring() {
        return this.measuring;
    }


    /**
     * Measures a game session: the pacer's ticks, the state of the session's network session ({@link GameSession#findNetworkStatus()}) and
     * the costs of its timeline ({@link SessionStatus#findTimelineCosts()}). The pacer and the sources measured before are detached first.
     * Starts a session of the profile unless one runs, so a game session measured again, such as the new game of a replay restarted for a seek
     * back, goes on in the same session of the profile.
     *
     * @param session the game session
     * @param pacer   the pacer of the session's ticks, or {@code null} for a loop that runs its ticks through {@link #getPacerProfile()}
     */
    public void start(@NotNull GameSession session, @Nullable SimulationPacer pacer) {
        SessionStatus status = session.findNetworkStatus();

        this.detach();

        if (pacer != null) {
            pacer.setObserver(this.pacerProfile);
        }

        if (status != null) {
            TimelineCosts costs = status.findTimelineCosts();

            this.sources.add(new SessionProfileSource(status));

            if (costs != null) {
                this.sources.add(new TimelineProfileSource(costs, this.pacerProfile.getTicks()));
            }
        }

        for (ProfileSource source : this.sources) {
            this.profile.addSource(source);
        }

        this.pacer     = pacer;
        this.measuring = true;

        if (!this.profile.isSessionRunning()) {
            this.profile.startSession();
        }
    }

    /**
     * Ends the profile's session with the report of the whole session, which the sources describe ({@link Profile#endSession()}), then
     * detaches the pacer and the sources. Does nothing unless a session is measured.
     *
     * @return the report of the session, or {@code null} if no session is measured or no session of the profile runs
     */
    public @Nullable ProfileReport end() {
        if (!this.measuring) {
            return null;
        }

        ProfileReport report = this.profile.endSession();

        this.detach();

        return report;
    }

    /**
     * Stops measuring the session without a report: detaches the measure of the ticks from the pacer if the pacer still reports to it, and removes the
     * sources from the profile. The profile's session goes on.
     */
    public void detach() {
        SimulationPacer current = this.pacer;

        if (current != null && current.findObserver() == this.pacerProfile) {
            current.setObserver(null);
        }

        for (ProfileSource source : this.sources) {
            this.profile.removeSource(source);
        }

        this.pacer = null;
        this.sources.clear();

        this.measuring = false;
    }
}
