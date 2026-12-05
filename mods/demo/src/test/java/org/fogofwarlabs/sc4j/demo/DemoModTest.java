package org.fogofwarlabs.sc4j.demo;

import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.fogofwarlabs.sc4j.engine.mod.host.JarModSource;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.task.NetworkTestTask;
import org.fogofwarlabs.sc4j.engine.mod.task.PlayReplayTask;
import org.fogofwarlabs.sc4j.engine.mod.task.SimulateTask;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the demo booted by the engine's mod host on the engine's headless tasks: its jar plays a computer game to its end and records its
 * replay, a run of that replay reproduces the state hash of every game tick and the outcome, two machines in one process play the same network
 * game, its tool lists its maps, and it refuses an unknown map and a damaged replay. (A run with a window opens the demo's client; its scenes
 * are tested offscreen.)
 */
final class DemoModTest {
    private static final @NotNull String SEED = "20261107";
    private static final @NotNull String NETWORK_TICKS = "300";

    private static @NotNull LaunchRequest createTask(@NotNull String name) {
        return new LaunchRequest.Builder().setTask(name).build();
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
                                                                          DemoNetworkTask.NAME)));
            host.launch(createTask(SimulateTask.NAME));
        }

        Assertions.assertTrue(Files.isRegularFile(replay));

        try (ModHost host = openJar(directory, PlayReplayTask.TICK_HASHES_OPTION, replayHashes.toString(),
                                    PlayReplayTask.OUTCOME_OPTION, replayOutcome.toString())) {
            ReplayRequest request = ReplayRequest.find(replay, host.getRun().getReplayFormats());

            Assertions.assertNotNull(request, "the demo reads its own replay");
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

        try (ModHost host = TestModHost.open(TestModHost.readManifest(DemoMod.class), new DemoMod(), directory,
                                             NetworkTestTask.TICKS_OPTION, NETWORK_TICKS, NetworkTestTask.TICK_HASHES_OPTION, hashes.toString())) {
            host.launch(createTask(NetworkTestTask.NAME));
        }

        Assertions.assertEquals(Integer.parseInt(NETWORK_TICKS), Files.readAllLines(hashes).size());

        try (ModHost host = TestModHost.open(TestModHost.readManifest(DemoMod.class), new DemoMod(), directory,
                                             NetworkTestTask.TICKS_OPTION, NETWORK_TICKS, NetworkTestTask.ROLLBACK_FLAG)) {
            host.launch(createTask(NetworkTestTask.NAME));
        }
    }

    @Test
    void the_demo_refuses_an_unknown_map_and_a_damaged_replay(@TempDir @NotNull Path directory) throws IOException,
                                                                                                       ManifestException,
                                                                                                       ModException,
                                                                                                       SettingValuesException {
        Path damaged = Files.write(directory.resolve("damaged.sc4r"), new byte[]{'S', 'C', '4', 'R', 0, 1, 0, 0, 0, 0});

        try (ModHost host = TestModHost.open(TestModHost.readManifest(DemoMod.class), new DemoMod(), directory, SimulateTask.MAP_OPTION, "Nowhere")) {
            Assertions.assertThrows(ModException.class, () -> host.launch(createTask(SimulateTask.NAME)));
            Assertions.assertThrows(ModException.class, () -> host.launch(createTask("unknown")));
        }

        try (ModHost host = TestModHost.open(TestModHost.readManifest(DemoMod.class), new DemoMod(), directory)) {
            ReplayRequest request = ReplayRequest.find(damaged, host.getRun().getReplayFormats());

            Assertions.assertNotNull(request, "the damaged replay starts like an engine replay");
            Assertions.assertThrows(ModException.class,
                                    () -> host.launch(new LaunchRequest.Builder().setTask(PlayReplayTask.NAME).setReplay(request).build()));
            Assertions.assertThrows(ModException.class, () -> host.launch(createTask(PlayReplayTask.NAME)), "the task needs a replay");
            Assertions.assertEquals(0, host.runTool(DemoMod.MAPS_TOOL, List.of()));
        }
    }

    private static @NotNull ModHost openJar(@NotNull Path directory, @NotNull String @NotNull ... arguments) throws IOException,
                                                                                                                    ModException,
                                                                                                                    SettingValuesException {
        return ModHost.open(JarModSource.read(DemoTestResources.getModJar()),
                            TestModHost.createOptions(directory).setArguments(List.of(arguments)).build());
    }
}
