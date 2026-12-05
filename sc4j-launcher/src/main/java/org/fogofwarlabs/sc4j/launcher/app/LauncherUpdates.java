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
 * Holds the looks of a running launcher for a newer launcher version, from GitHub releases: the newer version the last look found, the
 * result of the last look the user asked for and why the last update failed. The Update dialog of a newer version opens by itself once per
 * version and run ({@link #isOffered}), unless the player skipped the version. The looks run on the background executor of the
 * {@link LauncherServices}, and their results come back on the user interface executor; every method is called on the user interface thread.
 * Each look also tells the services' release service ({@link LauncherReleaseService}) the latest version it read, which the runtimes ask for.
 */
public final class LauncherUpdates {
    /**
     * Tells whether the launcher opens the Update dialog of a newer version by itself: once per version and run, while an account is logged in
     * and no game runs, and not for the version the player chose to skip.
     *
     * @param update   the newer version the check found, or {@code null} when the launcher is up to date
     * @param settings the launcher settings, which name the skipped version
     * @param loggedIn whether an account is logged in
     * @param running  whether a game runs
     * @param offered  the version whose dialog was opened in this run already, or {@code null} when none was
     * @return {@code true} if the dialog opens, {@code false} otherwise
     */
    static boolean isOffered(@Nullable LauncherRelease update, @NotNull LauncherSettings settings, boolean loggedIn, boolean running,
                             @Nullable SemanticVersion offered) {
        return update != null && loggedIn && !running && (offered == null || !offered.toString().equals(update.getVersion().toString())) &&
               !settings.isSkipped(update.getVersion());
    }

    /**
     * Looks for a newer launcher version and ends the release service's look with the version of the latest release it read
     * ({@link LauncherReleaseService#finishLook}): also when the release lacks the package of this platform, and without a version when the
     * release cannot be read.
     *
     * @param updater        the launcher updater
     * @param releaseService the release service whose look started ({@link LauncherReleaseService#startLook})
     * @param repository     the update repository
     * @param runningVersion the running launcher's version, or {@code null} when it is not a semantic version
     * @return the newer release, or {@code null} when the running launcher is up to date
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
     * Creates a {@link LauncherUpdates} instance before any look.
     *
     * @param controller the launcher's state, which holds the settings, the account and the run
     * @param services   the launcher's services
     * @param uiExecutor runs the results of the looks on the user interface thread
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
     * @return the newer launcher version the last look found, or {@code null} when the launcher is up to date or no look ended yet
     */
    public @Nullable LauncherRelease getAvailable() {
        return this.available;
    }

    /**
     * @return {@code true} if a look for a newer launcher version runs, {@code false} otherwise
     */
    public boolean isChecking() {
        return this.checking;
    }

    /**
     * @return why the last look the user asked for failed, or {@code null} when it did not
     */
    public @Nullable ReleaseProblem getProblem() {
        return this.problem;
    }

    /**
     * @return {@code true} if the last look the user asked for found the launcher up to date, {@code false} otherwise
     */
    public boolean isCurrent() {
        return this.current;
    }

    /**
     * @return why the last update failed, or {@code null} when it did not fail
     */
    public @Nullable String getFailure() {
        return this.failure;
    }

    /**
     * @return the newer launcher version that the update notice shows: once logged in and unless the player skipped it, or {@code null}
     */
    public @Nullable LauncherRelease getNotified() {
        LauncherRelease found = this.available;
        boolean loggedIn = this.controller.getAccount() != null;

        return found != null && loggedIn && !this.controller.getSettings().isSkipped(found.getVersion()) ? found : null;
    }


    /**
     * Takes why the last update failed and removes what downloads and updates left; called once per run of the launcher.
     */
    void cleanUp() {
        LauncherUpdater updater = this.services.getLauncherUpdater();

        this.failure = updater.takeFailure();

        updater.cleanUp();
    }

    /**
     * Looks for a newer launcher version in the background, as the user asked: saves the update source, shows the result and opens the Update
     * dialog of a newer version.
     *
     * @param source the update source as typed
     */
    public void check(@NotNull String source) {
        this.check(source, true);
    }

    /**
     * Looks for a newer launcher version in the background. A check the user asked for saves the update source, shows its result and opens
     * the Update dialog of a newer version; the automatic check fails quietly and offers a newer version ({@link #isOffered}).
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

        this.services.getBackgroundExecutor().execute(() -> {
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
     * Opens the Update dialog of the newer launcher version by itself when it is offered ({@link #isOffered}).
     */
    public void offer() {
        boolean loggedIn = this.controller.getAccount() != null;
        boolean running = this.controller.getRuns().isRunning();

        if (isOffered(this.available, this.controller.getSettings(), loggedIn, running, this.offeredVersion)) {
            this.open();
        }
    }

    /**
     * Opens the Update dialog of the newer launcher version, when there is one.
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
     * Skips a launcher version: its dialog no longer opens by itself and its notice hides.
     *
     * @param skipped the skipped version
     */
    public void skip(@NotNull LauncherRelease skipped) {
        this.controller.changeSettings(this.controller.getSettings().withSkippedVersion(skipped.getVersion()));
        this.controller.getListener().onNoticesChanged();
    }
}
