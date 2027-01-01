package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeListener;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeProcess;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeProgram;
import org.fogofwarlabs.sc4j.launcher.catalog.ModEntry;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.install.ModInstaller;
import org.fogofwarlabs.sc4j.launcher.install.ModReleaseState;
import org.fogofwarlabs.sc4j.launcher.install.ModSource;
import org.fogofwarlabs.sc4j.launcher.launch.RuntimeCommandLine;
import org.fogofwarlabs.sc4j.launcher.launch.RuntimeRun;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValueStore;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeExitCode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Starts and stops the runs of the launcher: one run at a time, with the logged-in account.
 * <p>
 * Starting a mod that is not known to be its latest release asks for confirmation first ({@link #findUnconfirmedState}); the confirmation
 * holds for the jar and version until the launcher exits. Run output is passed from the output thread to the user interface executor. Every
 * method is called on the user interface thread.
 */
public final class RunControl {
    private static final @NotNull String CONFIRMED_VERSION_SEPARATOR = "@";

    /**
     * Passes the events of a runtime process from its output thread to the user interface thread, in order and in batches.
     */
    private final class RunEvents implements RuntimeListener {
        private final @NotNull RuntimeRun run;

        private final @NotNull Queue<@NotNull String> lines;
        private final @NotNull AtomicBoolean scheduled;

        private volatile boolean ended;
        private volatile int status;

        /**
         * Creates a {@link RunEvents} instance.
         *
         * @param run the run the events belong to
         */
        private RunEvents(@NotNull RuntimeRun run) {
            this.run = run;

            this.lines     = new ConcurrentLinkedQueue<>();
            this.scheduled = new AtomicBoolean(false);

            this.ended  = false;
            this.status = 0;
        }

        /**
         * Called when the runtime prints a line on its standard output or standard error.
         *
         * @param line the line without its line terminator
         */
        @Override
        public void onOutput(@NotNull String line) {
            this.lines.add(line);
            this.schedule();
        }

        /**
         * Called once when the runtime process has ended, after its last output line.
         *
         * @param status the process exit status ({@link RuntimeExitCode#fromStatus(int)})
         */
        @Override
        public void onExit(int status) {
            this.status = status;
            this.ended  = true;

            this.schedule();
        }

        private void schedule() {
            if (!this.scheduled.getAndSet(true)) {
                RunControl.this.uiExecutor.execute(this::deliver);
            }
        }

        private void deliver() {
            this.scheduled.set(false);

            String line = this.lines.poll();

            while (line != null) {
                RunControl.this.showOutput(this.run, line);
                line = this.lines.poll();
            }

            if (this.ended && this.lines.isEmpty() && this.run.isRunning()) {
                RunControl.this.finish(this.run, this.status);
            }
        }
    }


    /**
     * Creates the confirmation key of a mod's jar and version ({@link #confirmVersion}).
     *
     * @param entry the mod
     * @return the jar name and the manifest version, joined by {@code @}
     */
    private static @NotNull String getConfirmedVersion(@NotNull ModEntry entry) {
        ModManifest manifest = entry.findManifest();

        return entry.getJarName() + CONFIRMED_VERSION_SEPARATOR + (manifest == null ? "" : manifest.getVersion().toString());
    }


    private final @NotNull LauncherController controller;
    private final @NotNull LauncherServices services;
    private final @NotNull Executor uiExecutor;

    private final @NotNull Set<@NotNull String> confirmedVersions;

    private @Nullable RuntimeRun run;
    private boolean running;

    /**
     * Creates a {@link RunControl} instance with no run.
     *
     * @param controller the launcher's state, which holds the account, the settings and the mods
     * @param services   the launcher's services
     * @param uiExecutor the executor that runs run output on the user interface thread
     */
    RunControl(@NotNull LauncherController controller, @NotNull LauncherServices services, @NotNull Executor uiExecutor) {
        this.controller = controller;
        this.services   = services;
        this.uiExecutor = uiExecutor;

        this.confirmedVersions = new HashSet<>();

        this.run     = null;
        this.running = false;
    }

    /**
     * @return the last run, or {@code null} before the first one
     */
    public @Nullable RuntimeRun findRun() {
        return this.run;
    }

    /**
     * @return {@code true} if a run is running, {@code false} otherwise
     */
    public boolean isRunning() {
        return this.running;
    }


    /**
     * Tests whether a mod can start: it has a manifest, an account is logged in and no run is running.
     *
     * @param entry the mod
     * @return {@code true} if the mod can start, {@code false} otherwise
     */
    public boolean canStart(@NotNull ModEntry entry) {
        return entry.findManifest() != null && this.controller.findAccount() != null && !this.running;
    }

    /**
     * Finds the release state that a run of a mod asks to confirm: a mod not known to be its latest release
     * ({@link ModInstaller#findReleaseState}) asks, unless the user confirmed this jar and version since the launcher started. A release state
     * that cannot be read counts as {@link ModReleaseState#LATEST}.
     *
     * @param entry the mod, with a manifest
     * @return the release state to confirm, or {@code null} if the run starts without asking
     */
    public @Nullable ModReleaseState findUnconfirmedState(@NotNull ModEntry entry) {
        ModReleaseState state;

        try {
            state = this.services.getModInstaller().findReleaseState(entry, this.controller.getMods().findUpdate(entry.getJarName()) != null);
        } catch (IOException exception) {
            state = ModReleaseState.LATEST;
        }

        return state == ModReleaseState.LATEST || this.confirmedVersions.contains(getConfirmedVersion(entry)) ? null : state;
    }

    /**
     * Records the user's confirmation to start a mod's jar and version that is not known to be the latest release. Runs of that jar and
     * version do not ask again until the launcher exits.
     *
     * @param entry the mod, with a manifest
     */
    public void confirmVersion(@NotNull ModEntry entry) {
        this.confirmedVersions.add(getConfirmedVersion(entry));
    }

    /**
     * Starts a run of a mod with the logged-in account: saves the mod's settings form, records the account's use, starts the runtime and
     * lists the mods again. A start that fails is recorded in the run.
     *
     * @param entry the mod
     * @param form  the mod's settings form
     * @return the started run, or {@code null} if the mod cannot start ({@link #canStart})
     */
    public @Nullable RuntimeRun start(@NotNull ModEntry entry, @NotNull SettingsForm form) {
        ModManifest manifest = entry.findManifest();
        Account chosen = this.controller.findAccount();

        if (manifest == null || chosen == null || this.running) {
            return null;
        }

        LauncherTexts texts = this.controller.getTexts();
        InstallLayout install = this.services.getInstall();
        RuntimeCommandLine commandLine = RuntimeCommandLine.create(install, manifest.getId(), entry.getJar(), chosen.getDirectory(),
                                                                   this.services.getNodeRunner().getSettings().isPortMapping(),
                                                                   this.services.findLauncherLinkAddress(),
                                                                   this.services.getTranslation().findActivePresetId(),
                                                                   this.services.getTranslation().getDevice(), texts.getLocale(),
                                                                   RuntimeProgram.getCurrentJavaHome(), OperatingSystemUtils.isCurrentSystemWindows());
        String failure = null;
        String settingsText = "";

        try {
            form.save(new SettingValueStore(manifest.getRunSettings(), new SettingValuesFile(commandLine.getSettingsFile()),
                                            new SettingValuesFile(install.getSharedSettingsFile())));

            settingsText = Files.readString(commandLine.getSettingsFile(), StandardCharsets.UTF_8);
        } catch (IOException | SettingValuesException exception) {
            failure = texts.format("run.settings.failed", commandLine.getSettingsFile(), exception.getMessage());
        }

        try {
            if (failure == null) {
                this.controller.setAccount(this.services.getAccountStore().markUsed(chosen, System.currentTimeMillis()));
            }
        } catch (IOException exception) {
            failure = texts.format("accounts.failed", exception.getMessage());
        }

        RuntimeRun started = new RuntimeRun(texts.localize(manifest.getName()), manifest.getId(), manifest.getVersion().toString(),
                                            this.describeOrigin(entry), commandLine, settingsText, Instant.now());

        this.run = started;

        this.controller.getMods().setSelectedJar(entry.getJarName());
        this.controller.changeSettings(this.controller.getSettings().withLastMod(entry.getJarName()));

        Path missingProgram = commandLine.getCommand().getProgram().findMissingFile();

        if (failure == null && missingProgram != null) {
            failure = texts.format("run.program.missing", missingProgram);
        }

        if (failure == null && this.controller.getSettings().isHighPerformanceGpu()) {
            this.services.getGraphicsPreference().addHighPerformance(commandLine.getCommand().getProgram().getJavaProgram());
        }

        if (failure == null) {
            try {
                started.setProcess(RuntimeProcess.start(commandLine.getCommand(), this.services.getWork(), new RunEvents(started)));
            } catch (IOException | IllegalStateException exception) {
                failure = String.valueOf(exception.getMessage());
            }
        }

        if (failure != null) {
            started.failStart(failure, Instant.now());
        } else {
            this.running = true;

            this.controller.getListener().onRunningChanged();
        }

        this.controller.getMods().refresh();

        return started;
    }

    /**
     * Stops the runtime of a run.
     *
     * @param stopped the run
     */
    public void stop(@NotNull RuntimeRun stopped) {
        RuntimeProcess process = stopped.findProcess();

        if (process != null) {
            process.stop();
        }
    }

    private @NotNull String describeOrigin(@NotNull ModEntry entry) {
        try {
            ModSource source = this.services.getModInstaller().findSource(entry.getJarName());

            return source == null ? entry.getJarName() : source.getRepository().toString();
        } catch (IOException exception) {
            return entry.getJarName();
        }
    }

    private void showOutput(@NotNull RuntimeRun target, @NotNull String line) {
        target.addOutput(line);
        this.controller.getListener().onRunOutput(target, line);
    }

    private void finish(@NotNull RuntimeRun target, int status) {
        LauncherController.Listener listener = this.controller.getListener();

        target.finish(status, Instant.now());
        this.running = false;

        this.controller.getPrompts().closeAll();
        listener.onRunningChanged();
        listener.onRunFinished(target);
    }
}
