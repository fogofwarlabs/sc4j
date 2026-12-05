package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountStore;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.NodeListFile;
import org.fogofwarlabs.sc4j.catalog.ReleaseCodecUtils;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseClient;
import org.fogofwarlabs.sc4j.catalog.mods.ModIndex;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.launcher.install.ModInstaller;
import org.fogofwarlabs.sc4j.launcher.launch.GraphicsPreference;
import org.fogofwarlabs.sc4j.launcher.launch.LauncherLinkHost;
import org.fogofwarlabs.sc4j.launcher.peer.LauncherNodeRunner;
import org.fogofwarlabs.sc4j.launcher.session.LauncherSession;
import org.fogofwarlabs.sc4j.launcher.session.LauncherSessionView;
import org.fogofwarlabs.sc4j.launcher.settings.LauncherSettingsFile;
import org.fogofwarlabs.sc4j.launcher.translation.LauncherTranslation;
import org.fogofwarlabs.sc4j.launcher.update.LauncherReleaseService;
import org.fogofwarlabs.sc4j.launcher.update.LauncherUpdater;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkAddress;
import org.fogofwarlabs.sc4j.translate.link.TranslationLinkService;
import org.fogofwarlabs.sc4j.translate.service.TranslationPresetUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.nio.file.Path;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Holds the long-lived services of a running launcher: the host actions (opening web addresses and folders, the chat sound), the session of
 * an account, the launcher's link to the runtimes it starts, its translation and Beacon.Link node, the files of the install it reads and
 * writes, the release client with the launcher updater and the release service that hands the runtimes the launcher's look for the latest
 * release, the mod installer and the mod index, the graphics preference and the executor of the background work. The launcher builds them once
 * when it starts and closes them in the reverse order when it ends.
 * <p>
 * The background executor runs on daemon threads, so a look that hangs on the network never keeps the launcher's process alive.
 */
public final class LauncherServices implements Closeable {
    private static final @NotNull String BACKGROUND_THREAD_PREFIX = "launcher-background-";
    private static final int BACKGROUND_THREADS = 4;

    /**
     * Opens the services of a launcher: the launcher's link to the runtimes, with the translation and the release service registered on it, and
     * the launcher's Beacon.Link node, started with the install's node settings.
     *
     * @param install       the install
     * @param version       the launcher version
     * @param showDocument  opens a web address in the system browser
     * @param openFolder    opens a folder in the system file manager
     * @param playChatSound plays the chat notification sound
     * @param publisher     runs the session's views on the user interface thread
     * @return the opened services
     */
    public static @NotNull LauncherServices open(@NotNull InstallLayout install, @NotNull String version,
                                                 @NotNull Consumer<@NotNull String> showDocument, @NotNull Consumer<@NotNull Path> openFolder,
                                                 @NotNull Runnable playChatSound, @NotNull Executor publisher) {
        LauncherLinkHost link = LauncherLinkHost.open(install, Sc4jVersion.CURRENT.toString());
        LauncherTranslation translation = new LauncherTranslation(install.getTranslationFiles(), TranslationPresetUtils.getPresets());
        LauncherNodeRunner nodeRunner = new LauncherNodeRunner(install);

        nodeRunner.start();

        return new LauncherServices(install, version, showDocument, openFolder,
                                    account -> LauncherSession.open(install, account, version, publisher), playChatSound,
                                    link, translation, nodeRunner);
    }

    private static @NotNull ScheduledExecutorService createBackgroundExecutor() {
        AtomicInteger count = new AtomicInteger();

        return new ScheduledThreadPoolExecutor(BACKGROUND_THREADS, runnable -> {
            Thread thread = new Thread(runnable, BACKGROUND_THREAD_PREFIX + count.incrementAndGet());

            thread.setDaemon(true);

            return thread;
        });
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

    private final @NotNull ModInstaller modInstaller;
    private final @NotNull ModIndex modIndex;

    private final @NotNull GraphicsPreference graphicsPreference;

    private final @NotNull ScheduledExecutorService backgroundExecutor;

    /**
     * Creates a {@link LauncherServices} instance from the services the caller opened; the instance registers the translation and its release
     * service on the launcher's link and closes the services ({@link #close}).
     *
     * @param install       the install
     * @param version       the launcher version
     * @param showDocument  opens a web address in the system browser
     * @param openFolder    opens a folder in the system file manager
     * @param openSession   opens the session of the account the user logs in to
     * @param playChatSound plays the chat notification sound
     * @param launcherLink  the launcher's link that the started runtimes connect to, or {@code null} when the launcher has none
     * @param translation   the launcher's translation
     * @param nodeRunner    the launcher's Beacon.Link node
     */
    public LauncherServices(@NotNull InstallLayout install, @NotNull String version,
                            @NotNull Consumer<@NotNull String> showDocument, @NotNull Consumer<@NotNull Path> openFolder,
                            @NotNull Function<@NotNull Account, @NotNull LauncherSessionView> openSession, @NotNull Runnable playChatSound,
                            @Nullable LauncherLinkHost launcherLink, @NotNull LauncherTranslation translation, @NotNull LauncherNodeRunner nodeRunner) {
        ReleaseClient releaseClient = new ReleaseClient(ReleaseClient.GITHUB_API);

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

        this.modInstaller = new ModInstaller(install, releaseClient);
        this.modIndex     = new ModIndex(releaseClient, ModIndex.DEFAULT_ADDRESS);

        this.graphicsPreference = GraphicsPreference.createDefault();

        this.backgroundExecutor = createBackgroundExecutor();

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
     * @return the address of the launcher's link that the started runtimes connect to, or {@code null} when the launcher has none
     */
    public @Nullable LauncherLinkAddress getLauncherLinkAddress() {
        LauncherLinkHost link = this.launcherLink;

        return link == null ? null : link.getAddress();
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
     * @return the release service that hands the runtimes the launcher's look for the latest release
     */
    public @NotNull LauncherReleaseService getReleaseService() {
        return this.releaseService;
    }

    /**
     * @return the mod installer
     */
    public @NotNull ModInstaller getModInstaller() {
        return this.modInstaller;
    }

    /**
     * @return the index of mod repositories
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
     * @return the executor of the background work, such as pings and looks for updates
     */
    public @NotNull ScheduledExecutorService getBackgroundExecutor() {
        return this.backgroundExecutor;
    }


    /**
     * Closes the services in the reverse order of their start: stops the background work, then closes the Beacon.Link node, the
     * translation and the launcher's link.
     */
    @Override
    public void close() {
        LauncherLinkHost link = this.launcherLink;

        IgnoreException.execute(
                this.backgroundExecutor::shutdownNow,
                this.nodeRunner::close,
                this.translation::close,
                () -> {
                    if (link != null) {
                        link.close();
                    }
                }
        );
    }
}
