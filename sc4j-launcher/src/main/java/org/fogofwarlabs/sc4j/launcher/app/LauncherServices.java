package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountStore;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.NodeListFile;
import org.fogofwarlabs.sc4j.catalog.ReleaseCodecUtils;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseClient;
import org.fogofwarlabs.sc4j.catalog.mods.ModIndex;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.PermissionsFile;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCodeChecker;
import org.fogofwarlabs.sc4j.launcher.install.ModInstaller;
import org.fogofwarlabs.sc4j.launcher.launch.GraphicsPreference;
import org.fogofwarlabs.sc4j.launcher.launch.LauncherLinkHost;
import org.fogofwarlabs.sc4j.launcher.node.LauncherNodeRunner;
import org.fogofwarlabs.sc4j.launcher.session.LauncherSession;
import org.fogofwarlabs.sc4j.launcher.session.LauncherSessionView;
import org.fogofwarlabs.sc4j.launcher.settings.LauncherSettingsFile;
import org.fogofwarlabs.sc4j.launcher.translation.LauncherTranslation;
import org.fogofwarlabs.sc4j.launcher.update.LauncherReleaseService;
import org.fogofwarlabs.sc4j.launcher.update.LauncherUpdater;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkAddress;
import org.fogofwarlabs.sc4j.runtime.link.prompt.UserPromptLinkService;
import org.fogofwarlabs.sc4j.translate.link.TranslationLinkService;
import org.fogofwarlabs.sc4j.translate.service.TranslationPresetUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.nio.file.Path;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Holds the long-lived services of the launcher: the host actions (opening web addresses and folders, the chat sound), the session opener,
 * the launcher's link to the started runtimes, the translation, the Beacon.Link node, the install files, the launcher updater, the release
 * service, the mod installer, the mod catalog, the graphics preference, the background lane and the launcher's work service.
 * <p>
 * The services are created once at launcher start and closed in reverse order ({@link #close}). Each service runs in a work scope of its own
 * below the work service's root scope; the release client and the background lane share the background scope.
 */
public final class LauncherServices implements Closeable {
    private static final @NotNull String BACKGROUND_SCOPE_NAME = "launcher-background";
    private static final @NotNull String BACKGROUND_LANE_NAME = "launcher-background";
    private static final int BACKGROUND_TASKS = 4;

    /**
     * Opens the services of the launcher: the launcher's link to the runtimes with the translation and the release service registered on it,
     * and the Beacon.Link node started with the install's node settings.
     *
     * @param install       the install
     * @param version       the launcher version
     * @param showDocument  the action that opens a web address in the system browser
     * @param openFolder    the action that opens a folder in the system file manager
     * @param playChatSound the action that plays the chat notification sound
     * @param publisher     the executor that publishes session changes on the user interface thread
     * @param work          the launcher's work service, which the services run their work in and close
     * @return the opened services
     */
    public static @NotNull LauncherServices open(@NotNull InstallLayout install, @NotNull String version,
                                                 @NotNull Consumer<@NotNull String> showDocument, @NotNull Consumer<@NotNull Path> openFolder,
                                                 @NotNull Runnable playChatSound, @NotNull Executor publisher, @NotNull WorkService work) {
        LauncherLinkHost link = LauncherLinkHost.open(install, Sc4jVersion.CURRENT.toString(), work.getRoot());
        LauncherTranslation translation = new LauncherTranslation(install.getTranslationFiles(), TranslationPresetUtils.getPresets(), work.getRoot());
        LauncherNodeRunner nodeRunner = new LauncherNodeRunner(install, work.getRoot());

        nodeRunner.start();

        return new LauncherServices(install, version, showDocument, openFolder,
                                    account -> LauncherSession.open(install, account, version, publisher, work.getRoot()), playChatSound,
                                    link, translation, nodeRunner, work);
    }


    private final @NotNull InstallLayout install;
    private final @NotNull String version;

    private final @NotNull Consumer<@NotNull String> showDocument;
    private final @NotNull Consumer<@NotNull Path> openFolder;
    private final @NotNull Function<@NotNull Account, @NotNull LauncherSessionView> openSession;
    private final @NotNull Runnable playChatSound;

    private final @Nullable LauncherLinkHost launcherLink;
    private final @NotNull LauncherTranslation translation;
    private final @NotNull LauncherNodeRunner nodeRunner;

    private final @NotNull LauncherSettingsFile settingsFile;
    private final @NotNull NodeListFile nodesFile;
    private final @NotNull NodeListFile seedsFile;
    private final @NotNull AccountStore accountStore;

    private final @NotNull LauncherUpdater launcherUpdater;
    private final @NotNull LauncherReleaseService releaseService;

    private final @NotNull PermissionsFile permissionsFile;
    private final @NotNull ModCodeChecker modCodeChecker;
    private final @NotNull ModInstaller modInstaller;
    private final @NotNull ModIndex modIndex;

    private final @NotNull GraphicsPreference graphicsPreference;

    private final @NotNull WorkScope background;
    private final @NotNull WorkLane backgroundLane;
    private final @NotNull WorkService work;

    /**
     * Creates a {@link LauncherServices} instance from opened services and registers the translation and the release service on the launcher's
     * link. The instance owns the given services and closes them ({@link #close}).
     *
     * @param install       the install
     * @param version       the launcher version
     * @param showDocument  the action that opens a web address in the system browser
     * @param openFolder    the action that opens a folder in the system file manager
     * @param openSession   the action that opens the session of the account the user logs in to
     * @param playChatSound the action that plays the chat notification sound
     * @param launcherLink  the launcher's link that the started runtimes connect to, or {@code null} if the launcher has none
     * @param translation   the launcher's translation
     * @param nodeRunner    the launcher's Beacon.Link node
     * @param work          the launcher's work service, which the given services run their work in
     */
    public LauncherServices(@NotNull InstallLayout install, @NotNull String version,
                            @NotNull Consumer<@NotNull String> showDocument, @NotNull Consumer<@NotNull Path> openFolder,
                            @NotNull Function<@NotNull Account, @NotNull LauncherSessionView> openSession, @NotNull Runnable playChatSound,
                            @Nullable LauncherLinkHost launcherLink, @NotNull LauncherTranslation translation, @NotNull LauncherNodeRunner nodeRunner,
                            @NotNull WorkService work) {
        WorkScope background = work.getRoot().openChild(BACKGROUND_SCOPE_NAME);
        ReleaseClient releaseClient = new ReleaseClient(ReleaseClient.GITHUB_API, background.getBlocking());

        this.install = install;
        this.version = version;

        this.showDocument  = showDocument;
        this.openFolder    = openFolder;
        this.openSession   = openSession;
        this.playChatSound = playChatSound;

        this.launcherLink = launcherLink;
        this.translation  = translation;
        this.nodeRunner   = nodeRunner;

        this.settingsFile = new LauncherSettingsFile(install.getLauncherFiles().getSettingsFile());
        this.nodesFile    = new NodeListFile(install.getBeaconLinkFiles().getNodesFile());
        this.seedsFile    = new NodeListFile(install.getBeaconLinkFiles().getSeedsFile());
        this.accountStore = AccountStore.of(install.getBeaconLinkFiles().getDirectory());

        this.launcherUpdater = new LauncherUpdater(install, releaseClient);
        this.releaseService  = new LauncherReleaseService();

        this.permissionsFile = new PermissionsFile(install.getLauncherFiles().getPermissionsFile());
        this.modCodeChecker  = new ModCodeChecker(install);
        this.modInstaller    = new ModInstaller(install, releaseClient, this.modCodeChecker, this.permissionsFile);
        this.modIndex        = new ModIndex(releaseClient, ModIndex.DEFAULT_ADDRESS);

        this.graphicsPreference = GraphicsPreference.createDefault();

        this.background     = background;
        this.backgroundLane = background.getBlocking().createLimited(BACKGROUND_LANE_NAME, BACKGROUND_TASKS);
        this.work           = work;

        if (launcherLink != null) {
            launcherLink.register(TranslationLinkService.SERVICE_NAME, new TranslationLinkService(translation));
            launcherLink.register(ReleaseCodecUtils.SERVICE_NAME, this.releaseService);
        }
    }

    /**
     * @return the install
     */
    public @NotNull InstallLayout getInstall() {
        return this.install;
    }

    /**
     * @return the launcher version
     */
    public @NotNull String getVersion() {
        return this.version;
    }

    /**
     * @return the action that opens a web address in the system browser
     */
    public @NotNull Consumer<@NotNull String> getShowDocument() {
        return this.showDocument;
    }

    /**
     * @return the action that opens a folder in the system file manager
     */
    public @NotNull Consumer<@NotNull Path> getOpenFolder() {
        return this.openFolder;
    }

    /**
     * @return the action that opens the session of the account the user logs in to
     */
    public @NotNull Function<@NotNull Account, @NotNull LauncherSessionView> getOpenSession() {
        return this.openSession;
    }

    /**
     * @return the action that plays the chat notification sound
     */
    public @NotNull Runnable getPlayChatSound() {
        return this.playChatSound;
    }

    /**
     * @return the address of the launcher's link that the started runtimes connect to, or {@code null} if the launcher has none
     */
    public @Nullable LauncherLinkAddress findLauncherLinkAddress() {
        LauncherLinkHost link = this.launcherLink;

        return link == null ? null : link.findAddress();
    }

    /**
     * @return {@code true} if the launcher has no link because the install folder's socket path is too long, {@code false} otherwise
     */
    public boolean isLauncherLinkPathTooLong() {
        LauncherLinkHost link = this.launcherLink;

        return link != null && link.isSocketPathTooLong();
    }

    /**
     * @return the launcher's translation
     */
    public @NotNull LauncherTranslation getTranslation() {
        return this.translation;
    }

    /**
     * @return the launcher's Beacon.Link node
     */
    public @NotNull LauncherNodeRunner getNodeRunner() {
        return this.nodeRunner;
    }

    /**
     * @return the launcher settings file of the install
     */
    public @NotNull LauncherSettingsFile getSettingsFile() {
        return this.settingsFile;
    }

    /**
     * @return the node list file the user saves
     */
    public @NotNull NodeListFile getNodesFile() {
        return this.nodesFile;
    }

    /**
     * @return the shipped seed list, read until the user saves a node list
     */
    public @NotNull NodeListFile getSeedsFile() {
        return this.seedsFile;
    }

    /**
     * @return the accounts of the install
     */
    public @NotNull AccountStore getAccountStore() {
        return this.accountStore;
    }

    /**
     * @return the launcher updater
     */
    public @NotNull LauncherUpdater getLauncherUpdater() {
        return this.launcherUpdater;
    }

    /**
     * @return the release service that answers the runtimes' latest release requests
     */
    public @NotNull LauncherReleaseService getReleaseService() {
        return this.releaseService;
    }

    /**
     * @return what the user allowed the mods for always
     */
    public @NotNull PermissionsFile getPermissionsFile() {
        return this.permissionsFile;
    }

    /**
     * @return the checker of the mods' code
     */
    public @NotNull ModCodeChecker getModCodeChecker() {
        return this.modCodeChecker;
    }

    /**
     * @return the mod installer
     */
    public @NotNull ModInstaller getModInstaller() {
        return this.modInstaller;
    }

    /**
     * @return the mod catalog
     */
    public @NotNull ModIndex getModIndex() {
        return this.modIndex;
    }

    /**
     * @return the graphics preference that the runs set for the runtime program
     */
    public @NotNull GraphicsPreference getGraphicsPreference() {
        return this.graphicsPreference;
    }

    /**
     * @return the root scope of the launcher's work service, which the runs open their work scopes in
     */
    public @NotNull WorkScope getWork() {
        return this.work.getRoot();
    }

    /**
     * Returns the lane of the background work, such as pings and update checks: a view of the blocking lane of the background scope that
     * runs a limited number of tasks at a time.
     *
     * @return the lane of the background work
     */
    public @NotNull WorkLane getBackgroundLane() {
        return this.backgroundLane;
    }


    /**
     * Registers the launcher's windows on its link, so that the runs can ask the user. Without a link no run asks.
     *
     * @param prompt the windows
     */
    void registerUserPrompt(@NotNull UserPrompt prompt) {
        if (this.launcherLink != null) {
            this.launcherLink.register(UserPromptLinkService.SERVICE_NAME, new UserPromptLinkService(prompt));
        }
    }

    /**
     * Closes the services in reverse order: the Beacon.Link node, the translation, the launcher's link, the background scope and the work
     * service, which stops the work that still runs in it.
     */
    @Override
    public void close() {
        LauncherLinkHost link = this.launcherLink;

        IgnoreException.execute(
                this.nodeRunner::close,
                this.translation::close,
                () -> {
                    if (link != null) {
                        link.close();
                    }
                },
                this.background::close,
                this.work::close
        );
    }
}
