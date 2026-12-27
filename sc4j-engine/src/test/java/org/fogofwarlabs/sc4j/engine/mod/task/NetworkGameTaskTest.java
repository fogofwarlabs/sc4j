package org.fogofwarlabs.sc4j.engine.mod.task;

import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.room.RoomGameScenario;
import org.fogofwarlabs.sc4j.engine.mod.test.NetworkGameTaskScenario;
import org.fogofwarlabs.sc4j.engine.mod.test.NetworkGameTaskScenario.TaskOutput;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests that two runtimes of a mod play one network game with the network game task, over the loopback address, turn-based or tick-stamped
 * with jitter: both write the same per-tick state hashes, outcome and replay, and the local players' orders change the game.
 */
final class NetworkGameTaskTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "skirmish", "name": {"en": "Skirmish"}, "version": "1.0.0",
                                                     "engine": "%s", "entry": "org.example.SkirmishMod"}
                                                    """.formatted(EngineVersion.CURRENT);

    private static final @NotNull String SEED = "7";
    private static final int TICKS = 600;
    private static final int ROLLBACK_TICKS = 300;
    private static final @NotNull String JITTER_MILLIS = "40";

    /**
     * Registers the skirmish games on Twin Rocks and the engine replay format of the run's identity.
     */
    private static final class SkirmishMod implements Mod {
        private final @NotNull RoomGameScenario games;

        private SkirmishMod(@NotNull RoomGameScenario games) {
            this.games = games;
        }

        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
            registration.registerGames(definition -> this.games);
            registration.registerReplayFormat(fileContext -> new EngineReplayFormat(fileContext.getIdentity(), this.games.getCommands(),
                                                                                    this.games.getSetupCodec()));
        }

        @Override
        public void close() {
            // The test mod opened nothing.
        }
    }

    private static @NotNull NetworkGameTaskScenario createScenario() {
        return new NetworkGameTaskScenario((folder, arguments) -> {
            ModManifest manifest = ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8));

            return TestModHost.open(manifest, new SkirmishMod(new RoomGameScenario()), folder, arguments);
        });
    }

    private static void assertSameGame(@NotNull TaskOutput host, @NotNull TaskOutput guest, int ticks) {
        Assertions.assertEquals(ticks, host.getTickHashes().size(), "the host runs every tick");
        Assertions.assertEquals(host.getTickHashes(), guest.getTickHashes(), "both machines reach the same state after every tick");
        Assertions.assertEquals(host.getOutcome(), guest.getOutcome());
        Assertions.assertNotNull(host.getReplay(), "the host writes its replay");
        Assertions.assertArrayEquals(host.getReplay(), guest.getReplay(), "both machines write the same replay");
    }


    @Test
    void two_runtimes_play_the_same_turn_based_game_which_the_local_orders_change(@TempDir @NotNull Path directory) throws Exception {
        NetworkGameTaskScenario scenario = createScenario();
        String ticks = Integer.toString(TICKS);
        List<TaskOutput> machines = scenario.playNetworkGame(directory, NetworkGameTask.SEED_OPTION, SEED, NetworkGameTask.TICKS_OPTION, ticks);
        TaskOutput local = scenario.runTask(directory.resolve("local"), SimulateTask.NAME, null,
                                            SimulateTask.SEED_OPTION, SEED, SimulateTask.TICKS_OPTION, ticks);
        List<String> networkHashes = machines.getFirst().getTickHashes();
        int firstDifference = 0;

        assertSameGame(machines.getFirst(), machines.getLast(), TICKS);

        while (firstDifference < TICKS && networkHashes.get(firstDifference).equals(local.getTickHashes().get(firstDifference))) {
            firstDifference++;
        }

        Assertions.assertTrue(firstDifference > NetworkGameTask.ORDER_TICK && firstDifference < TICKS,
                              "the orders change the game after their tick, first difference at " + firstDifference);
    }

    @Test
    void two_runtimes_play_the_same_tick_stamped_game_over_jittery_links(@TempDir @NotNull Path directory) throws Exception {
        List<TaskOutput> machines = createScenario().playNetworkGame(directory, NetworkGameTask.SEED_OPTION, SEED, NetworkGameTask.TICKS_OPTION,
                                                                     Integer.toString(ROLLBACK_TICKS), NetworkGameTask.ROLLBACK_FLAG,
                                                                     NetworkGameTask.JITTER_OPTION, JITTER_MILLIS);

        assertSameGame(machines.getFirst(), machines.getLast(), ROLLBACK_TICKS);
    }

    @Test
    void the_task_refuses_a_run_that_hosts_or_joins_no_game_or_lacks_beacon_link(@TempDir @NotNull Path directory) {
        NetworkGameTaskScenario scenario = createScenario();
        JoinTarget join = JoinTarget.ofAddress(new InetSocketAddress(InetAddress.getLoopbackAddress(), 1));

        Assertions.assertThrows(ModException.class, () -> scenario.runTask(directory.resolve("none"), NetworkGameTask.NAME, null));
        Assertions.assertThrows(ModException.class, () -> scenario.runTask(directory.resolve("link"), NetworkGameTask.NAME, null,
                                                                           NetworkGameTask.BEACON_LINK_HOST_FLAG));
        Assertions.assertThrows(ModException.class, () -> scenario.runTask(directory.resolve("both"), NetworkGameTask.NAME, join,
                                                                           NetworkGameTask.BEACON_LINK_JOIN_FLAG));
    }
}
