package org.fogofwarlabs.sc4j.tools.determinism;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.ServiceThread;
import org.fogofwarlabs.sc4j.base.work.ThreadSpec;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.peer.configuration.PeerConfiguration;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Checks the determinism of a mod across JVMs (the build's {@code determinismCheck}): it starts runtime JVMs with the engine's tasks of
 * the mod jar and compares what they wrote: {@code simulate} for the local games, {@code play-replay} for the replays and {@code network-game}
 * for the network games.
 * <ul>
 *     <li>Two local runs: two JVMs play the same computer game (the same seed and map) at the same time; their per-tick state hash files
 *     and outcomes must be equal.</li>
 *     <li>A network run: a host JVM opens a room on 127.0.0.1 and writes its lobby port to a file, a guest JVM joins it; both play the
 *     network game, in which the local player of each machine orders a unit, and their per-tick state hash files, outcomes and replay
 *     files must be equal. These orders must change the game: the network game's hashes differ from the local game's from a tick after its
 *     start on.</li>
 *     <li>A replay run: a JVM plays the host's replay back; its per-tick state hashes and outcome must equal the network game's.</li>
 *     <li>A Beacon.Link run: the check opens a Beacon.Link node on 127.0.0.1 in its own JVM; a host JVM publishes a room at that node, a
 *     guest JVM finds it and joins it, and both play the same network game over the overlay's channels. Their per-tick state hashes,
 *     outcomes and replay files must be equal, and the hashes and outcome must equal those of the network run (the same seed, map and
 *     orders on another network).</li>
 *     <li>A rollback run: a host and a guest JVM play a tick-stamped network game that allows rollback on 127.0.0.1, over game and message
 *     links with {@value #JITTER_MILLIS} ms of jitter, half of that as latency, and some loss; their per-tick hashes of the confirmed ticks,
 *     outcomes and replay files must be equal, and a JVM that plays the host's replay back must reach the same hashes and outcome.</li>
 * </ul>
 * <p>
 * Each JVM gets its own install folder under the work folder with the mod jar in {@code mods/} and may use the network. The check starts every
 * JVM itself with a known command line, records its process id in the report, and stops only those of its processes that still run when the
 * check ends; the node stops with the check. Arguments: the class path of the runtime, the mod jar, the work folder, the seed and the map name.
 */
public final class DeterminismCheck {
    private static final @NotNull String RUNTIME_MAIN = "org.fogofwarlabs.sc4j.runtime.RuntimeMain";
    private static final @NotNull String INSTALL_FOLDER = "install";
    private static final @NotNull String MODS_FOLDER = "mods";

    private static final @NotNull String SIMULATE_TASK = "simulate";
    private static final @NotNull String PLAY_REPLAY_TASK = "play-replay";
    private static final @NotNull String NETWORK_GAME_TASK = "network-game";

    private static final @NotNull String TICK_HASHES_FILE = "tick-hashes.txt";
    private static final @NotNull String OUTCOME_FILE = "outcome.txt";
    private static final @NotNull String PORT_FILE = "lobby-port.txt";
    /**
     * The start of the file name of the network game's replay ({@code last-network-game} and the format's file name extension).
     */
    private static final @NotNull String NETWORK_REPLAY_PREFIX = "last-network-game.";
    private static final @NotNull String REPORT_FILE = "determinism-report.txt";

    private static final @NotNull String LOOPBACK = "127.0.0.1";
    private static final int ANY_PORT = 0;
    private static final @NotNull String NODE_THREAD_NAME = "beacon-link-node";

    private static final long RUN_TIMEOUT_SECONDS = 300L;
    private static final long PORT_TIMEOUT_SECONDS = 60L;
    private static final long PORT_POLL_MILLIS = 50L;
    private static final long NODE_POLL_MILLIS = 20L;
    private static final long NODE_STOP_MILLIS = 5000L;

    private static final int ARGUMENT_COUNT = 5;
    /**
     * The argument positions of the runtime class path, the mod jar, the work folder, the seed and the map name.
     */
    private static final int RUNTIME_CLASS_PATH_INDEX = 0;
    private static final int MOD_JAR_INDEX = 1;
    private static final int WORK_FOLDER_INDEX = 2;
    private static final int SEED_INDEX = 3;
    private static final int MAP_INDEX = 4;

    private static final int FAILURE_EXIT = 1;

    /**
     * The jitter of the rollback run's game and message links in milliseconds.
     */
    private static final int JITTER_MILLIS = 40;

    /**
     * Holds one started runtime JVM: its name, the folder of its files and its process.
     */
    private static final class Run {
        private final @NotNull String name;
        private final @NotNull Path folder;
        private final @NotNull Process process;

        private Run(@NotNull String name, @NotNull Path folder, @NotNull Process process) {
            this.name    = name;
            this.folder  = folder;
            this.process = process;
        }
    }

    /**
     * Runs the check.
     *
     * @param arguments the class path of the runtime, the mod jar, the work folder, the seed and the map name
     */
    public static void main(@NotNull String @NotNull [] arguments) {
        if (arguments.length != ARGUMENT_COUNT) {
            System.err.println("Arguments: <runtime class path> <mod jar> <work folder> <seed> <map>");
            System.exit(FAILURE_EXIT);
        }

        DeterminismCheck check = new DeterminismCheck(arguments[RUNTIME_CLASS_PATH_INDEX], Path.of(arguments[MOD_JAR_INDEX]),
                                                      Path.of(arguments[WORK_FOLDER_INDEX]), arguments[SEED_INDEX], arguments[MAP_INDEX]);
        boolean passed;

        try {
            passed = check.run();
        } catch (IOException | RuntimeException exception) {
            check.report.add("FAILED: " + exception);
            passed = false;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            check.report.add("FAILED: interrupted");
            passed = false;
        } finally {
            check.stopRuns();
        }

        try {
            Files.write(check.workFolder.resolve(REPORT_FILE), check.report, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            System.err.println("The report cannot be written: " + exception.getMessage());
        }

        check.report.forEach(System.out::println);

        if (!passed) {
            System.exit(FAILURE_EXIT);
        }
    }

    private static @NotNull Path findJava() {
        Path bin = Path.of(System.getProperty("java.home"), "bin");
        Path windows = bin.resolve("java.exe");

        return Files.isRegularFile(windows) ? windows : bin.resolve("java");
    }

    private static @Nullable Path findReplay(@NotNull Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(file -> file.getFileName().toString().startsWith(NETWORK_REPLAY_PREFIX)).findFirst().orElse(null);
        }
    }

    private static void deleteFolder(@NotNull Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return;
        }

        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted((left, right) -> right.getNameCount() - left.getNameCount()).toList()) {
                Files.delete(file);
            }
        }
    }


    private final @NotNull String runtimeClassPath;
    private final @NotNull Path modJar;
    private final @NotNull Path workFolder;

    private final @NotNull String seed;
    private final @NotNull String map;

    private final @NotNull List<@NotNull Run> runs;
    private final @NotNull List<@NotNull String> report;

    private DeterminismCheck(@NotNull String runtimeClassPath, @NotNull Path modJar, @NotNull Path workFolder,
                             @NotNull String seed, @NotNull String map) {
        this.runtimeClassPath = runtimeClassPath;
        this.modJar           = modJar;
        this.workFolder       = workFolder;

        this.seed = seed;
        this.map  = map;

        this.runs   = new ArrayList<>();
        this.report = new ArrayList<>();
    }

    private boolean run() throws IOException, InterruptedException {
        long start = System.nanoTime();

        deleteFolder(this.workFolder);
        Files.createDirectories(this.workFolder);
        this.report.add("Determinism check of " + this.modJar.getFileName() + ": seed " + this.seed + ", map " + this.map);

        Run first = this.start("local-a", SIMULATE_TASK, List.of(), List.of("--seed", this.seed, "--map", this.map));
        Run second = this.start("local-b", SIMULATE_TASK, List.of(), List.of("--seed", this.seed, "--map", this.map));
        boolean localPassed = this.await(first) & this.await(second) && this.compare("local", first, second, false);

        Run host = this.start("network-host", NETWORK_GAME_TASK, List.of(),
                              List.of("--host", this.workFolder.resolve("network-host").resolve(PORT_FILE).toString(),
                                      "--seed", this.seed, "--map", this.map));
        String port = this.readPort(host);
        Run joiner = this.start("network-joiner", NETWORK_GAME_TASK, List.of("--join", LOOPBACK + ':' + port), List.of());
        boolean networkPassed = this.await(host) & this.await(joiner) && this.compare("network", host, joiner, true) &&
                                localPassed && this.compareChanged(first, host);

        boolean replayPassed = networkPassed && this.compareReplay(host);
        boolean linkPassed = networkPassed && this.compareBeaconLink(host);
        boolean rollbackPassed = this.compareRollback();
        boolean passed = localPassed && networkPassed && replayPassed && linkPassed && rollbackPassed;

        this.report.add("Time: " + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) + " ms");
        this.report.add(passed ? "PASSED" : "FAILED");

        return passed;
    }

    /**
     * Starts a runtime JVM with a task of the mod in a folder of its own, which gets its output ({@code output.txt}), the files of the task
     * and its install. The files of the task lie beside the install, which is closed to mods.
     */
    private @NotNull Run start(@NotNull String name, @NotNull String task,
                               @NotNull List<@NotNull String> runtimeOptions, @NotNull List<@NotNull String> taskArguments) throws IOException {
        Path folder = this.workFolder.resolve(name);
        Path install = folder.resolve(INSTALL_FOLDER);
        Path mod = install.resolve(MODS_FOLDER).resolve(this.modJar.getFileName());
        List<String> command = new ArrayList<>(List.of(findJava().toString(), "-cp", this.runtimeClassPath, RUNTIME_MAIN,
                                                       "--install", install.toString(), "--mod", mod.toString(),
                                                       "--allow", "network", "--task", task));

        Files.createDirectories(mod.getParent());
        Files.copy(this.modJar, mod, StandardCopyOption.REPLACE_EXISTING);

        command.addAll(runtimeOptions);
        command.add("--");
        command.addAll(taskArguments);
        command.addAll(List.of("--tick-hashes", folder.resolve(TICK_HASHES_FILE).toString(),
                               "--outcome", folder.resolve(OUTCOME_FILE).toString()));

        Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(folder.resolve("output.txt").toFile()).start();
        Run run = new Run(name, folder, process);

        this.runs.add(run);
        this.report.add(name + ": process " + process.pid() + ": " + String.join(" ", command));

        return run;
    }

    private @NotNull String readPort(@NotNull Run host) throws IOException, InterruptedException {
        Path portFile = host.folder.resolve(PORT_FILE);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(PORT_TIMEOUT_SECONDS);

        while (!Files.isRegularFile(portFile)) {
            if (!host.process.isAlive() || System.nanoTime() > deadline) {
                throw Exceptions.newIOException("The host {0} wrote no lobby port.", host.name);
            }

            Thread.sleep(PORT_POLL_MILLIS);
        }

        return Files.readString(portFile, StandardCharsets.UTF_8).trim();
    }

    private boolean await(@NotNull Run run) throws InterruptedException {
        long start = System.nanoTime();
        boolean finished = run.process.waitFor(RUN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        int exit = finished ? run.process.exitValue() : -1;

        this.report.add(run.name + ": process " + run.process.pid() + (finished ? " exited with " + exit : " ran too long") + " after " +
                        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) + " ms of waiting");

        return finished && exit == 0;
    }

    private boolean compare(@NotNull String kind, @NotNull Run first, @NotNull Run second, boolean replays) throws IOException {
        List<String> firstHashes = Files.readAllLines(first.folder.resolve(TICK_HASHES_FILE));
        List<String> secondHashes = Files.readAllLines(second.folder.resolve(TICK_HASHES_FILE));
        String firstOutcome = Files.readString(first.folder.resolve(OUTCOME_FILE)).trim();
        String secondOutcome = Files.readString(second.folder.resolve(OUTCOME_FILE)).trim();
        boolean hashesEqual = !firstHashes.isEmpty() && firstHashes.equals(secondHashes);
        boolean outcomesEqual = firstOutcome.equals(secondOutcome);
        boolean replaysEqual = true;

        this.report.add(kind + ": " + firstHashes.size() + " and " + secondHashes.size() + " per-tick state hashes, " +
                        (hashesEqual ? "equal" : "different"));
        this.report.add(kind + ": outcome [" + firstOutcome.replace('\n', ' ') + "] and [" + secondOutcome.replace('\n', ' ') + "], " +
                        (outcomesEqual ? "equal" : "different"));

        if (replays) {
            Path firstReplay = findReplay(first.folder);
            Path secondReplay = findReplay(second.folder);

            replaysEqual = firstReplay != null && secondReplay != null &&
                           Arrays.equals(Files.readAllBytes(firstReplay), Files.readAllBytes(secondReplay));
            this.report.add(kind + ": replays " + firstReplay + " and " + secondReplay + ", " + (replaysEqual ? "equal" : "different or missing"));
        }

        return hashesEqual && outcomesEqual && replaysEqual;
    }

    /**
     * Compares the per-tick state hashes of the local game and of the network game of the same seed and map: the orders of the network
     * game's local players must make them differ from a tick after the start on.
     */
    private boolean compareChanged(@NotNull Run local, @NotNull Run network) throws IOException {
        List<String> localHashes = Files.readAllLines(local.folder.resolve(TICK_HASHES_FILE));
        List<String> networkHashes = Files.readAllLines(network.folder.resolve(TICK_HASHES_FILE));
        int firstDifference = 0;

        while (firstDifference < localHashes.size() && firstDifference < networkHashes.size() &&
               localHashes.get(firstDifference).equals(networkHashes.get(firstDifference))) {
            firstDifference++;
        }

        boolean changed = firstDifference > 0 && !localHashes.equals(networkHashes);

        this.report.add("orders: the network game's state hashes " +
                        (changed ? "leave the local game's after tick " + (firstDifference + 1)
                                 : "do not leave the local game's after its start"));

        return changed;
    }

    /**
     * Plays the host's replay of the network game back in a new JVM and compares its per-tick state hashes and outcome with the host's.
     */
    private boolean compareReplay(@NotNull Run host) throws IOException, InterruptedException {
        return this.compareReplay(host, "network-replay", "replay");
    }

    private boolean compareReplay(@NotNull Run host, @NotNull String name, @NotNull String kind) throws IOException, InterruptedException {
        Path replay = findReplay(host.folder);

        if (replay == null) {
            this.report.add(kind + ": the host wrote no replay");

            return false;
        }

        Run playback = this.start(name, PLAY_REPLAY_TASK, List.of("--replay", replay.toString()), List.of());

        return this.await(playback) && this.compare(kind, host, playback, false);
    }

    /**
     * Plays a tick-stamped network game that allows rollback over jittery game and message links on 127.0.0.1, compares the host's and
     * the guest's hashes, outcomes and replays, and plays the host's replay back.
     */
    private boolean compareRollback() throws IOException, InterruptedException {
        String jitter = Integer.toString(JITTER_MILLIS);
        Run host = this.start("rollback-host", NETWORK_GAME_TASK, List.of(),
                              List.of("--host", this.workFolder.resolve("rollback-host").resolve(PORT_FILE).toString(),
                                      "--rollback", "--jitter", jitter, "--seed", this.seed, "--map", this.map));
        String port = this.readPort(host);
        Run joiner = this.start("rollback-joiner", NETWORK_GAME_TASK, List.of("--join", LOOPBACK + ':' + port), List.of("--jitter", jitter));

        return this.await(host) & this.await(joiner) && this.compare("rollback", host, joiner, true) &&
               this.compareReplay(host, "rollback-replay", "rollback replay");
    }

    /**
     * Plays the network game over Beacon.Link: opens a node on 127.0.0.1 in this JVM, starts a host JVM that publishes a room there and a
     * guest JVM that joins it, and compares their state hashes, outcomes and replays, and the hashes and outcome with the network run's.
     */
    private boolean compareBeaconLink(@NotNull Run network) throws IOException, InterruptedException {
        PeerSocket node = PeerSocket.open(PeerConfiguration.createDefault(), IdentityKeyPair.generate(new SecureRandom()),
                                          new InetSocketAddress(LOOPBACK, ANY_PORT), ProtocolClock.SYSTEM, new SecureRandom());
        String address = LOOPBACK + ':' + node.getLocalAddress().getPort();

        try (WorkService work = WorkService.create(WorkSettings.createDefault())) {
            ServiceThread loop = work.getRoot().startThread(ThreadSpec.named(NODE_THREAD_NAME), () -> {
                try {
                    while (!node.isStopped()) {
                        node.poll(NODE_POLL_MILLIS);
                    }
                } catch (IOException exception) {
                    throw Exceptions.newUncheckedIOException(exception);
                }
            });

            this.report.add("beaconlink: node at " + address + " in the check's JVM");

            try {
                // The runtime's --seed names the node; the task's --seed after -- is the game's random seed.
                Run host = this.start("beaconlink-host", NETWORK_GAME_TASK, List.of("--seed", address),
                                      List.of("--beaconlink-host", "--seed", this.seed, "--map", this.map));
                Run joiner = this.start("beaconlink-joiner", NETWORK_GAME_TASK, List.of("--seed", address),
                                        List.of("--beaconlink-join", "--seed", this.seed, "--map", this.map));

                return this.await(host) & this.await(joiner) && this.compare("beaconlink", host, joiner, true) &&
                       this.compare("beaconlink and network", network, host, false);
            } finally {
                node.stop();
                loop.join(Duration.ofMillis(NODE_STOP_MILLIS));
                node.close();
            }
        }
    }

    /**
     * Stops the started JVMs that still run: only the processes this check started.
     */
    private void stopRuns() {
        for (Run run : this.runs) {
            if (run.process.isAlive()) {
                this.report.add(run.name + ": stopping process " + run.process.pid());
                run.process.destroyForcibly();
            }
        }
    }
}
