package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.log.RollingLogFile;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountException;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountProblem;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountStore;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.LearnedPeer;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.PeerStore;
import org.fogofwarlabs.sc4j.beaconlink.peer.configuration.PeerConfiguration;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.PlayerStamp;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.PermissionsFile;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.runtime.RuntimeMain;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeExitCode;
import org.fogofwarlabs.sc4j.testmod.*;
import org.fogofwarlabs.sc4j.translate.service.indextranslate.IndexTranslatePreset;
import org.fogofwarlabs.sc4j.translate.service.nllb.NllbPreset;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Tests the runtime sequence against test mod jars: a normal run with its reverse shutdown, the exit code of each kind of failure, a run
 * without a launcher link that can be connected, the permissions of a run from its command line and the permissions file, and the Beacon.Link
 * of a run: offered only with a seed source, reaching a node on 127.0.0.1 with an account and keeping it in the peers file, and two games of
 * one account at once while the account cannot be deleted, and a durable task of a run whose JVM shuts down.
 */
final class RuntimeSessionTest {
    private static final @NotNull String MOD_ID = "recording";
    private static final @NotNull String AFTER_RUN_MESSAGE = "AFTER RUN: not in the run's log file";
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "recording", "name": {"en": "Recording"}, "version": "1.0.0", "engine": "%s", "entry": "%s",
                                                     "tools": [{"id": "echo", "entry": "org.fogofwarlabs.sc4j.testmod.EchoTool"},
                                                               {"id": "read", "entry": "org.fogofwarlabs.sc4j.testmod.ReadTool"},
                                                               {"id": "restart", "entry": "org.fogofwarlabs.sc4j.testmod.RestartTool"}],
                                                     "settings": [
                                                       {"key": "dataDirectory", "type": "directory", "required": true, "label": {"en": "Data"}},
                                                       {"key": "headlessCapable", "type": "boolean", "default": true, "label": {"en": "Headless"}}
                                                     ]}
                                                    """;

    /**
     * The manifest of two mods that share their game folder setting; its uninstall entry is not recorded, so nothing is detected.
     */
    private static final @NotNull String GAME_MANIFEST = """
                                                         {"format": 1, "id": "%s", "name": {"en": "Game mod"}, "version": "1.0.0", "engine": "%s", "entry": "%s",
                                                          "settings": [{"key": "gameFolder", "type": "directory", "required": true, "label": {"en": "Test game folder"},
                                                                        "check": {"contains": ["game.info"]}, "detect": {"uninstallEntries": ["SC4J Test Game Without Entry"]},
                                                                        "shared": "test-game"},
                                                                       {"key": "headlessCapable", "type": "boolean", "default": true, "label": {"en": "Headless"}}]}
                                                         """;
    private static final @NotNull List<@NotNull String> GAME_MOD_IDS = List.of("game-a", "game-b");
    private static final @NotNull String BEACON_MOD_ID = "beacon-test";
    private static final @NotNull String BEACON_MANIFEST = """
                                                           {"format": 1, "id": "beacon-test", "name": {"en": "Beacon test"}, "version": "1.0.0", "engine": "%s", "entry": "%s"}
                                                           """;
    private static final @NotNull String SAVING_MOD_ID = "saving";
    private static final @NotNull String SAVING_MANIFEST = """
                                                           {"format": 1, "id": "saving", "name": {"en": "Saving"}, "version": "1.0.0", "engine": "%s", "entry": "%s",
                                                            "tools": [{"id": "save", "entry": "org.fogofwarlabs.sc4j.testmod.SaveTool"}]}
                                                           """;
    private static final @NotNull InetAddress LOOPBACK = InetAddress.ofLiteral("127.0.0.1");
    private static final int STAMP_DIFFICULTY = 16;
    private static final long NODE_POLL_MILLIS = 20L;
    private static final long RUN_SECONDS = 120L;
    private static final long STOP_SECONDS = 10L;
    private static final long TEST_SECONDS = 300L;

    /**
     * The start of an engine replay: the magic {@code SC4R}, the format version {@code 1} and four more bytes, which the format's
     * identification accepts.
     */
    private static final byte @NotNull [] ENGINE_REPLAY_START = {'S', 'C', '4', 'R', 0, 1, 0, 0, 0, 0};

    private static final int RUN_REGISTERED_FIELD = 0;
    private static final int RUN_PLAYER_KEY_FIELD = 1;
    private static final int RUN_CONNECTION_FIELD = 2;

    private static @NotNull String readLog(@NotNull InstallLayout install, @NotNull String modId) throws IOException {
        return Files.readString(install.getModLayout(modId).getLogDirectory().resolve(RollingLogFile.FILE_NAME));
    }

    @Test
    void run_should_run_the_task_and_close_the_mod(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory.resolve("install"), MANIFEST.formatted(EngineVersion.CURRENT, RecordingMod.class.getName()),
                                              true, true);
        Path replay = Files.write(directory.resolve("game." + EngineReplayFormat.FILE_EXTENSION), ENGINE_REPLAY_START);
        RuntimeExitCode exitCode = run(install, "--task", TestTask.NAME, "--language", "ko", "--replay", replay.toString(),
                                       "--join", "localhost:6121", "--", "--skirmish", "maps/x.json");
        Path storage = install.getModLayout(MOD_ID).getStorageDirectory();

        Assertions.assertEquals(RuntimeExitCode.SUCCESS, exitCode);
        Assertions.assertEquals(List.of("headless=true", "replay=" + replay.toAbsolutePath(), "join=localhost:6121",
                                        "arguments=[--skirmish, maps/x.json]", "identity=recording", "units=" + RecordingMod.UNIT_LIMIT,
                                        "replayFormat=" + EngineReplayFormat.NAME, "saveFormats=1", "locale=ko"),
                                Files.readAllLines(storage.resolve(RecordingTask.LAUNCH_FILE)));
        Assertions.assertTrue(Files.isRegularFile(storage.resolve(RecordingMod.CLOSED_FILE)));

        Path logFile = install.getModLayout(MOD_ID).getLogDirectory().resolve(RollingLogFile.FILE_NAME);

        Logger.of(RuntimeSessionTest.class).info(AFTER_RUN_MESSAGE);

        Assertions.assertTrue(Files.readString(logFile).contains("RUNTIME END: exit code 0"));
        Assertions.assertFalse(Files.readString(logFile).contains(AFTER_RUN_MESSAGE));
    }

    @Test
    void run_process_should_run_a_tool_of_a_mod_that_is_not_set_up_and_refuses_the_run(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory, MANIFEST.formatted(EngineVersion.CURRENT, RefusingMod.class.getName()), false, true);
        Path storage = install.getModLayout(MOD_ID).getStorageDirectory();
        List<String> arguments = List.of("--install", install.getRoot().toString(),
                                         "--mod", install.getModsDirectory().resolve(MOD_ID + ".jar").toString(),
                                         "--tool", EchoTool.ID, "--", "a", "b", "c");

        Assertions.assertEquals(3, RuntimeSession.runProcess(arguments.toArray(String[]::new)));
        Assertions.assertEquals("[a, b, c]", Files.readString(storage.resolve(EchoTool.ARGUMENTS_FILE)));
        Assertions.assertTrue(readLog(install, MOD_ID).contains("TOOL END: echo status 3"));
        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE, run(install, "--tool", "unknown"));
        Assertions.assertTrue(readLog(install, MOD_ID).contains("has no tool unknown"));
    }

    @Test
    void run_should_let_a_tool_read_what_the_user_named_and_no_file_a_mod_named(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory.resolve("install"), MANIFEST.formatted(EngineVersion.CURRENT, RecordingMod.class.getName()),
                                              true, true);
        Path folder = Files.createDirectories(directory.resolve("notes"));
        String file = Files.writeString(folder.resolve("notes.txt"), "notes").toString();
        PermissionsFile permissions = new PermissionsFile(install.getLauncherFiles().getPermissionsFile());

        Assertions.assertEquals("notes", readWithTool(install, file), "typed by the user");
        Assertions.assertEquals(ReadTool.DENIED, readWithTool(install, file, "--started-by-mod"), "no launcher to ask");
        Assertions.assertEquals("notes", readWithTool(install, file, "--started-by-mod", "--allow", "read-file=" + file));
        Assertions.assertEquals("notes", readWithTool(install, file, "--started-by-mod", "--allow", "all"));

        permissions.add("other", List.of(Permission.ofReadFile(file)));

        Assertions.assertEquals(ReadTool.DENIED, readWithTool(install, file, "--started-by-mod"), "always allowed another mod");

        permissions.add(MOD_ID, List.of(Permission.ofReadFolder(folder.toString())));

        Assertions.assertEquals("notes", readWithTool(install, file, "--started-by-mod"), "always allowed");
    }

    @Test
    @Timeout(TEST_SECONDS)
    void a_tool_starts_the_runtime_again_and_gets_the_status_of_that_run(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory, MANIFEST.formatted(EngineVersion.CURRENT, RecordingMod.class.getName()), true, true);
        List<String> arguments = List.of("--install", install.getRoot().toString(),
                                         "--mod", install.getModsDirectory().resolve(MOD_ID + ".jar").toString(),
                                         "--tool", RestartTool.ID, "--", "a");

        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE.getStatus(), RuntimeSession.runProcess(arguments.toArray(String[]::new)),
                                "the test mod has no client");
        Assertions.assertTrue(readLog(install, MOD_ID).contains("has no client"));
    }

    @Test
    void run_should_refuse_a_mod_whose_code_uses_what_is_closed_to_mods(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        Files.createDirectories(install.getModsDirectory());
        TestJarUtils.write(install.getModsDirectory().resolve(BEACON_MOD_ID + ".jar"),
                           TestJarUtils.createEntries(BEACON_MANIFEST.formatted(EngineVersion.CURRENT, ClosedMod.class.getName()), ClosedMod.class));

        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE, runMod(install, BEACON_MOD_ID));
        Assertions.assertTrue(readLog(install, BEACON_MOD_ID).contains("java.nio.file"), readLog(install, BEACON_MOD_ID));
    }

    @Test
    void run_should_end_with_configuration_error_for_a_replay_in_none_of_the_mod_formats(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory.resolve("install"), MANIFEST.formatted(EngineVersion.CURRENT, RecordingMod.class.getName()),
                                              true, true);
        Path foreign = Files.writeString(directory.resolve("foreign.bin"), "not a replay of this mod");
        Path missing = directory.resolve("missing.sc4r");

        Assertions.assertEquals(RuntimeExitCode.CONFIGURATION_ERROR, run(install, "--replay", foreign.toString()));
        Assertions.assertTrue(readLog(install, MOD_ID).contains("is no replay of the mod"));
        Assertions.assertEquals(RuntimeExitCode.CONFIGURATION_ERROR, run(install, "--replay", missing.toString()));
        Assertions.assertTrue(readLog(install, MOD_ID).contains("The file does not exist: "));
        Assertions.assertFalse(Files.exists(install.getModLayout(MOD_ID).getStorageDirectory().resolve(RecordingTask.LAUNCH_FILE)));
    }

    @Test
    void run_should_end_with_mod_failure_for_a_broken_manifest_or_engine(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout broken = createInstall(directory.resolve("broken"), "{\"format\": 1, \"id\": ", true, true);
        InstallLayout future = createInstall(directory.resolve("future"), MANIFEST.formatted("1.0", RecordingMod.class.getName()), true, true);

        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE, run(broken));
        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE, run(future));
    }

    @Test
    void run_should_end_with_configuration_error_for_a_missing_required_setting(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory, MANIFEST.formatted(EngineVersion.CURRENT, RecordingMod.class.getName()), false, true);

        Assertions.assertEquals(RuntimeExitCode.CONFIGURATION_ERROR, run(install));
        Assertions.assertFalse(Files.exists(install.getModLayout(MOD_ID).getStorageDirectory()));
    }

    @Test
    void run_should_accept_typed_settings_and_end_with_configuration_error_for_an_unknown_one(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory, MANIFEST.formatted(EngineVersion.CURRENT, RecordingMod.class.getName()), false, true);
        String data = "dataDirectory=" + directory.resolve("data");

        Assertions.assertEquals(RuntimeExitCode.SUCCESS, run(install, "--setting", data, "--task", TestTask.NAME));
        Assertions.assertFalse(Files.exists(install.getModLayout(MOD_ID).getSettingsFile()));
        Assertions.assertEquals(RuntimeExitCode.CONFIGURATION_ERROR, run(install, "--setting", data, "--setting", "sound=1"));
        Assertions.assertTrue(readLog(install, MOD_ID).contains("sound is not one of the settings"));
    }

    @Test
    void run_should_end_with_mod_failure_when_the_mod_refuses_the_installation(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory, MANIFEST.formatted(EngineVersion.CURRENT, RefusingMod.class.getName()), true, true);

        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE, run(install));
        Assertions.assertTrue(readLog(install, MOD_ID).contains("is not supported"));
    }

    @Test
    void run_should_end_with_mod_failure_for_an_invalid_simulation(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory, MANIFEST.formatted(EngineVersion.CURRENT, InvalidSimulationMod.class.getName()), true, true);

        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE, run(install));
        Assertions.assertTrue(readLog(install, MOD_ID).contains("invalid simulation"));
    }

    @Test
    void run_should_end_with_mod_failure_for_a_task_the_mod_does_not_have(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory, MANIFEST.formatted(EngineVersion.CURRENT, RecordingMod.class.getName()), true, false);

        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE, run(install, "--task", TestTask.NAME));
        Assertions.assertFalse(Files.exists(install.getModLayout(MOD_ID).getStorageDirectory().resolve(RecordingTask.LAUNCH_FILE)));
        Assertions.assertTrue(Files.isRegularFile(install.getModLayout(MOD_ID).getStorageDirectory().resolve(RecordingMod.CLOSED_FILE)));
    }

    @Test
    void run_should_hand_a_headless_run_to_the_named_task(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout runner = createInstall(directory.resolve("runner"), MANIFEST.formatted(EngineVersion.CURRENT, HeadlessMod.class.getName()),
                                             true, true);
        InstallLayout nothing = createInstall(directory.resolve("nothing"), MANIFEST.formatted(EngineVersion.CURRENT, HeadlessMod.class.getName()),
                                              true, false);

        Assertions.assertEquals(RuntimeExitCode.SUCCESS, run(runner, "--task", TestTask.NAME));
        Assertions.assertEquals("headless=true identity=recording beaconLink=false game=null",
                                Files.readString(runner.getModLayout(MOD_ID).getStorageDirectory().resolve(HeadlessMod.RUN_FILE)));
        Assertions.assertFalse(Files.exists(runner.getBeaconLinkFiles().getDirectory()));

        Files.delete(runner.getModLayout(MOD_ID).getStorageDirectory().resolve(HeadlessMod.RUN_FILE));
        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE, run(runner));
        Assertions.assertTrue(readLog(runner, MOD_ID).contains("has no client"));
        Assertions.assertFalse(Files.exists(runner.getModLayout(MOD_ID).getStorageDirectory().resolve(HeadlessMod.RUN_FILE)));

        Assertions.assertEquals(RuntimeExitCode.MOD_FAILURE, run(nothing, "--task", TestTask.NAME));
        Assertions.assertTrue(readLog(nothing, MOD_ID).contains("has no task run"));
    }

    @Test
    void run_should_go_on_without_a_launcher_link_that_cannot_be_connected(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory.resolve("install"), MANIFEST.formatted(EngineVersion.CURRENT, HeadlessMod.class.getName()),
                                              true, true);
        Path socket = directory.resolve("1.sock");

        Assertions.assertEquals(RuntimeExitCode.SUCCESS, run(install, "--task", TestTask.NAME, "--launcher-link", socket.toString()));
        Assertions.assertTrue(readLog(install, MOD_ID).contains("LAUNCHER LINK: none"));
        Assertions.assertTrue(Files.isRegularFile(install.getModLayout(MOD_ID).getStorageDirectory().resolve(HeadlessMod.RUN_FILE)));
    }

    @Test
    void run_should_give_the_mod_an_unavailable_translator_without_an_installed_preset(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory.resolve("install"), MANIFEST.formatted(EngineVersion.CURRENT, HeadlessMod.class.getName()),
                                              true, true);
        Path translationFile = install.getModLayout(MOD_ID).getStorageDirectory().resolve(HeadlessMod.TRANSLATION_FILE);
        Path logFile = install.getModLayout(MOD_ID).getLogDirectory().resolve(RollingLogFile.FILE_NAME);

        Assertions.assertEquals(RuntimeExitCode.SUCCESS, run(install, "--task", TestTask.NAME));
        Assertions.assertEquals("UNAVAILABLE", Files.readString(translationFile));
        Assertions.assertTrue(Files.readString(logFile).contains("TRANSLATION: none"));

        Assertions.assertEquals(RuntimeExitCode.SUCCESS, run(install, "--task", TestTask.NAME, "--translation-preset", "unknown-preset"));
        Assertions.assertEquals("UNAVAILABLE", Files.readString(translationFile));
        Assertions.assertTrue(Files.readString(logFile).contains("TRANSLATION: unknown preset unknown-preset"));

        Assertions.assertEquals(RuntimeExitCode.SUCCESS,
                                run(install, "--task", TestTask.NAME, "--translation-preset", NllbPreset.DISTILLED_600M.getId()));
        Assertions.assertEquals("UNAVAILABLE", Files.readString(translationFile), "a preset that is not installed translates nothing");
        Assertions.assertTrue(Files.readString(logFile).contains("TRANSLATION: local preset " + NllbPreset.DISTILLED_600M.getId()));

        Assertions.assertEquals(RuntimeExitCode.SUCCESS,
                                run(install, "--task", TestTask.NAME, "--translation-preset", IndexTranslatePreset.INDEX_TRANSLATE_2B.getId(),
                                    "--translation-device", "cpu"));
        Assertions.assertEquals("UNAVAILABLE", Files.readString(translationFile));
        Assertions.assertTrue(Files.readString(logFile).contains("TRANSLATION: local preset " + IndexTranslatePreset.INDEX_TRANSLATE_2B.getId()));
    }

    @Test
    void run_should_end_with_run_failure_when_the_task_fails(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory, MANIFEST.formatted(EngineVersion.CURRENT, RecordingMod.class.getName()), true, true);

        Assertions.assertEquals(RuntimeExitCode.RUN_FAILURE, run(install, "--task", TestTask.NAME, "--join", RecordingTask.FAILING_JOIN));
        Assertions.assertTrue(Files.isRegularFile(install.getModLayout(MOD_ID).getStorageDirectory().resolve(RecordingMod.CLOSED_FILE)));
    }

    @Test
    void run_should_give_every_mod_of_a_shared_setting_the_one_saved_value(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory.resolve("install"));
        Path game = Files.createDirectories(directory.resolve("game"));

        Files.createDirectories(install.getModsDirectory());

        for (String modId : GAME_MOD_IDS) {
            TestJarUtils.write(install.getModsDirectory().resolve(modId + ".jar"),
                               TestJarUtils.createEntries(GAME_MANIFEST.formatted(modId, EngineVersion.CURRENT, HeadlessMod.class.getName()),
                                                          HeadlessMod.class, RecordingMod.class, RecordingTask.class,
                                                          TestTask.class, TestTask.Body.class));
        }

        Assertions.assertEquals(RuntimeExitCode.CONFIGURATION_ERROR, runMod(install, GAME_MOD_IDS.getFirst(), "--task", TestTask.NAME));
        Assertions.assertTrue(readLog(install, GAME_MOD_IDS.getFirst()).contains("value.required"));

        Files.writeString(game.resolve("game.info"), "info");
        new SettingValuesFile(install.getSharedSettingsFile()).write(Map.of("test-game", game.toString()));

        for (String modId : GAME_MOD_IDS) {
            Assertions.assertEquals(RuntimeExitCode.SUCCESS, runMod(install, modId, "--task", TestTask.NAME));
            Assertions.assertEquals("headless=true identity=" + modId + " beaconLink=false game=" + game,
                                    Files.readString(install.getModLayout(modId).getStorageDirectory().resolve(HeadlessMod.RUN_FILE)));
        }
    }

    @Test
    void run_should_offer_beacon_link_only_with_a_seed_source(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = createInstall(directory.resolve("install"), MANIFEST.formatted(EngineVersion.CURRENT, HeadlessMod.class.getName()),
                                              true, true);
        Path runFile = install.getModLayout(MOD_ID).getStorageDirectory().resolve(HeadlessMod.RUN_FILE);
        Path seedsFile = Files.writeString(directory.resolve("seeds.json"), "{\"format\": 1, \"nodes\": [\"127.0.0.1:7455\"]}");
        Path peersFile = directory.resolve("peers.json");

        Assertions.assertEquals(RuntimeExitCode.SUCCESS, run(install, "--task", TestTask.NAME));
        Assertions.assertTrue(Files.readString(runFile).contains("beaconLink=false"), "a guest without a seed source has no Beacon.Link");

        for (List<String> source : List.of(List.of("--seed", "127.0.0.1:7455"), List.of("--seeds", seedsFile.toString()),
                                           List.of("--peers", peersFile.toString()))) {
            List<String> options = new ArrayList<>(source);

            options.addAll(List.of("--task", TestTask.NAME));
            Assertions.assertEquals(RuntimeExitCode.SUCCESS, run(install, options.toArray(String[]::new)), source.toString());
            Assertions.assertTrue(Files.readString(runFile).contains("beaconLink=true"), source.toString());
        }

        Assertions.assertFalse(Files.exists(install.getBeaconLinkFiles().getDirectory()),
                               "the run reads and writes nothing of the install's Beacon.Link folder");
        Assertions.assertFalse(Files.exists(peersFile), "a run whose mod opens no session writes no peers file");
    }

    @Test
    @Timeout(TEST_SECONDS)
    void a_game_started_with_only_its_options_reaches_a_node_and_keeps_it_in_its_peers_file(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                                     InterruptedException {
        InstallLayout install = createBeaconInstall(directory.resolve("install"));
        Account account = createAccount(directory.resolve("beaconlink"), "Alice");
        Path peersFile = directory.resolve("shared").resolve("peers.json");
        Path folder = directory.resolve("game");

        try (PeerSocket node = openNode()) {
            Process game = startGame(install, folder, "--account", account.getDirectory().toString(),
                                     "--seed", "127.0.0.1:" + node.getLocalAddress().getPort(), "--peers", peersFile.toString());

            try {
                pollUntil(node, () -> !game.isAlive(), "the game ends");
            } finally {
                stop(game);
            }

            Assertions.assertEquals(RuntimeExitCode.SUCCESS.getStatus(), game.exitValue(), readOutput(folder));
            Assertions.assertEquals(HexFormat.of().formatHex(account.getKey().getBytes()), readRun(folder)[RUN_PLAYER_KEY_FIELD],
                                    "the game plays with the account's key");
            Assertions.assertTrue(PeerStore.open(peersFile).getPeers().stream().map(LearnedPeer::getKey).toList().contains(node.getPeer().getKey()),
                                  "the game keeps the node it reached in the shared peers file");
        }

        Assertions.assertFalse(Files.exists(install.getBeaconLinkFiles().getDirectory()),
                               "the game reads and writes nothing of the install's Beacon.Link folder");
    }

    @Test
    @Timeout(TEST_SECONDS)
    void two_games_of_one_account_connect_at_once_and_keep_the_account_from_deletion(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                              InterruptedException {
        InstallLayout install = createBeaconInstall(directory.resolve("install"));
        AccountStore store = AccountStore.of(directory.resolve("beaconlink"));
        Account account = createAccount(directory.resolve("beaconlink"), "Alice");
        Path release = directory.resolve("release");
        List<Path> folders = List.of(directory.resolve("first"), directory.resolve("second"));
        List<Process> games = new ArrayList<>();

        try (PeerSocket node = openNode()) {
            String seed = "127.0.0.1:" + node.getLocalAddress().getPort();

            try {
                for (Path folder : folders) {
                    games.add(startGame(install, folder, "--account", account.getDirectory().toString(), "--seed", seed,
                                        "--", BeaconLinkMod.HOLD_ARGUMENT, release.toString()));
                }

                pollUntil(node, () -> folders.stream().allMatch(folder -> Files.exists(folder.resolve(BeaconLinkMod.RUN_FILE))) ||
                                      games.stream().anyMatch(game -> !game.isAlive()), "both games register");

                String[] first = readRun(folders.getFirst());
                String[] second = readRun(folders.getLast());

                Assertions.assertEquals(first[RUN_PLAYER_KEY_FIELD], second[RUN_PLAYER_KEY_FIELD], "one player");
                Assertions.assertNotEquals(first[RUN_CONNECTION_FIELD], second[RUN_CONNECTION_FIELD], "two connections");
                Assertions.assertTrue(store.isInUse(account));

                AccountException refused = Assertions.assertThrows(AccountException.class, () -> store.delete(account));

                Assertions.assertEquals(AccountProblem.IN_USE, refused.getProblem());

                Files.writeString(release, "");
                pollUntil(node, () -> games.stream().noneMatch(Process::isAlive), "both games end");
            } finally {
                for (Process game : games) {
                    stop(game);
                }
            }

            for (int index = 0; index < games.size(); index++) {
                Assertions.assertEquals(RuntimeExitCode.SUCCESS.getStatus(), games.get(index).exitValue(), readOutput(folders.get(index)));
            }
        }

        Assertions.assertFalse(store.isInUse(account));
        store.delete(account);
        Assertions.assertEquals(List.of(), store.list());
    }

    @Test
    void a_shutdown_of_the_jvm_waits_for_the_durable_tasks_of_the_run(@TempDir @NotNull Path directory) throws IOException, InterruptedException {
        InstallLayout install = InstallLayout.of(directory.resolve("install"));
        Path folder = directory.resolve("run");

        Files.createDirectories(install.getModsDirectory());
        TestJarUtils.write(install.getModsDirectory().resolve(SAVING_MOD_ID + ".jar"),
                           TestJarUtils.createEntries(SAVING_MANIFEST.formatted(EngineVersion.CURRENT, RefusingMod.class.getName()),
                                                      RefusingMod.class, SaveTool.class));

        Process process = startRuntime(install, SAVING_MOD_ID, folder, "--tool", SaveTool.ID);

        try {
            Assertions.assertTrue(process.waitFor(RUN_SECONDS, TimeUnit.SECONDS), "the run ends");
        } finally {
            stop(process);
        }

        Assertions.assertEquals(RuntimeExitCode.SUCCESS.getStatus(), process.exitValue(), readOutput(folder));
        Assertions.assertTrue(Files.exists(folder.resolve(SaveTool.SAVED_FILE)), readOutput(folder));
    }

    @Test
    void run_should_end_with_configuration_error_for_an_invalid_command_line(@TempDir @NotNull Path directory) {
        Assertions.assertEquals(RuntimeExitCode.CONFIGURATION_ERROR, RuntimeSession.run(new String[]{"--task", TestTask.NAME}));
        Assertions.assertEquals(RuntimeExitCode.CONFIGURATION_ERROR, RuntimeSession.run(new String[]{"--mod", "a.jar", "--fullscreen"}));
        Assertions.assertEquals(RuntimeExitCode.CONFIGURATION_ERROR,
                                RuntimeSession.run(new String[]{"--install", directory.toString(),
                                                                "--mod", directory.resolve("missing.jar").toString()}));
        Assertions.assertEquals(RuntimeExitCode.SUCCESS, RuntimeSession.run(new String[]{"--help"}));
    }

    private static @NotNull RuntimeExitCode run(@NotNull InstallLayout install, @NotNull String @NotNull ... options) {
        return runMod(install, MOD_ID, options);
    }

    private static @NotNull RuntimeExitCode runMod(@NotNull InstallLayout install, @NotNull String modId, @NotNull String @NotNull ... options) {
        List<String> arguments = new ArrayList<>(List.of("--install", install.getRoot().toString(),
                                                         "--mod", install.getModsDirectory().resolve(modId + ".jar").toString()));

        arguments.addAll(List.of(options));

        return RuntimeSession.run(arguments.toArray(String[]::new));
    }

    private static @NotNull String readWithTool(@NotNull InstallLayout install, @NotNull String file,
                                                @NotNull String @NotNull ... options) throws IOException {
        List<String> arguments = new ArrayList<>(List.of(options));

        arguments.addAll(List.of("--tool", ReadTool.ID, "--", file));

        Assertions.assertEquals(RuntimeExitCode.SUCCESS, run(install, arguments.toArray(String[]::new)));

        return Files.readString(install.getModLayout(MOD_ID).getStorageDirectory().resolve(ReadTool.TEXT_FILE));
    }

    private static @NotNull InstallLayout createInstall(@NotNull Path root, @NotNull String manifest, boolean withSettings,
                                                        boolean headlessCapable) throws IOException {
        InstallLayout install = InstallLayout.of(root);
        Path data = Files.createDirectories(root.resolve("data"));

        Files.createDirectories(install.getModsDirectory());
        TestJarUtils.write(install.getModsDirectory().resolve(MOD_ID + ".jar"),
                           TestJarUtils.createEntries(manifest, RecordingMod.class, RecordingTask.class, RefusingMod.class,
                                                      InvalidSimulationMod.class, InvalidSimulationMod.IdleSystem.class, HeadlessMod.class,
                                                      TestTask.class, TestTask.Body.class, EchoTool.class, ReadTool.class, RestartTool.class));

        if (withSettings) {
            new SettingValuesFile(install.getModLayout(MOD_ID).getSettingsFile()).write(Map.of("dataDirectory", data.toString(),
                                                                                               RecordingMod.HEADLESS_SETTING, headlessCapable));
        }

        return install;
    }

    private static @NotNull InstallLayout createBeaconInstall(@NotNull Path root) throws IOException {
        InstallLayout install = InstallLayout.of(root);

        Files.createDirectories(install.getModsDirectory());
        TestJarUtils.write(install.getModsDirectory().resolve(BEACON_MOD_ID + ".jar"),
                           TestJarUtils.createEntries(BEACON_MANIFEST.formatted(EngineVersion.CURRENT, BeaconLinkMod.class.getName()),
                                                      BeaconLinkMod.class, TestTask.class, TestTask.Body.class));

        return install;
    }

    private static @NotNull Account createAccount(@NotNull Path beaconLinkDirectory, @NotNull String name) throws IOException {
        IdentityKeyPair keyPair = IdentityKeyPair.generate(new SecureRandom());

        return AccountStore.of(beaconLinkDirectory).create(keyPair, PlayerStamp.solve(keyPair.getPublicKey(), name, STAMP_DIFFICULTY),
                                                           STAMP_DIFFICULTY, 0L);
    }

    private static @NotNull PeerSocket openNode() throws IOException {
        PeerConfiguration configuration = new PeerConfiguration.Builder().setPlayerStampDifficulty(STAMP_DIFFICULTY).build();

        return PeerSocket.open(configuration, IdentityKeyPair.generate(new SecureRandom()), new InetSocketAddress(LOOPBACK, 0), ProtocolClock.SYSTEM,
                               new SecureRandom());
    }

    /**
     * Starts the test mod of the Beacon.Link headless as a person starts a game without the launcher, with only the given options for Beacon.Link.
     */
    private static @NotNull Process startGame(@NotNull InstallLayout install, @NotNull Path folder, @NotNull String @NotNull ... options) throws IOException {
        List<String> arguments = new ArrayList<>(List.of("--task", TestTask.NAME));

        arguments.addAll(List.of(options));

        return startRuntime(install, BEACON_MOD_ID, folder, arguments.toArray(String[]::new));
    }

    /**
     * Starts the runtime with a mod in a process of its own, with the mod's storage and log in the given folder.
     */
    private static @NotNull Process startRuntime(@NotNull InstallLayout install, @NotNull String modId, @NotNull Path folder,
                                                 @NotNull String @NotNull ... options) throws IOException {
        String java = ProcessHandle.current().info().command().orElseThrow();
        List<String> command = new ArrayList<>(List.of(java, "-XX:-UsePerfData", "-cp", System.getProperty("java.class.path"),
                                                       RuntimeMain.class.getName(),
                                                       "--install", install.getRoot().toString(),
                                                       "--mod", install.getModsDirectory().resolve(modId + ".jar").toString(),
                                                       "--storage", folder.toString(), "--log", folder.resolve("logs").toString()));

        Files.createDirectories(folder);
        command.addAll(List.of(options));

        return new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(folder.resolve("output.txt").toFile()).start();
    }

    private static void pollUntil(@NotNull PeerSocket node, @NotNull BooleanSupplier condition, @NotNull String description) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(RUN_SECONDS);

        while (!condition.getAsBoolean()) {
            Assertions.assertTrue(System.nanoTime() < deadline, description);
            node.poll(NODE_POLL_MILLIS);
        }
    }

    private static void stop(@NotNull Process process) throws InterruptedException {
        process.destroy();
        process.waitFor(STOP_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * Reads the test mod's run file: {@code registered}, the player key and the connection number.
     */
    private static @NotNull String @NotNull [] readRun(@NotNull Path folder) throws IOException {
        Path file = folder.resolve(BeaconLinkMod.RUN_FILE);

        Assertions.assertTrue(Files.exists(file), readOutput(folder));

        String[] run = Files.readString(file, StandardCharsets.UTF_8).split(" ");

        Assertions.assertEquals(BeaconLinkMod.REGISTERED, run[RUN_REGISTERED_FIELD]);

        return run;
    }

    private static @NotNull String readOutput(@NotNull Path folder) throws IOException {
        Path log = folder.resolve("logs").resolve(RollingLogFile.FILE_NAME);

        return Files.readString(folder.resolve("output.txt"), StandardCharsets.UTF_8) + (Files.exists(log) ? Files.readString(log) : "");
    }
}
