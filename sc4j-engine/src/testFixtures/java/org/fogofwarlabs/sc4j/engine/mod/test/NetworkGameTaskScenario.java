package org.fogofwarlabs.sc4j.engine.mod.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.ServiceThread;
import org.fogofwarlabs.sc4j.base.work.ThreadSpec;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.task.NetworkGameTask;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

/**
 * Runs the tasks of a mod in runtimes of the test's own process, each in a folder of its own with its install and what it writes, and plays
 * the engine's network game task ({@link NetworkGameTask}) with two of them: the host in a thread of its own on the loopback address, the guest once
 * the host wrote its lobby port. Every runtime writes its per-tick state hashes, its outcome and, for a network game, its replay
 * ({@link TaskOutput}).
 */
public final class NetworkGameTaskScenario {
    /**
     * The seconds the scenario waits for the host's lobby port and for the host's end.
     */
    public static final long WAIT_SECONDS = 120L;

    private static final @NotNull String HOST_FOLDER = "host";
    private static final @NotNull String GUEST_FOLDER = "guest";
    private static final @NotNull String INSTALL_FOLDER = "install";
    private static final @NotNull String PORT_FILE = "port.txt";
    private static final @NotNull String TICK_HASHES_FILE = "tick-hashes.txt";
    private static final @NotNull String OUTCOME_FILE = "outcome.txt";
    private static final @NotNull String REPLAY_FILE_PREFIX = NetworkGameTask.REPLAY_BASE_NAME + ".";
    private static final long PORT_POLL_MILLIS = 20L;

    /**
     * Boots the mod of a runtime.
     */
    @FunctionalInterface
    public interface HostOpener {
        /**
         * Boots the mod with the options of a test run in an install folder and with the mod's own arguments.
         *
         * @param folder    the folder of the runtime's install
         * @param arguments the mod's own arguments
         * @return the created {@link ModHost} instance, closed by the caller
         * @throws IOException            if the mod or its files cannot be read
         * @throws ManifestException      if the mod's manifest is invalid
         * @throws ModException           if the mod refuses the run or cannot be loaded
         * @throws SettingValuesException if the saved settings are missing or invalid
         */
        @NotNull ModHost open(@NotNull Path folder, @NotNull String @NotNull ... arguments) throws IOException,
                                                                                                   ManifestException,
                                                                                                   ModException,
                                                                                                   SettingValuesException;
    }

    /**
     * Holds what one runtime of a task wrote: its per-tick state hashes, its outcome and its replay.
     */
    public static final class TaskOutput {
        private final @NotNull List<@NotNull String> tickHashes;
        private final @NotNull String outcome;
        private final byte @Nullable [] replay;

        private TaskOutput(@NotNull List<@NotNull String> tickHashes, @NotNull String outcome, byte @Nullable [] replay) {
            this.tickHashes = List.copyOf(tickHashes);
            this.outcome    = outcome;
            this.replay     = replay;
        }

        /**
         * @return the state hash after every tick, one hexadecimal number per tick
         */
        public @NotNull List<@NotNull String> getTickHashes() {
            return this.tickHashes;
        }

        /**
         * @return the ticks and every player's outcome as the task wrote them
         */
        public @NotNull String getOutcome() {
            return this.outcome;
        }

        /**
         * @return the replay of the network game in the mod's replay folder, or {@code null} if the runtime wrote none
         */
        public byte @Nullable [] findReplay() {
            return this.replay;
        }
    }

    private static byte @Nullable [] readReplay(@NotNull Path replays) throws IOException {
        if (!Files.isDirectory(replays)) {
            return null;
        }

        try (Stream<Path> files = Files.list(replays)) {
            Path replay = files.filter(file -> file.getFileName().toString().startsWith(REPLAY_FILE_PREFIX)).findFirst().orElse(null);

            return replay == null ? null : Files.readAllBytes(replay);
        }
    }

