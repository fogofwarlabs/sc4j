package org.fogofwarlabs.sc4j.launcher.node;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.ScheduledWork;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.time.Duration;

/**
 * Runs the launcher's node: starts the node with the install's saved settings, restarts it if the user changes them, and keeps the reason
 * the node does not run (another launcher of the install holds it, or a broken key file).
 * <p>
 * While another launcher holds the node, it tries again every {@value #LOCK_RETRY_MILLIS} ms and takes the node once that launcher has
 * closed. A node that cannot start leaves the launcher running without it. Used from the user interface thread; the node and the retries run
 * in a work scope of the runner's own, which its close closes.
 */
public final class LauncherNodeRunner implements Closeable {
    /**
     * The time between two tries to take the node while another launcher of the install holds it, in milliseconds.
     */
    public static final long LOCK_RETRY_MILLIS = 300_000L;

    private static final @NotNull Logger LOGGER = Logger.of(LauncherNodeRunner.class);

    private static final @NotNull Duration LOCK_RETRY_DELAY = Duration.ofMillis(LOCK_RETRY_MILLIS);
    private static final @NotNull String WORK_SCOPE_NAME = "launcher-node";
    private static final @NotNull String RETRY_LABEL = "sc4j-launcher-node-retry";

    private final @NotNull InstallLayout install;
    private final @NotNull NodeSettingsFile settingsFile;
    private final @NotNull WorkScope work;

    private @Nullable ScheduledWork retries;

    private @NotNull NodeSettings settings;

    private @Nullable LauncherNode node;
    private boolean heldElsewhere;
    private @Nullable String problem;

    private boolean closed;

    /**
     * Creates a {@link LauncherNodeRunner} instance. The node starts with {@link #start()}.
     *
     * @param install the install
     * @param parent  the scope the runner's work scope opens in
     * @throws IllegalStateException if the parent scope is closed
     */
    public LauncherNodeRunner(@NotNull InstallLayout install, @NotNull WorkScope parent) {
        this.install      = install;
        this.settingsFile = NodeSettingsFile.of(install);
        this.work         = parent.openChild(WORK_SCOPE_NAME);

        this.retries = null;

        this.settings = NodeSettings.DEFAULT;

        this.node          = null;
        this.heldElsewhere = false;
        this.problem       = null;

        this.closed = false;
    }

    /**
     * @return the settings the node runs with or is to run with
     */
    public synchronized @NotNull NodeSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the running node's state, or {@code null} if the node does not run in this launcher
     */
    public synchronized @Nullable LauncherNodeStatus findStatus() {
        LauncherNode running = this.node;

        return running == null ? null : running.getStatus();
    }

    /**
     * @return {@code true} if another launcher of the install runs the node, {@code false} otherwise
     */
    public synchronized boolean isHeldElsewhere() {
        return this.heldElsewhere;
    }

    /**
     * @return the reason the node does not run or the settings were not saved, or {@code null} if none
     */
    public synchronized @Nullable String findProblem() {
        return this.problem;
    }


    /**
     * Starts the node with the saved settings and schedules the tries to take the node while another launcher holds it. A settings file that
     * cannot be read is logged and the default settings are used.
     *
     * @throws IllegalStateException if the runner is closed
     */
    public synchronized void start() {
        try {
            this.settings = this.settingsFile.read();
        } catch (IOException exception) {
            LOGGER.warning("BEACON.LINK: {0}", exception.getMessage());
        }

        this.startNode();

        this.retries = this.work.getBlocking().scheduleRepeating(RETRY_LABEL, LOCK_RETRY_DELAY, LOCK_RETRY_DELAY, this::retry);
    }

    /**
     * Saves changed settings and restarts the node with them. While another launcher holds the node, they apply once this launcher takes it.
     *
     * @param changed the settings
     * @return the reason the settings could not be saved or the node could not start with them, or {@code null} otherwise
     */
    public synchronized @Nullable String changeSettings(@NotNull NodeSettings changed) {
        try {
            this.settingsFile.write(changed);
        } catch (IOException exception) {
            this.problem = String.valueOf(exception.getMessage());

            return this.problem;
        }

        this.settings = changed;

        if (this.heldElsewhere) {
            return null;
        }

        this.stopNode();
        this.startNode();

        return this.problem;
    }

    private synchronized void retry() {
        if (!this.closed && this.node == null && this.heldElsewhere) {
            this.startNode();
        }
    }

    private void startNode() {
        try {
            LauncherNode started = LauncherNode.start(this.install, this.settings, this.work);

            this.node          = started;
            this.heldElsewhere = started == null;
            this.problem       = null;
        } catch (IOException exception) {
            this.node          = null;
            this.heldElsewhere = false;
            this.problem       = String.valueOf(exception.getMessage());

            LOGGER.warning("BEACON.LINK: the launcher node cannot start: {0}", this.problem);
        }
    }

    private void stopNode() {
        LauncherNode running = this.node;

        this.node = null;

        if (running != null) {
            running.close();
        }
    }


    /**
     * Stops the tries to take the node and the node, then closes the runner's work scope.
     */
    @Override
    public synchronized void close() {
        ScheduledWork scheduled = this.retries;

        this.closed  = true;
        this.retries = null;

        if (scheduled != null) {
            scheduled.cancel();
        }

        this.stopNode();
        this.work.close();
    }
}
