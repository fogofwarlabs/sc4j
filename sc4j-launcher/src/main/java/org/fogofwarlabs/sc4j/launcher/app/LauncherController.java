package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkConnectivity;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.NodeListProblem;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.NodeListReading;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.launcher.launch.RuntimeRun;
import org.fogofwarlabs.sc4j.launcher.nodes.NodePingResult;
import org.fogofwarlabs.sc4j.launcher.nodes.NodePinger;
import org.fogofwarlabs.sc4j.launcher.session.LauncherSessionView;
import org.fogofwarlabs.sc4j.launcher.settings.LauncherSettings;
import org.fogofwarlabs.sc4j.launcher.settings.WindowState;
import org.fogofwarlabs.sc4j.launcher.update.LauncherRelease;
import org.fogofwarlabs.sc4j.launcher.update.LauncherUpdater;
import org.fogofwarlabs.sc4j.net.nat.firewall.FirewallState;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationDevice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Holds the state of a running launcher and runs its actions, apart from any view: the launcher settings, the node list (the shipped seed
 * list until the user saves a node list), the logged-in account and its session with the network and firewall warnings, and the periodic looks
 * for updates. The mods of the install ({@link InstalledMods}), the looks for a newer launcher version ({@link LauncherUpdates}) and the runs
 * ({@link RunControl}) are parts of it. Background work (pings and looks for updates) runs on the background executor of the
 * {@link LauncherServices}; its results, the session's changes and the run's output come to the state on the user interface executor. Every
 * method is called on the user interface thread, and the {@link Listener} is called there too.
 * <p>
 * Updates come from GitHub releases ({@link #startChecks}, at the start and periodically). The first time in a run that the session finds the
 * network restricted ({@link LinkConnectivity#RESTRICTED}), the network warning shows until the user closes it or the session finds direct
 * connections working ({@link LinkConnectivity#DIRECT}, {@link LinkConnectivity#OPEN}); while the firewall has no rule for the launcher or
 * blocks it ({@link FirewallState#NO_RULE}, {@link FirewallState#BLOCKED}), the firewall warning shows until the user closes it for the run.
 */
public final class LauncherController {
    /**
     * The time between two automatic looks for a newer launcher version and newer mod releases while the launcher runs.
     */
    private static final @NotNull Duration UPDATE_CHECK_PERIOD = Duration.ofMinutes(30);
    /**
     * The time between two tests whether the automatic look is due ({@link #isUpdateCheckDue}); short, so that a look missed while the
     * computer slept follows soon after it wakes.
     */
    private static final @NotNull Duration UPDATE_CHECK_TICK = Duration.ofMinutes(5);

    /**
     * Receives the changes of the launcher's state that its view shows, on the user interface thread. Every method does nothing by default.
     */
    public interface Listener {
        /**
         * Called after the session of the logged-in account published new views.
         */
        default void onSessionChanged() {
        }

        /**
         * Called when the launcher's notices changed: a settings file problem, why the last update failed, a newer launcher version, the
         * network warning or the firewall warning.
         */
        default void onNoticesChanged() {
        }

        /**
         * Called after the mods folder was scanned again ({@link InstalledMods#getCatalog}).
         */
        default void onCatalogChanged() {
        }

        /**
         * Called when the newer releases of the installed mods changed ({@link InstalledMods#getUpdateTags}).
         */
        default void onModUpdatesChanged() {
        }

        /**
         * Called when a look for a newer launcher version started or ended ({@link LauncherUpdates#isChecking}).
         */
        default void onUpdateStatusChanged() {
        }

        /**
         * Called when the launcher opens the Update dialog of a newer launcher version.
         *
         * @param release the newer version
         */
        default void onLauncherUpdateOpened(@NotNull LauncherRelease release) {
        }

        /**
         * Called when a game started or ended ({@link RunControl#isRunning}).
         */
        default void onRunningChanged() {
        }

        /**
         * Called when the runtime of a run printed a line, after the run recorded it.
         *
         * @param run  the run
         * @param line the line without its line terminator
         */
        default void onRunOutput(@NotNull RuntimeRun run, @NotNull String line) {
        }

        /**
         * Called when the runtime of a run ended, after the run recorded its end.
         *
         * @param run the run
         */
        default void onRunFinished(@NotNull RuntimeRun run) {
        }
    }


    /**
     * Tells whether the periodic look for a newer launcher version is due: {@link #UPDATE_CHECK_PERIOD} after the last automatic look.
     *
     * @param lastCheck when the last automatic look started, or {@code null} before the first one
     * @param now       the current time
     * @return {@code true} if the look is due, {@code false} otherwise
     */
    static boolean isUpdateCheckDue(@Nullable Instant lastCheck, @NotNull Instant now) {
        return lastCheck == null || !now.isBefore(lastCheck.plus(UPDATE_CHECK_PERIOD));
    }


    private final @NotNull LauncherServices services;
    private final @NotNull Executor uiExecutor;

    private @NotNull Listener listener;

    private @Nullable String settingsProblem;
    private @NotNull LauncherSettings settings;
    private @NotNull LauncherTexts texts;

    private @Nullable NodeListProblem nodesProblem;
    private @NotNull List<@NotNull ConfiguredNode> nodes;

    private final @NotNull InstalledMods mods;
    private final @NotNull LauncherUpdates updates;
    private final @NotNull RunControl runs;

    private @Nullable Account account;
    private @Nullable LauncherSessionView session;

    private boolean networkWarned;
    private boolean networkWarningShown;

    private @NotNull FirewallState shownFirewall;
    private boolean firewallDismissed;

    private @Nullable Instant lastUpdateCheck;
    private @Nullable ScheduledFuture<?> updateCheckTimer;

    /**
     * Creates a {@link LauncherController} instance, reads the install's launcher settings, node list and mods, and gives the translation the
     * device and preset of the launcher settings.
     *
     * @param services   the launcher's services
     * @param uiExecutor runs the results of the background work and the run's output on the user interface thread
     */
    public LauncherController(@NotNull LauncherServices services, @NotNull Executor uiExecutor) {
        this.services   = services;
        this.uiExecutor = uiExecutor;

        this.listener = new Listener() {
        };

        this.settingsProblem = null;
        this.settings        = this.readSettings();
        this.texts           = LauncherTexts.of(UiLanguage.select(this.settings.getLanguage(), Locale.getDefault()));

        this.nodesProblem = null;
        this.nodes        = this.readNodes();

        this.mods    = new InstalledMods(this, services, uiExecutor, this.settings.getLastMod());
        this.updates = new LauncherUpdates(this, services, uiExecutor);
        this.runs    = new RunControl(this, services, uiExecutor);

        this.account = null;
        this.session = null;

        this.networkWarned       = false;
        this.networkWarningShown = false;

        this.shownFirewall     = FirewallState.CHECKING;
        this.firewallDismissed = false;

        this.lastUpdateCheck  = null;
        this.updateCheckTimer = null;

        this.services.getTranslation().setDevice(this.settings.getTranslationDevice());
        this.services.getTranslation().choose(this.settings.getTranslationPreset());
    }

    /**
     * @return the launcher's services
     */
    public @NotNull LauncherServices getServices() {
        return this.services;
    }

    /**
     * @return the listener of the state's changes
     */
    @NotNull Listener getListener() {
        return this.listener;
    }

    /**
     * Sets the listener of the state's changes.
     *
     * @param listener the listener
     */
    public void setListener(@NotNull Listener listener) {
        this.listener = listener;
    }

    /**
     * @return the texts in the language of the launcher settings, or of the operating system when the settings name none
     */
    public @NotNull LauncherTexts getTexts() {
        return this.texts;
    }

    /**
     * @return the launcher settings
     */
    public @NotNull LauncherSettings getSettings() {
        return this.settings;
    }

    /**
     * @return why the launcher settings could not be read or saved, or {@code null} when they could
     */
    public @Nullable String getSettingsProblem() {
        return this.settingsProblem;
    }

    /**
     * @return the node list
     */
    public @NotNull List<@NotNull ConfiguredNode> getNodes() {
        return this.nodes;
    }

    /**
     * @return why the node list could not be read, or {@code null} when it could
     */
    public @Nullable NodeListProblem getNodesProblem() {
        return this.nodesProblem;
    }

    /**
     * @return the mods of the install, the mod selected last and the newer releases of the mods
     */
    public @NotNull InstalledMods getMods() {
        return this.mods;
    }

    /**
     * @return the looks for a newer launcher version
     */
    public @NotNull LauncherUpdates getUpdates() {
        return this.updates;
    }

    /**
     * @return the runs of the mods
     */
    public @NotNull RunControl getRuns() {
        return this.runs;
    }

    /**
     * @return the logged-in account, or {@code null} on the login step
     */
    public @Nullable Account getAccount() {
        return this.account;
    }

    /**
     * Sets the logged-in account after its use was recorded.
     *
     * @param used the account, with its use recorded
     */
    void setAccount(@NotNull Account used) {
        this.account = used;
    }

    /**
     * @return the session of the logged-in account, or {@code null} on the login step
     */
    public @Nullable LauncherSessionView getSession() {
        return this.session;
    }

    /**
     * @return {@code true} if the network warning shows, {@code false} otherwise
     */
    public boolean isNetworkWarningShown() {
        return this.networkWarningShown && this.account != null;
    }

    /**
     * @return {@code true} if the firewall warning shows, {@code false} otherwise
     */
    public boolean isFirewallWarningShown() {
        return (this.shownFirewall == FirewallState.NO_RULE || this.shownFirewall == FirewallState.BLOCKED) && this.account != null &&
               !this.firewallDismissed;
    }


    /**
     * Logs in: opens the account's session, whose changes come to the listener from then on, and opens its chat in the display language.
     *
     * @param loggedIn the account, with its use recorded
     * @param prepare  called with the opened session before its chat opens, to build the views of the session
     * @return the opened session
     */
    public @NotNull LauncherSessionView logIn(@NotNull Account loggedIn, @NotNull Consumer<@NotNull LauncherSessionView> prepare) {
        LauncherSessionView opened = this.services.getOpenSession().apply(loggedIn);

        this.account = loggedIn;
        this.session = opened;

        prepare.accept(opened);
        opened.setOnChanged(this::onSessionChanged);
        opened.openChat(this.texts.getLocale());

        return opened;
    }

    /**
     * Follows the session's new views: updates the network and firewall warnings, then tells the listener.
     */
    private void onSessionChanged() {
        LauncherSessionView opened = this.session;
        LinkConnectivity connectivity = opened == null ? LinkConnectivity.UNKNOWN : opened.getSelf().getConnectivity();
        FirewallState firewall = opened == null ? FirewallState.CHECKING : opened.getSelf().getFirewall();
        boolean noticesChanged = false;

        if (connectivity == LinkConnectivity.RESTRICTED && !this.networkWarned) {
            this.networkWarned       = true;
            this.networkWarningShown = true;
            noticesChanged           = true;
        } else if ((connectivity == LinkConnectivity.DIRECT || connectivity == LinkConnectivity.OPEN) && this.networkWarningShown) {
            this.networkWarningShown = false;
            noticesChanged           = true;
        }

        if (firewall != this.shownFirewall) {
            this.shownFirewall = firewall;
            noticesChanged     = true;
        }

        this.listener.onSessionChanged();

        if (noticesChanged) {
            this.listener.onNoticesChanged();
        }
    }

    /**
     * Logs out: closes the account's session and frees the account. A running game keeps running.
     */
    public void closeSession() {
        LauncherSessionView closed = this.session;

        this.networkWarningShown = false;
        this.shownFirewall       = FirewallState.CHECKING;
        this.session             = null;
        this.account             = null;

        if (closed != null) {
            closed.setOnChanged(null);
            closed.close();
        }
    }

    /**
     * Hides the network warning for the run.
     */
    public void closeNetworkWarning() {
        this.networkWarningShown = false;

        this.listener.onNoticesChanged();
    }

    /**
     * Hides the firewall warning for the run.
     */
    public void closeFirewallWarning() {
        this.firewallDismissed = true;

        this.listener.onNoticesChanged();
    }

    /**
     * Asks the user's approval to allow the launcher through the firewall ({@link LauncherSessionView#requestFirewallAllow()}).
     */
    public void requestFirewallAllow() {
        LauncherSessionView opened = this.session;

        if (opened != null) {
            opened.requestFirewallAllow();
        }
    }


    /**
     * Runs the checks of the launcher's start, once per run: takes why the last update failed, removes what downloads and updates left, and,
     * in the background and quietly on failure, looks for a newer version of the launcher (release builds only,
     * {@link LauncherUpdater#isAutomaticCheckAllowed}) and for newer releases of the mods installed from releases. The two looks are repeated
     * every {@link #UPDATE_CHECK_PERIOD} until {@link #stopChecks}.
     */
    public void startChecks() {
        ScheduledExecutorService executor = this.services.getBackgroundExecutor();
        long tick = UPDATE_CHECK_TICK.toMillis();

        this.updates.cleanUp();
        this.listener.onNoticesChanged();
        this.runAutomaticChecks();

        this.updateCheckTimer = executor.scheduleAtFixedRate(() -> this.uiExecutor.execute(this::runAutomaticChecks),
                                                             tick, tick, TimeUnit.MILLISECONDS);
    }

    /**
     * Stops the periodic looks for updates.
     */
    public void stopChecks() {
        ScheduledFuture<?> timer = this.updateCheckTimer;

        if (timer != null) {
            timer.cancel(false);

            this.updateCheckTimer = null;
        }
    }

    /**
     * Looks for a newer launcher version and newer mod releases when the look is due ({@link #isUpdateCheckDue}) and no look for a newer
     * launcher version runs.
     */
    private void runAutomaticChecks() {
        Instant now = Instant.now();

        if (this.updates.isChecking() || !isUpdateCheckDue(this.lastUpdateCheck, now)) {
            return;
        }

        this.lastUpdateCheck = now;

        if (LauncherUpdater.isAutomaticCheckAllowed(SemanticVersion.parseTag(this.services.getVersion()))) {
            this.updates.check(this.settings.getUpdateRepository(), false);
        }

        this.mods.checkUpdates();
    }


    /**
     * Changes the UI language and saves it, and scans the mods again, as their settings are checked for the display language
     * ({@link InstalledMods#refresh}); the view builds its texts again ({@link #getTexts}).
     *
     * @param language the chosen language, or {@code null} to follow the operating system
     */
    public void changeLanguage(@Nullable UiLanguage language) {
        this.texts = LauncherTexts.of(UiLanguage.select(language, Locale.getDefault()));

        this.changeSettings(this.settings.withLanguage(language));
        this.mods.refresh();
    }

    /**
     * Mutes the chat notification sound or turns it on again, and saves it.
     *
     * @param muted whether the chat notification sound is muted
     */
    public void setChatSoundMuted(boolean muted) {
        this.changeSettings(this.settings.withChatSoundMuted(muted));
    }

    /**
     * Turns the high-performance GPU of games on or off and saves it; turning it off removes the graphics preference that the runs wrote.
     *
     * @param highPerformanceGpu whether games run on the high-performance GPU
     */
    public void setHighPerformanceGpu(boolean highPerformanceGpu) {
        this.changeSettings(this.settings.withHighPerformanceGpu(highPerformanceGpu));

        if (!highPerformanceGpu) {
            this.services.getGraphicsPreference().removeHighPerformance(RunControl.getRuntimeProgram());
        }
    }

    /**
     * Chooses the model the chat is translated with and saves it.
     *
     * @param presetId the id of the chosen preset, or {@code null} for Off
     */
    public void setTranslationPreset(@Nullable String presetId) {
        this.changeSettings(this.settings.withTranslationPreset(presetId));
        this.services.getTranslation().choose(presetId);
    }

    /**
     * Chooses the device the translation model runs on and saves it.
     *
     * @param device the chosen device
     */
    public void setTranslationDevice(@NotNull TranslationDevice device) {
        this.changeSettings(this.settings.withTranslationDevice(device));
        this.services.getTranslation().setDevice(device);
    }

    /**
     * Saves the window state and the mod selected last.
     *
     * @param window the window state
     */
    public void saveWindow(@NotNull WindowState window) {
        this.changeSettings(this.settings.withWindow(window).withLastMod(this.mods.getSelectedJar()));
    }

    /**
     * Saves the node list.
     *
     * @param changed the new node list
     * @return the reason the list could not be saved, or {@code null} when it was saved
     */
    public @Nullable String saveNodes(@NotNull List<@NotNull ConfiguredNode> changed) {
        try {
            this.services.getNodesFile().write(changed);
        } catch (IOException exception) {
            return String.valueOf(exception.getMessage());
        }

        this.nodes        = List.copyOf(changed);
        this.nodesProblem = null;

        return null;
    }

    /**
     * Pings nodes in the background; each ping opens its socket only for the ping.
     *
     * @param pinged  the nodes to ping
     * @param results receives one result per node, in the order of the nodes, on the user interface thread
     */
    public void pingNodes(@NotNull List<@NotNull ConfiguredNode> pinged, @NotNull Consumer<@NotNull List<@NotNull NodePingResult>> results) {
        this.services.getBackgroundExecutor().execute(() -> {
            List<NodePingResult> answered = NodePinger.createDefault().ping(pinged);

            this.uiExecutor.execute(() -> results.accept(answered));
        });
    }

    /**
     * Changes the launcher settings and saves them; a failed save shows as the settings problem.
     *
     * @param changed the changed settings
     */
    void changeSettings(@NotNull LauncherSettings changed) {
        this.settings = changed;

        try {
            this.services.getSettingsFile().write(this.settings);

            this.settingsProblem = null;
        } catch (IOException exception) {
            this.settingsProblem = exception.getMessage();
        }
    }


    private @NotNull LauncherSettings readSettings() {
        try {
            return this.services.getSettingsFile().read();
        } catch (IOException exception) {
            this.settingsProblem = exception.getMessage();

            return LauncherSettings.DEFAULT;
        }
    }

    private @NotNull List<@NotNull ConfiguredNode> readNodes() {
        NodeListReading reading = this.services.getNodesFile().selectExistingOr(this.services.getSeedsFile()).read();

        this.nodesProblem = reading.getProblem();

        return reading.getNodes();
    }
}
