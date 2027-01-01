package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.ReleaseCheck;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseProblem;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseRepository;
import org.fogofwarlabs.sc4j.launcher.settings.LauncherSettings;
import org.fogofwarlabs.sc4j.launcher.update.LauncherRelease;
import org.fogofwarlabs.sc4j.launcher.update.LauncherReleaseService;
import org.fogofwarlabs.sc4j.launcher.update.LauncherUpdater;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.Executor;

/**
 * Holds the launcher update checks against GitHub releases: the newer version found by the last check, the result of the last check the user
 * asked for and the last update failure.
 * <p>
 * The Update dialog of a newer version opens automatically once per version while the launcher runs ({@link #isOffered}), unless the user
 * skipped the version. Checks run on the background lane of the {@link LauncherServices} and deliver their results on the user interface executor.
 * Every method is called on the user interface thread. Each check also passes the latest version it read to the release service
 * ({@link LauncherReleaseService}), which the runtimes query.
 */
public final class LauncherUpdates {
    /**
     * Tests whether the Update dialog of a newer version opens automatically: once per version while the launcher runs, while an account is
     * logged in and no run is running, and not for the skipped version.
     *
     * @param update   the newer version found by the check, or {@code null} if the launcher is up to date
     * @param settings the launcher settings, which name the skipped version
     * @param loggedIn whether an account is logged in
     * @param running  whether a run is running
     * @param offered  the version whose dialog was already opened since the launcher started, or {@code null} if none
     * @return {@code true} if the dialog opens, {@code false} otherwise
     */
    static boolean isOffered(@Nullable LauncherRelease update, @NotNull LauncherSettings settings, boolean loggedIn, boolean running,
                             @Nullable SemanticVersion offered) {
        return update != null && loggedIn && !running && (offered == null || !offered.toString().equals(update.getVersion().toString())) &&
               !settings.isSkipped(update.getVersion());
    }

    /**
     * Checks for a newer launcher version and finishes the release service's look with the version of the latest release read
     * ({@link LauncherReleaseService#finishLook}), also if the release lacks the package of this platform, and with {@code null} if the release
     * cannot be read.
     *
     * @param updater        the launcher updater
     * @param releaseService the release service whose look started ({@link LauncherReleaseService#startLook})
     * @param repository     the update repository
     * @param runningVersion the running launcher's version, or {@code null} if it is not a semantic version
     * @return the newer release, or {@code null} if the running launcher is up to date
     * @throws ReleaseException if the release cannot be read, its tag is not a version, or it lacks the package of this platform or the package's checksum file
     */
    static @Nullable LauncherRelease look(@NotNull LauncherUpdater updater, @NotNull LauncherReleaseService releaseService,
                                          @NotNull ReleaseRepository repository, @Nullable SemanticVersion runningVersion) throws ReleaseException {
        SemanticVersion latestVersion = null;

        try {
            ReleaseCheck check = updater.readLatestRelease(repository, runningVersion);

            latestVersion = check.getLatestVersion();

            return updater.findUpdate(check);
        } finally {
            releaseService.finishLook(latestVersion);
        }
    }


    private final @NotNull LauncherController controller;
    private final @NotNull LauncherServices services;
    private final @NotNull Executor uiExecutor;

    private @Nullable LauncherRelease available;
    private @Nullable SemanticVersion offeredVersion;

    private boolean checking;
    private @Nullable ReleaseProblem problem;
    private boolean current;

    private @Nullable String failure;

    /**
     * Creates a {@link LauncherUpdates} instance with no check run.
     *
     * @param controller the launcher's state, which holds the settings, the account and the runs
     * @param services   the launcher's services
     * @param uiExecutor the executor that runs check results on the user interface thread
     */
    LauncherUpdates(@NotNull LauncherController controller, @NotNull LauncherServices services, @NotNull Executor uiExecutor) {
        this.controller = controller;
        this.services   = services;
        this.uiExecutor = uiExecutor;

        this.available      = null;
        this.offeredVersion = null;

        this.checking = false;
        this.problem  = null;
        this.current  = false;

        this.failure = null;
    }

    /**
     * @return the newer launcher version found by the last check, or {@code null} if the launcher is up to date or no check ended yet
     */
    public @Nullable LauncherRelease findAvailable() {
        return this.available;
    }

    /**
     * @return {@code true} if a launcher update check runs, {@code false} otherwise
     */
    public boolean isChecking() {
        return this.checking;
    }

