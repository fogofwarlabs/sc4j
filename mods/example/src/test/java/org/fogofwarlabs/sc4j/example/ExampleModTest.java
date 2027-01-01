package org.fogofwarlabs.sc4j.example;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.fogofwarlabs.sc4j.engine.mod.host.JarModSource;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.task.NetworkGameTask;
import org.fogofwarlabs.sc4j.engine.mod.task.NetworkTestTask;
import org.fogofwarlabs.sc4j.engine.mod.task.PlayReplayTask;
import org.fogofwarlabs.sc4j.engine.mod.task.SimulateTask;
import org.fogofwarlabs.sc4j.engine.mod.test.NetworkGameTaskScenario;
import org.fogofwarlabs.sc4j.engine.mod.test.NetworkGameTaskScenario.TaskOutput;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.example.map.ExampleMaps;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the example booted by the engine's mod host on the engine's tasks: its jar plays a computer game to its end and records its
 * replay, a run of that replay reproduces the state hash of every tick and the outcome, two machines in one process play the same network
 * game, two runtimes of its jar play one network game with the same state hashes, outcome and replay, which plays back to those hashes, its
 * tool lists its maps, and it refuses an unknown map and a damaged replay.
 */
final class ExampleModTest {
    private static final @NotNull String SEED = "20261217";
    private static final @NotNull String NETWORK_TICKS = "300";
    private static final @NotNull String INSTALL_FOLDER = "install";

    private static @NotNull JarModSource jar;

    private static @NotNull LaunchRequest createTask(@NotNull String name) {
        return new LaunchRequest.Builder().setTask(name).build();
    }

    private static @NotNull ModHost openJar(@NotNull Path directory, @NotNull String @NotNull ... arguments) throws IOException,
                                                                                                                    ModException,
                                                                                                                    SettingValuesException {
        return ModHost.open(jar, TestModHost.createOptions(directory.resolve(INSTALL_FOLDER)).setArguments(List.of(arguments))
                                            .setArgumentsTyped(true).build());
    }

    private static @NotNull ModHost openClasses(@NotNull Path directory, @NotNull String @NotNull ... arguments) throws IOException,
                                                                                                                        ManifestException,
                                                                                                                        ModException,
                                                                                                                        SettingValuesException {
        return TestModHost.open(TestModHost.readManifest(ExampleMod.class), new ExampleMod(), directory.resolve(INSTALL_FOLDER), arguments);
    }

    private static @Nullable ReplayRequest findReplay(@NotNull ModHost host, @NotNull Path file) throws IOException {
        return ReplayRequest.find(LocalFile.of(file), host.getRun().getReplays().getFormats());
    }

    @BeforeAll
    static void readJar() throws ModException {
        jar = JarModSource.read(ExampleTestResources.getModJar());
    }

    @AfterAll
    static void closeJar() throws IOException {
        jar.close();
    }


