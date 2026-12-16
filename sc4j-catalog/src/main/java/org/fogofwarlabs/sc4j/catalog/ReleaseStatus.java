package org.fogofwarlabs.sc4j.catalog;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseClient;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseRepository;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Holds a running version and how it stands against the latest release.
 * <p>
 * A checking status reads the latest release version once through its {@link ReleaseReader} ({@link #ofRepository}, {@link #ofReader}) as a
 * task of its work lane that starts when its state or latest version is first asked for. A newer latest version gives
 * {@link ReleaseState#UPDATE_AVAILABLE}, another one {@link ReleaseState#UP_TO_DATE}, and a failed read {@link ReleaseState#UNKNOWN}. The
 * getters may be called from any thread.
 */
public final class ReleaseStatus {
    private static final @NotNull Logger LOGGER = Logger.of(ReleaseStatus.class);
    private static final @NotNull String CHECK_LABEL = "release-check";

    /**
     * Creates a {@link ReleaseStatus} instance that checks the running SC4J version against the latest SC4J release on GitHub when it is first
     * asked for.
     *
     * @param lane the lane of the check and its HTTP client, such as the blocking lane of the process
     * @return the created {@link ReleaseStatus} instance
     */
    public static @NotNull ReleaseStatus ofRunningVersion(@NotNull WorkLane lane) {
        return ofReader(Sc4jVersion.CURRENT, ReleaseReader.ofSc4jReleases(lane), lane);
    }

    /**
     * Creates a {@link ReleaseStatus} instance that checks a running version against the latest release of a repository when it is first
     * asked for.
     *
     * @param runningVersion the running version, such as {@code 0.1.3}
     * @param api            the address of the GitHub REST API ({@link ReleaseClient#GITHUB_API})
     * @param repository     the repository whose latest release is checked
     * @param lane           the lane of the check and its HTTP client, such as the blocking lane of the process
     * @return the created {@link ReleaseStatus} instance
     */
    public static @NotNull ReleaseStatus ofRepository(@NotNull SemanticVersion runningVersion,
                                                      @NotNull URI api, @NotNull ReleaseRepository repository, @NotNull WorkLane lane) {
        return ofReader(runningVersion, ReleaseReader.ofRepository(api, repository, lane), lane);
    }

    /**
     * Creates a {@link ReleaseStatus} instance that checks a running version against the latest version a reader gives when it is first asked
     * for.
     *
     * @param runningVersion the running version, such as {@code 0.1.3}
     * @param reader         the reader of the latest release version
     * @param lane           the lane of the check, such as the blocking lane of the process
     * @return the created {@link ReleaseStatus} instance
     */
    public static @NotNull ReleaseStatus ofReader(@NotNull SemanticVersion runningVersion, @NotNull ReleaseReader reader, @NotNull WorkLane lane) {
        return new ReleaseStatus(runningVersion, reader, lane, ReleaseState.CHECKING, null);
    }

    /**
     * Creates a {@link ReleaseStatus} instance whose state never changes. The latest version is given exactly when the state knows it
     * ({@link ReleaseState#isLatestKnown()}).
     *
     * @param runningVersion the running version, such as {@code 0.1.3}
     * @param state          the state
     * @param latestVersion  the latest release version, such as {@code 0.1.4}, or {@code null} if the state does not know it
     * @return the created {@link ReleaseStatus} instance
     * @throws IllegalArgumentException if the state is {@link ReleaseState#CHECKING} or the latest version does not go with the state
     */
    public static @NotNull ReleaseStatus of(@NotNull SemanticVersion runningVersion,
                                            @NotNull ReleaseState state, @Nullable SemanticVersion latestVersion) {
        if (state == ReleaseState.CHECKING || state.isLatestKnown() != (latestVersion != null)) {
            throw Exceptions.newIllegalArgumentException("The release state {0} does not go with the latest version {1}.", state, latestVersion);
        }

        return new ReleaseStatus(runningVersion, null, null, state, latestVersion);
    }


    private final @NotNull SemanticVersion runningVersion;
    private final @Nullable ReleaseReader reader;
    private final @Nullable WorkLane lane;

    private final @NotNull AtomicBoolean started;
    private volatile @Nullable SemanticVersion latestVersion;
    private volatile @NotNull ReleaseState state;

    /**
     * Creates a {@link ReleaseStatus} instance.
     *
     * @param runningVersion the running version
     * @param reader         the reader of the latest release version, or {@code null} for a status that never changes
     * @param lane           the lane of the check, or {@code null} for a status that never changes
     * @param state          the first state
     * @param latestVersion  the first latest version, or {@code null}
     */
    private ReleaseStatus(@NotNull SemanticVersion runningVersion, @Nullable ReleaseReader reader, @Nullable WorkLane lane,
                          @NotNull ReleaseState state, @Nullable SemanticVersion latestVersion) {
        this.runningVersion = runningVersion;
        this.reader         = reader;
        this.lane           = lane;

        this.started       = new AtomicBoolean(reader == null);
        this.latestVersion = latestVersion;
        this.state         = state;
    }

    /**
     * @return the running version, such as {@code 0.1.3} or {@code 0.1.4-SNAPSHOT}
     */
    public @NotNull SemanticVersion getRunningVersion() {
        return this.runningVersion;
    }

    /**
     * Returns how the running version stands against the latest release, starting the check at the first call.
     *
     * @return the state
     */
    public @NotNull ReleaseState getState() {
        this.startCheck();

        return this.state;
    }

    /**
     * Returns the version of the latest release, starting the check at the first call. Read after {@link #getState()}, it is known whenever
     * that state knows it ({@link ReleaseState#isLatestKnown()}).
     *
     * @return the version of the latest release, such as {@code 0.1.4}, or {@code null} while it is not known
     */
    public @Nullable SemanticVersion getLatestVersion() {
        this.startCheck();

        return this.latestVersion;
    }

    private void startCheck() {
        ReleaseReader reader = this.reader;
        WorkLane lane = this.lane;

        if (reader == null || lane == null || !this.started.compareAndSet(false, true)) {
            return;
        }

        try {
            lane.execute(CHECK_LABEL, () -> this.readLatestRelease(reader));
        } catch (IllegalStateException exception) {
            this.state = ReleaseState.UNKNOWN;
        }
    }

    private void readLatestRelease(@NotNull ReleaseReader reader) {
        try {
            SemanticVersion latest = reader.readLatestVersion();
            ReleaseState found = latest.isNewerThan(this.runningVersion) ? ReleaseState.UPDATE_AVAILABLE : ReleaseState.UP_TO_DATE;

            // The latest version is written before the state that makes it known.
            this.latestVersion = latest;
            this.state         = found;

            LOGGER.info("RELEASE: {0}, latest {1} ({2})", this.runningVersion, latest, found);
        } catch (ReleaseException | RuntimeException exception) {
            this.state = ReleaseState.UNKNOWN;

            LOGGER.info("RELEASE: {0}, latest unknown ({1})", this.runningVersion, exception.getMessage());
        }
    }
}