    /**
     * @return the problem of the last check the user asked for, or {@code null} if it succeeded
     */
    public @Nullable ReleaseProblem findProblem() {
        return this.problem;
    }

    /**
     * @return {@code true} if the last check the user asked for found the launcher up to date, {@code false} otherwise
     */
    public boolean isCurrent() {
        return this.current;
    }

    /**
     * @return the error message of the last launcher update, or {@code null} if it did not fail
     */
    public @Nullable String findFailure() {
        return this.failure;
    }

    /**
     * @return the newer launcher version for the update notice, or {@code null} if there is none, no account is logged in or it is skipped
     */
    public @Nullable LauncherRelease findNotified() {
        LauncherRelease found = this.available;
        boolean loggedIn = this.controller.findAccount() != null;

        return found != null && loggedIn && !this.controller.getSettings().isSkipped(found.getVersion()) ? found : null;
    }


    /**
     * Reads the last update failure and removes leftover downloads and update files. Called once after the launcher starts.
     */
    void cleanUp() {
        LauncherUpdater updater = this.services.getLauncherUpdater();

        this.failure = updater.takeFailure();

        updater.cleanUp();
    }

    /**
     * Checks for a newer launcher version in the background as asked by the user: saves the update source, shows the result and opens the
     * Update dialog of a newer version.
     *
     * @param source the update source as typed
     */
    public void check(@NotNull String source) {
        this.check(source, true);
    }

    /**
     * Checks for a newer launcher version in the background. A check asked by the user saves the update source, shows its result and opens
     * the Update dialog of a newer version. An automatic check fails quietly and offers a newer version ({@link #isOffered}).
     *
     * @param source the update source as typed
     * @param asked  whether the user asked for the check
     */
    void check(@NotNull String source, boolean asked) {
        ReleaseRepository repository = ReleaseRepository.parse(source);

        if (repository == null) {
            this.problem = ReleaseProblem.INVALID_REPOSITORY;
            this.current = false;

            this.controller.getListener().onUpdateStatusChanged();

            return;
        }

        if (asked) {
            this.controller.changeSettings(this.controller.getSettings().withUpdateRepository(repository.toString()));
        }

        LauncherUpdater updater = this.services.getLauncherUpdater();
        LauncherReleaseService releaseService = this.services.getReleaseService();
        SemanticVersion runningVersion = SemanticVersion.parseTag(this.services.getVersion());

        this.checking = true;

        this.controller.getListener().onUpdateStatusChanged();
        releaseService.startLook();

        this.services.getBackgroundLane().execute(() -> {
            try {
                LauncherRelease found = look(updater, releaseService, repository, runningVersion);

                this.uiExecutor.execute(() -> this.finishCheck(found, null, asked));
            } catch (ReleaseException exception) {
                this.uiExecutor.execute(() -> this.finishCheck(null, exception, asked));
            }
        });
    }

    private void finishCheck(@Nullable LauncherRelease found, @Nullable ReleaseException checkFailure, boolean asked) {
        LauncherController.Listener listener = this.controller.getListener();

        this.checking = false;

        if (checkFailure == null) {
            this.available = found;
            this.problem   = null;
            this.current   = found == null && asked;
        } else if (asked) {
            this.problem = checkFailure.getProblem();
            this.current = false;
        }

        listener.onUpdateStatusChanged();
        listener.onNoticesChanged();

        if (asked && found != null) {
            this.open();
        } else {
            this.offer();
        }
    }

    /**
     * Opens the Update dialog of the newer launcher version if it is offered ({@link #isOffered}).
     */
    public void offer() {
        boolean loggedIn = this.controller.findAccount() != null;
        boolean running = this.controller.getRuns().isRunning();

        if (isOffered(this.available, this.controller.getSettings(), loggedIn, running, this.offeredVersion)) {
            this.open();
        }
    }

    /**
     * Opens the Update dialog of the newer launcher version, if there is one.
     */
    public void open() {
        LauncherRelease found = this.available;

        if (found == null) {
            return;
        }

        this.offeredVersion = found.getVersion();

        this.controller.getListener().onLauncherUpdateOpened(found);
    }

    /**
     * Skips a launcher version: its dialog does not open automatically and its notice is hidden.
     *
     * @param skipped the skipped version
     */
    public void skip(@NotNull LauncherRelease skipped) {
        this.controller.changeSettings(this.controller.getSettings().withSkippedVersion(skipped.getVersion()));
        this.controller.getListener().onNoticesChanged();
    }
}
