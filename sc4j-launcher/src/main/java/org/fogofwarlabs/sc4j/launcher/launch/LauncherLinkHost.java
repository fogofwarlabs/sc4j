package org.fogofwarlabs.sc4j.launcher.launch;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkAddress;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkServer;
import org.fogofwarlabs.sc4j.runtime.link.LinkRequestHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Owns the launcher's link to the started runtimes: the {@link LauncherLinkServer} on {@code <install>/userdata/run/<pid>.sock} while the
 * launcher runs, served in the launcher's work scope. Opening removes the socket files of launchers that are not running.
 * <p>
 * A socket path longer than the platform allows, or a socket that cannot be opened, is logged and leaves the launcher without a link; a path
 * that is too long is also reported ({@link #isSocketPathTooLong()}). The launcher's features register their services here; without a link no
 * request reaches them.
 */
public final class LauncherLinkHost implements Closeable {
    private static final @NotNull Logger LOGGER = Logger.of(LauncherLinkHost.class);

    private static final @NotNull String SOCKET_EXTENSION = ".sock";

    /**
     * Opens the link of the launcher process of an install. A launcher without a link is logged.
     *
     * @param install the install
     * @param version the SC4J version the runtimes must send when they connect
     * @param work    the work scope that serves the link
     * @return the created {@link LauncherLinkHost} instance, with or without a link
     */
    public static @NotNull LauncherLinkHost open(@NotNull InstallLayout install, @NotNull String version, @NotNull WorkScope work) {
        Path runDirectory = install.getLauncherFiles().getRunDirectory();
        Path socket = getSocket(install, ProcessHandle.current().pid());

        removeStaleSockets(runDirectory);

        if (!LauncherLinkAddress.isSocketPathSupported(socket)) {
            LOGGER.warning("LAUNCHER LINK: none, the socket path is longer than {0} bytes: {1}", LauncherLinkAddress.MAXIMUM_SOCKET_PATH_LENGTH,
                           socket);

            return new LauncherLinkHost(null, true);
        }

        try {
            LauncherLinkServer server = LauncherLinkServer.open(LauncherLinkAddress.create(socket), version, work);

            LOGGER.info("LAUNCHER LINK: {0}", socket);

            return new LauncherLinkHost(server, false);
        } catch (IOException | IllegalStateException exception) {
            LOGGER.warning("LAUNCHER LINK: none, the socket {0} cannot be opened: {1}", socket, exception.getMessage());

            return new LauncherLinkHost(null, false);
        }
    }

    /**
     * Returns the socket of a launcher process of an install.
     *
     * @param install the install
     * @param pid     the process id of the launcher
     * @return the socket {@code <install>/userdata/run/<pid>.sock}
     */
    static @NotNull Path getSocket(@NotNull InstallLayout install, long pid) {
        return install.getLauncherFiles().getRunDirectory().resolve(pid + SOCKET_EXTENSION);
    }

    /**
     * Deletes the socket files of launchers that are not running: the files {@code <pid>.sock} of the folder whose process is not alive.
     * Other files stay. A folder that cannot be read or a file that cannot be deleted is left as it is.
     *
     * @param runDirectory the folder of the launchers' sockets
     */
    static void removeStaleSockets(@NotNull Path runDirectory) {
        if (!Files.isDirectory(runDirectory)) {
            return;
        }

        try (DirectoryStream<Path> files = Files.newDirectoryStream(runDirectory, "*" + SOCKET_EXTENSION)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                long pid;

                try {
                    pid = Long.parseLong(name.substring(0, name.length() - SOCKET_EXTENSION.length()));
                } catch (NumberFormatException exception) {
                    continue;
                }

                Optional<ProcessHandle> process = ProcessHandle.of(pid);

                if (process.isEmpty() || !process.get().isAlive()) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException exception) {
            LOGGER.warning("LAUNCHER LINK: stale sockets in {0} cannot be removed: {1}", runDirectory, exception.getMessage());
        }
    }


    private final @Nullable LauncherLinkServer server;
    private final boolean socketPathTooLong;

    /**
     * Creates a {@link LauncherLinkHost} instance.
     *
     * @param server            the open server, or {@code null} if the launcher has no link
     * @param socketPathTooLong whether the launcher has no link because the socket path is too long
     */
    private LauncherLinkHost(@Nullable LauncherLinkServer server, boolean socketPathTooLong) {
        this.server            = server;
        this.socketPathTooLong = socketPathTooLong;
    }

    /**
     * @return {@code true} if the socket path of the install folder is too long for the platform, {@code false} otherwise
     */
    public boolean isSocketPathTooLong() {
        return this.socketPathTooLong;
    }

    /**
     * @return the address passed to the started runtimes, or {@code null} if the launcher has no link
     */
    public @Nullable LauncherLinkAddress findAddress() {
        return this.server == null ? null : this.server.getAddress();
    }

    /**
     * Registers the handler of a service of the launcher. Without a link it is never called.
     *
     * @param service the service name
     * @param handler the handler of the service's requests
     * @throws IllegalArgumentException if the service has a handler already
     */
    public void register(@NotNull String service, @NotNull LinkRequestHandler handler) {
        if (this.server != null) {
            this.server.register(service, handler);
        }
    }

    /**
     * Sends an event of a service to every connected runtime. Without a link it is dropped.
     *
     * @param service the service name
     * @param payload the event payload
     * @throws IllegalArgumentException if the event is longer than a frame may be
     */
    public void publish(@NotNull String service, byte @NotNull [] payload) {
        if (this.server != null) {
            this.server.publish(service, payload);
        }
    }

    /**
     * Closes the link and its connections and deletes the socket file.
     */
    @Override
    public void close() {
        if (this.server != null) {
            this.server.close();
        }
    }
}