    @Test
    void a_simulated_game_of_the_jar_records_a_replay_that_reproduces_every_game_tick(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                               ModException,
                                                                                                                               SettingValuesException {
        Path liveHashes = directory.resolve("live-hashes.txt");
        Path liveOutcome = directory.resolve("live-outcome.txt");
        Path replayHashes = directory.resolve("replay-hashes.txt");
        Path replayOutcome = directory.resolve("replay-outcome.txt");
        Path replay = directory.resolve("replays").resolve("game.sc4r");

        try (ModHost host = openJar(directory, SimulateTask.SEED_OPTION, SEED, SimulateTask.TICK_HASHES_OPTION, liveHashes.toString(),
                                    SimulateTask.OUTCOME_OPTION, liveOutcome.toString(), SimulateTask.RECORD_OPTION, replay.toString())) {
            Assertions.assertTrue(host.getTaskNames().containsAll(List.of(SimulateTask.NAME, PlayReplayTask.NAME, NetworkTestTask.NAME,
                                                                          NetworkGameTask.NAME)));
            host.launch(createTask(SimulateTask.NAME));
        }

        Assertions.assertTrue(Files.isRegularFile(replay));

        try (ModHost host = openJar(directory, PlayReplayTask.TICK_HASHES_OPTION, replayHashes.toString(),
                                    PlayReplayTask.OUTCOME_OPTION, replayOutcome.toString())) {
            ReplayRequest request = findReplay(host, replay);

            Assertions.assertNotNull(request, "the example reads its own replay");
            host.launch(new LaunchRequest.Builder().setTask(PlayReplayTask.NAME).setReplay(request).build());
        }

        List<String> live = Files.readAllLines(liveHashes);

        Assertions.assertFalse(live.isEmpty());
        Assertions.assertEquals(live, Files.readAllLines(replayHashes));
        Assertions.assertEquals(Files.readString(liveOutcome), Files.readString(replayOutcome));
    }

    @Test
    void two_machines_in_one_process_play_the_same_network_game(@TempDir @NotNull Path directory) throws IOException,
                                                                                                         ManifestException,
                                                                                                         ModException,
                                                                                                         SettingValuesException {
        Path hashes = directory.resolve("network-hashes.txt");

        try (ModHost host = openClasses(directory, NetworkTestTask.TICKS_OPTION, NETWORK_TICKS,
                                        NetworkTestTask.TICK_HASHES_OPTION, hashes.toString())) {
            host.launch(createTask(NetworkTestTask.NAME));
        }

        Assertions.assertEquals(Integer.parseInt(NETWORK_TICKS), Files.readAllLines(hashes).size());
    }

    @Test
    void two_runtimes_of_the_jar_play_one_network_game_whose_replay_plays_back(@TempDir @NotNull Path directory) throws Exception {
        NetworkGameTaskScenario scenario = new NetworkGameTaskScenario(ExampleModTest::openJar);
        List<TaskOutput> machines = scenario.playNetworkGame(directory, NetworkGameTask.SEED_OPTION, SEED,
                                                             NetworkGameTask.TICKS_OPTION, NETWORK_TICKS);
        TaskOutput host = machines.getFirst();
        TaskOutput guest = machines.getLast();
        byte[] replay = host.findReplay();
        Path replayFile = directory.resolve("network-game.sc4r");
        Path replayHashes = directory.resolve("network-replay-hashes.txt");

        Assertions.assertEquals(Integer.parseInt(NETWORK_TICKS), host.getTickHashes().size(), "the host runs every tick");
        Assertions.assertEquals(host.getTickHashes(), guest.getTickHashes(), "both runtimes reach the same state after every tick");
        Assertions.assertEquals(host.getOutcome(), guest.getOutcome());
        Assertions.assertNotNull(replay, "the host writes its replay");
        Assertions.assertArrayEquals(replay, guest.findReplay(), "both runtimes write the same replay");

        Files.write(replayFile, replay);

        try (ModHost runtime = openJar(directory.resolve("replay"), PlayReplayTask.TICK_HASHES_OPTION, replayHashes.toString())) {
            ReplayRequest request = findReplay(runtime, replayFile);

            Assertions.assertNotNull(request, "the example reads the network game's replay");
            runtime.launch(new LaunchRequest.Builder().setTask(PlayReplayTask.NAME).setReplay(request).build());
        }

        Assertions.assertEquals(host.getTickHashes(), Files.readAllLines(replayHashes), "the replay plays the network game back");
    }

    @Test
    void the_maps_tool_prints_the_names_of_the_maps(@TempDir @NotNull Path directory) throws IOException,
                                                                                             ModException,
                                                                                             SettingValuesException {
        ByteArrayOutputStream printed = new ByteArrayOutputStream();
        PrintStream standardOutput = System.out;
        int status;

        System.setOut(new PrintStream(printed, true, StandardCharsets.UTF_8));

        try {
            status = ModHost.runTool(jar, TestModHost.createOptions(directory.resolve(INSTALL_FOLDER)).build(), "maps");
        } finally {
            System.setOut(standardOutput);
        }

        Assertions.assertEquals(0, status);
        Assertions.assertTrue(printed.toString(StandardCharsets.UTF_8).lines().toList().contains(ExampleMaps.CROSSING), printed.toString());
    }

    @Test
    void the_example_refuses_an_unknown_map_and_a_damaged_replay(@TempDir @NotNull Path directory) throws IOException,
                                                                                                          ManifestException,
                                                                                                          ModException,
                                                                                                          SettingValuesException {
        Path damaged = Files.write(directory.resolve("damaged.sc4r"), new byte[]{'S', 'C', '4', 'R', 0, 1, 0, 0, 0, 0});

        try (ModHost host = openClasses(directory, SimulateTask.MAP_OPTION, "Nowhere")) {
            Assertions.assertThrows(ModException.class, () -> host.launch(createTask(SimulateTask.NAME)));
            Assertions.assertThrows(ModException.class, () -> host.launch(createTask("unknown")));
        }

        try (ModHost host = openClasses(directory)) {
            ReplayRequest request = findReplay(host, damaged);

            Assertions.assertNotNull(request, "the damaged replay starts like an engine replay");
            Assertions.assertThrows(ModException.class,
                                    () -> host.launch(new LaunchRequest.Builder().setTask(PlayReplayTask.NAME).setReplay(request).build()));
            Assertions.assertThrows(ModException.class, () -> host.launch(createTask(PlayReplayTask.NAME)), "the task needs a replay");
        }
    }
}