    private static int readPort(@NotNull Path portFile, @NotNull AtomicReference<Exception> hostFailure) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);

        while (!Files.isRegularFile(portFile)) {
            if (hostFailure.get() != null) {
                throw hostFailure.get();
            }

            if (System.nanoTime() >= deadline) {
                throw Exceptions.newIllegalStateException("The host wrote no lobby port within {0} seconds.", WAIT_SECONDS);
            }

            Thread.sleep(PORT_POLL_MILLIS);
        }

        return Integer.parseInt(Files.readString(portFile, StandardCharsets.UTF_8).trim());
    }


    private final @NotNull HostOpener opener;

    /**
     * Creates a {@link NetworkGameTaskScenario} instance.
     *
     * @param opener boots the mod of each runtime
     */
    public NetworkGameTaskScenario(@NotNull HostOpener opener) {
        this.opener = opener;
    }


    /**
     * Boots the mod in a folder and runs a task there that writes the per-tick state hashes and the outcome with the options of the
     * network game task ({@link NetworkGameTask#TICK_HASHES_OPTION}, {@link NetworkGameTask#OUTCOME_OPTION}), such as the simulate task.
     *
     * @param folder    the folder of the runtime, created if missing; its install is the subfolder {@value #INSTALL_FOLDER}
     * @param task      the name of the task
     * @param join      the game the runtime joins, or {@code null}
     * @param arguments the task's arguments beside the files of its hashes and outcome
     * @return what the runtime wrote
     * @throws IOException            if the folder, the mod or the written files cannot be read or written
     * @throws ManifestException      if the mod's manifest is invalid
     * @throws ModException           if the mod or the task refuses the run, or the task fails
     * @throws SettingValuesException if the saved settings are missing or invalid
     */
    public @NotNull TaskOutput runTask(@NotNull Path folder, @NotNull String task, @Nullable JoinTarget join, @NotNull String @NotNull ... arguments) throws IOException,
                                                                                                                                                             ManifestException,
                                                                                                                                                             ModException,
                                                                                                                                                             SettingValuesException {
        Path tickHashes = folder.resolve(TICK_HASHES_FILE);
        Path outcome = folder.resolve(OUTCOME_FILE);
        List<String> taskArguments = new ArrayList<>(List.of(arguments));

        Files.createDirectories(folder);
        taskArguments.addAll(List.of(NetworkGameTask.TICK_HASHES_OPTION, tickHashes.toString(), NetworkGameTask.OUTCOME_OPTION, outcome.toString()));

        try (ModHost host = this.opener.open(folder.resolve(INSTALL_FOLDER), taskArguments.toArray(String[]::new))) {
            Path replays = Path.of(host.getRun().getContext().getFiles().getReplaysFolder().getLocation());

            host.launch(new LaunchRequest.Builder().setTask(task).setJoin(join).build());

            return new TaskOutput(Files.readAllLines(tickHashes), Files.readString(outcome), readReplay(replays));
        }
    }

    /**
     * Plays a network game of two runtimes with the network game task: the host in the folder {@value #HOST_FOLDER} in a thread of its own,
     * the guest in the folder {@value #GUEST_FOLDER} once the host wrote its lobby port.
     *
     * @param directory the folder of the runtimes' folders
     * @param arguments the task's arguments of both runtimes beside the host's port file and the files of the hashes and outcome
     * @return what the host and the guest wrote, in this order
     * @throws Exception if a runtime fails, or the host writes no port or does not end within {@value #WAIT_SECONDS} seconds
     */
    public @NotNull List<@NotNull TaskOutput> playNetworkGame(@NotNull Path directory, @NotNull String @NotNull ... arguments) throws Exception {
        Path portFile = directory.resolve(PORT_FILE);
        List<String> hostArguments = new ArrayList<>(List.of(NetworkGameTask.HOST_OPTION, portFile.toString()));
        AtomicReference<TaskOutput> host = new AtomicReference<>();
        AtomicReference<Exception> hostFailure = new AtomicReference<>();

        hostArguments.addAll(List.of(arguments));

        try (WorkService work = WorkService.create(WorkSettings.createDefault())) {
            ServiceThread hostThread = work.getRoot().startThread(ThreadSpec.named("network-game-host"), () -> {
                try {
                    host.set(this.runTask(directory.resolve(HOST_FOLDER), NetworkGameTask.NAME, null, hostArguments.toArray(String[]::new)));
                } catch (Exception exception) {
                    hostFailure.set(exception);
                }
            });
            int port = readPort(portFile, hostFailure);
            JoinTarget join = JoinTarget.ofAddress(NetworkAddress.ofLoopback(port));
            TaskOutput guest = this.runTask(directory.resolve(GUEST_FOLDER), NetworkGameTask.NAME, join, arguments);

            if (!hostThread.join(Duration.ofSeconds(WAIT_SECONDS))) {
                throw Exceptions.newIllegalStateException("The host did not end within {0} seconds.", WAIT_SECONDS);
            }

            if (hostFailure.get() != null) {
                throw hostFailure.get();
            }

            return List.of(host.get(), guest);
        }
    }
}
