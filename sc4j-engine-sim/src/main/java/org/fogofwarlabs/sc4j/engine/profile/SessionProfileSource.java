package org.fogofwarlabs.sc4j.engine.profile;

import org.fogofwarlabs.sc4j.engine.session.SessionStatistics;
import org.fogofwarlabs.sc4j.engine.session.SessionStatus;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Describes the state of a network session in the reports of a {@link Profile}: the tick and the confirmed tick, the input mode and delay,
 * the rollbacks and the resimulated ticks, the mispredictions and the held ticks so far ({@link SessionStatus#getStatistics()}). It reads the
 * statistics at report time only.
 */
public final class SessionProfileSource implements ProfileSource {
    /**
     * The name of the source in the reports.
     */
    public static final @NotNull String NAME = "network";

    private final @NotNull SessionStatus status;

    /**
     * Creates a {@link SessionProfileSource} instance.
     *
     * @param status the state of the network session
     */
    public SessionProfileSource(@NotNull SessionStatus status) {
        this.status = status;
    }

    /**
     * @return the state of the network session
     */
    public @NotNull SessionStatus getStatus() {
        return this.status;
    }

    /**
     * @return the name of the source in the reports, {@value #NAME}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Describes the source's state for a report of the report interval: the session's statistics so far.
     *
     * @return the description, such as {@code "tick 1200, confirmed 1196, rollback 2, 3 rollbacks (14 resimulated ticks), 1 mispredictions, 0 held"}
     */
    @Override
    public @NotNull String describe() {
        SessionStatistics statistics = this.status.getStatistics();

        return "tick " + statistics.getTick() + ", confirmed " + statistics.getConfirmedTick() + ", " +
               statistics.getInputMode().name().toLowerCase(Locale.ROOT) + " " + statistics.getInputDelay() + ", " +
               statistics.getRollbackCount() + " rollbacks (" + statistics.getResimulatedTicks() + " resimulated ticks), " +
               statistics.getMispredictionCount() + " mispredictions, " + statistics.getHeldTicks() + " held";
    }
}
