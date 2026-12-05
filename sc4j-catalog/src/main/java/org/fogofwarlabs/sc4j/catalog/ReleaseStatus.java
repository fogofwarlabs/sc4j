package org.fogofwarlabs.sc4j.catalog;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseClient;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseRepository;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tells a running version and how it stands against the latest release. A checked status reads the version of the latest release once through
 * its {@link ReleaseReader} (the releases of a repository, {@link #ofRepository}, or a source that already read it, {@link #ofReader}, for
 * example the launcher that started the run), on a daemon thread of its own that starts when its state or latest version is first asked for, so
 * a run whose screens never show it reads nothing; a newer latest version is {@link ReleaseState#UPDATE_AVAILABLE}, another one
 * {@link ReleaseState#UP_TO_DATE}, and a failed read leaves the state {@link ReleaseState#UNKNOWN}. The getters may be called from any thread,
 * for example on every frame of a menu that shows the state.
 */
public final class ReleaseStatus {
    private static final @NotNull Logger LOGGER = Logger.of(ReleaseStatus.class);
    private static final @NotNull String CHECK_THREAD_NAME = "sc4j-release-check";

    /**
     * Creates a {@link ReleaseStatus} instance that checks the running SC4J version against the latest SC4J release on GitHub when it is first
     * asked for.
     *
     * @return the created {@link ReleaseStatus} instance
     */
    public static @NotNull ReleaseStatus ofRunningVersion() {
        return ofReader(Sc4jVersion.CURRENT, ReleaseReader.ofSc4jReleases());
    }

    /**
     * Creates a {@link ReleaseStatus} instance that checks a running version against the latest release of a repository when it is first
     * asked for.
     *
     * @param runningVersion the running version, such as {@code 0.1.3}
     * @param api            the address of the GitHub REST API ({@link ReleaseClient#GITHUB_API})
     * @param repository     the repository whose latest release is checked
     * @return the created {@link ReleaseStatus} instance
     */
    public static @NotNull ReleaseStatus ofRepository(@NotNull SemanticVersion runningVersion,
                                                      @NotNull URI api, @NotNull ReleaseRepository repository) {
        return ofReader(runningVersion, ReleaseReader.ofRepository(api, repository));
    }

    /**
     * Creates a {@link ReleaseStatus} instance that checks a running version against the latest version a reader gives when it is first asked
     * for.
     *
     * @param runningVersion the running version, such as {@code 0.1.3}
     * @param reader         the reader of the latest release version
     * @return the created {@link ReleaseStatus} instance
     */
    public static @NotNull ReleaseStatus ofReader(@NotNull SemanticVersion runningVersion, @NotNull ReleaseReader reader) {
        return new ReleaseStatus(runningVersion, reader, ReleaseState.CHECKING, null);
    }

    /**
     * Creates a {@link ReleaseStatus} instance whose state never changes, for a run that reads no release. The latest version is given exactly
     * when the state knows it ({@link ReleaseState#isLatestKnown()}).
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

        return new ReleaseStatus(runningVersion, null, state, latestVersion);
    }


    private final @NotNull SemanticVersion runningVersion;
    private final @Nullable ReleaseReader reader;

    private final @NotNull AtomicBoolean started;
    private volatile @Nullable SemanticVersion latestVersion;
    private volatile @NotNull ReleaseState state;

    /**
     * Creates a {@link ReleaseStatus} instance.
     *
     * @param runningVersion the running version
     * @param reader         the reader of the latest release version, or {@code null} for a status that never changes
     * @param state          the first state
     * @param latestVersion  the first latest version, or {@code null}
     */
    private ReleaseStatus(@NotNull SemanticVersion runningVersion, @Nullable ReleaseReader reader,
                          @NotNull ReleaseState state, @Nullable SemanticVersion latestVersion) {
        this.runningVersion = runningVersion;
        this.reader         = reader;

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

        if (reader == null || !this.started.compareAndSet(false, true)) {
            return;
        }

        Thread thread = new Thread(() -> this.readLatestRelease(reader), CHECK_THREAD_NAME);

        thread.setDaemon(true);
        thread.start();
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
