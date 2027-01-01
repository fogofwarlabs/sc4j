package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.base.work.ScheduledWork;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkConnectivity;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.NodeListProblem;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.NodeListReading;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeProgram;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.launcher.launch.RuntimeRun;
import org.fogofwarlabs.sc4j.launcher.nodelist.NodePingResult;
import org.fogofwarlabs.sc4j.launcher.nodelist.NodePinger;
import org.fogofwarlabs.sc4j.launcher.session.LauncherSessionView;
import org.fogofwarlabs.sc4j.launcher.settings.LauncherSettings;
import org.fogofwarlabs.sc4j.launcher.settings.WindowState;
import org.fogofwarlabs.sc4j.launcher.update.LauncherRelease;
import org.fogofwarlabs.sc4j.launcher.update.LauncherUpdater;
import org.fogofwarlabs.sc4j.net.FirewallState;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationDevice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Holds the state of the launcher independent of any view and runs its actions: the launcher settings, the node list (the shipped seed list
 * until the user saves a node list), the logged-in account and its session, the network and firewall warnings, and the periodic update checks.
 * The mods of the install ({@link InstalledMods}), the launcher update checks ({@link LauncherUpdates}) and the runs ({@link RunControl}) are
 * parts of it.
 * <p>
 * Background work runs on the background lane of the {@link LauncherServices}; its results, session changes and run output are delivered on
 * the user interface executor. Every method and the {@link Listener} are called on the user interface thread.
 * <p>
 * The network warning shows the first time the session reports {@link LinkConnectivity#RESTRICTED} while the launcher runs, until the user
 * closes it or the session reports {@link LinkConnectivity#DIRECT} or {@link LinkConnectivity#OPEN}. The firewall warning shows while the
 * firewall state is {@link FirewallState#NO_RULE} or {@link FirewallState#BLOCKED}, until the user closes it; it stays closed until the
 * launcher exits.
 */
public final class LauncherController {
    /**
     * The interval between automatic checks for a newer launcher version and newer mod releases.
     */
    private static final @NotNull Duration UPDATE_CHECK_PERIOD = Duration.ofMinutes(30);
    /**
     * The interval between tests whether the automatic check is due ({@link #isUpdateCheckDue}).
     */
    private static final @NotNull Duration UPDATE_CHECK_TICK = Duration.ofMinutes(5);
    private static final @NotNull String UPDATE_CHECK_LABEL = "launcher-update-check";

    /**
     * Receives the changes of the launcher's state on the user interface thread. Every method does nothing by default.
     */
    public interface Listener {
        /**
         * Called after the session of the logged-in account changed.
         */
        default void onSessionChanged() {
        }

        /**
         * Called when the launcher's notices changed: the settings problem, the last update failure, a newer launcher version, the network
         * warning or the firewall warning.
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
         * Called when a launcher update check started or ended ({@link LauncherUpdates#isChecking}).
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
         * Called when a run started or ended ({@link RunControl#isRunning}).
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
     * Tests whether the automatic update check is due: {@link #UPDATE_CHECK_PERIOD} after the last automatic check.
     *
     * @param lastCheck the start time of the last automatic check, or {@code null} before the first one
     * @param now       the current time
     * @return {@code true} if the check is due, {@code false} otherwise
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
    private final @NotNull RunPrompts prompts;

    private @Nullable Account account;
    private @Nullable LauncherSessionView session;

    private boolean networkWarned;
    private boolean networkWarningShown;

    private @NotNull FirewallState shownFirewall;
    private boolean firewallDismissed;

    private @Nullable Instant lastUpdateCheck;
    private @Nullable ScheduledWork updateCheckTimer;

    /**
     * Creates a {@link LauncherController} instance, reads the launcher settings, the node list and the mods of the install, and applies the
     * translation device and preset of the settings.
     *
     * @param services   the launcher's services
     * @param uiExecutor the executor that runs background results and run output on the user interface thread
     */
    public LauncherController(@NotNull LauncherServices services, @NotNull Executor uiExecutor) {
        this.services   = services;
        this.uiExecutor = uiExecutor;

        this.listener = new Listener() {
        };

        this.settingsProblem = null;
        this.settings        = this.readSettings();
        this.texts           = LauncherTexts.of(UiLanguage.select(this.settings.findLanguage(), Locale.getDefault()));

        this.nodesProblem = null;
        this.nodes        = this.readNodes();

        this.mods    = new InstalledMods(this, services, uiExecutor, this.settings.findLastMod());
        this.updates = new LauncherUpdates(this, services, uiExecutor);
        this.runs    = new RunControl(this, services, uiExecutor);
        this.prompts = new RunPrompts(services.getInstall(), services.getPermissionsFile(), () -> PromptRequester.of(this.runs.findRun()),
                                      services.getShowDocument(), uiExecutor);

        services.registerUserPrompt(this.prompts);

        this.account = null;
        this.session = null;

        this.networkWarned       = false;
        this.networkWarningShown = false;

        this.shownFirewall     = FirewallState.CHECKING;
        this.firewallDismissed = false;

        this.lastUpdateCheck  = null;
        this.updateCheckTimer = null;

        this.services.getTranslation().setDevice(this.settings.getTranslationDevice());
        this.services.getTranslation().choose(this.settings.findTranslationPreset());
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
     * @return the texts in the language of the launcher settings, or of the operating system if the settings name none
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
     * @return the error message of the last settings read or save, or {@code null} if it succeeded
     */
    public @Nullable String findSettingsProblem() {
        return this.settingsProblem;
    }

    /**
     * @return the node list
     */
    public @NotNull List<@NotNull ConfiguredNode> getNodes() {
        return this.nodes;
    }

    /**
     * @return the problem of the node list read, or {@code null} if it was read
     */
    public @Nullable NodeListProblem findNodesProblem() {
        return this.nodesProblem;
    }

    /**
     * @return the mods of the install
     */
    public @NotNull InstalledMods getMods() {
        return this.mods;
    }

    /**
     * @return the launcher update checks
     */
    public @NotNull LauncherUpdates getUpdates() {
        return this.updates;
    }

    /**
     * @return the questions of the running mod
     */
    public @NotNull RunPrompts getPrompts() {
        return this.prompts;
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
    public @Nullable Account findAccount() {
        return this.account;
    }

    /**
     * Sets the logged-in account.
     *
     * @param used the account, with its use recorded
     */
    void setAccount(@NotNull Account used) {
        this.account = used;
    }

    /**
     * @return the session of the logged-in account, or {@code null} on the login step
     */
    public @Nullable LauncherSessionView findSession() {
        return this.session;
    }

    /**
     * @return {@code true} if the network warning shows, {@code false} otherwise
     */
    public boolean isNetworkWarningShown() {
        return this.networkWarningShown && this.account != null;
    }

    /**
     * @return {@code true} if the notice that the install folder's path is too long for the link to the games shows, {@code false} otherwise
     */
    public boolean isLinkPathWarningShown() {
        return this.services.isLauncherLinkPathTooLong();
    }

    /**
     * @return {@code true} if the firewall warning shows, {@code false} otherwise
     */
    public boolean isFirewallWarningShown() {
        return (this.shownFirewall == FirewallState.NO_RULE || this.shownFirewall == FirewallState.BLOCKED) && this.account != null &&
               !this.firewallDismissed;
    }


    /**
     * Logs in: opens the account's session, reports its changes to the listener and opens its chat in the display language.
     *
     * @param loggedIn the account, with its use recorded
     * @param prepare  the callback that receives the opened session before its chat opens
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
     * Updates the network and firewall warnings from the session, then tells the listener.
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
     * Logs out: closes the account's session and clears the logged-in account. A current run keeps running.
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
     * Hides the network warning. It does not show again until the launcher exits.
     */
    public void closeNetworkWarning() {
        this.networkWarningShown = false;

        this.listener.onNoticesChanged();
    }

    /**
     * Hides the firewall warning until the launcher exits.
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
     * Runs the start checks of the launcher: reads the last update failure, removes leftover downloads and update files, and checks in the
     * background the code of the mods ({@link InstalledMods#checkCode}), for a newer launcher version
     * ({@link LauncherUpdater#isAutomaticCheckAllowed}) and for newer mod releases. Called once after the launcher starts.
     * <p>
     * The update checks fail quietly and repeat every {@link #UPDATE_CHECK_PERIOD} until {@link #stopChecks}.
     */
    public void startChecks() {
        WorkLane lane = this.services.getBackgroundLane();

        this.updates.cleanUp();
        this.listener.onNoticesChanged();
        this.mods.checkCode();
        this.runAutomaticChecks();

        this.updateCheckTimer = lane.scheduleRepeating(UPDATE_CHECK_LABEL, UPDATE_CHECK_TICK, UPDATE_CHECK_TICK,
                                                       () -> this.uiExecutor.execute(this::runAutomaticChecks));
    }

    /**
     * Stops the periodic update checks.
     */
    public void stopChecks() {
        ScheduledWork timer = this.updateCheckTimer;

        if (timer != null) {
            timer.cancel();

            this.updateCheckTimer = null;
        }
    }

    /**
     * Checks for a newer launcher version and newer mod releases if the check is due ({@link #isUpdateCheckDue}) and no launcher update
     * check runs.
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
     * Changes the user interface language and the language of the session's chat, saves it and scans the mods folder again
     * ({@link InstalledMods#refresh}).
     *
     * @param language the chosen language, or {@code null} to follow the operating system
     */
    public void changeLanguage(@Nullable UiLanguage language) {
        LauncherSessionView opened = this.session;

        this.texts = LauncherTexts.of(UiLanguage.select(language, Locale.getDefault()));

        if (opened != null) {
            opened.setChatLocale(this.texts.getLocale());
        }

        this.changeSettings(this.settings.withLanguage(language));
        this.mods.refresh();
    }

    /**
     * Sets whether the chat notification sound is muted and saves it.
     *
     * @param muted whether the chat notification sound is muted
     */
    public void setChatSoundMuted(boolean muted) {
        this.changeSettings(this.settings.withChatSoundMuted(muted));
    }

    /**
     * Sets whether runs use the high-performance GPU and saves it. Turning it off removes the graphics preference written by the runs.
     *
     * @param highPerformanceGpu whether runs use the high-performance GPU
     */
    public void setHighPerformanceGpu(boolean highPerformanceGpu) {
        this.changeSettings(this.settings.withHighPerformanceGpu(highPerformanceGpu));

        if (!highPerformanceGpu) {
            this.services.getGraphicsPreference().removeHighPerformance(RuntimeProgram.getCurrentJavaProgram());
        }
    }

    /**
     * Sets the chat translation preset and saves it.
     *
     * @param presetId the id of the chosen preset, or {@code null} for Off
     */
    public void setTranslationPreset(@Nullable String presetId) {
        this.changeSettings(this.settings.withTranslationPreset(presetId));
        this.services.getTranslation().choose(presetId);
    }

    /**
     * Sets the device the translation model runs on and saves it.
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
        this.changeSettings(this.settings.withWindow(window).withLastMod(this.mods.findSelectedJar()));
    }

    /**
     * Saves the node list.
     *
     * @param changed the new node list
     * @return the error message if the list could not be saved, or {@code null} if it was saved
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
     * Pings nodes in the background.
     *
     * @param pinged  the nodes to ping
     * @param results receives one result per node, in the order of the nodes, on the user interface thread
     */
    public void pingNodes(@NotNull List<@NotNull ConfiguredNode> pinged, @NotNull Consumer<@NotNull List<@NotNull NodePingResult>> results) {
        this.services.getBackgroundLane().execute(() -> {
            List<NodePingResult> answered = NodePinger.createDefault().ping(pinged);

            this.uiExecutor.execute(() -> results.accept(answered));
        });
    }

    /**
     * Changes the launcher settings and saves them. A failed save sets the settings problem.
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

        this.nodesProblem = reading.findProblem();

        return reading.getNodes();
    }
}
