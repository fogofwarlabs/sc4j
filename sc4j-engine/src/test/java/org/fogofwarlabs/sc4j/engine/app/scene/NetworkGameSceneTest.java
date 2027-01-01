package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.hud.WaitingDialog;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMapState;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomChange;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Tests the engine default network game scene: two clients in one process start the game of a room over an in-memory network, wait for each
 * other, chat in it and show the outcome of the decided game, clients with a control hold and advance it and drop a participant, and a scene
 * that fails to open closes its room.
 */
final class NetworkGameSceneTest {
    private static final long SEED = 0x5C4A_2026_1218L;
    private static final long WAIT_SECONDS = 60L;
    private static final int PLAYED_TICKS = 20;
    private static final int CONTINUED_TICKS = 80;
    private static final long WAIT_MILLIS = 1000L;
    /**
     * The waiting times of a participant that is overdue after a short wait and can be dropped from then on.
     */
    private static final @NotNull WaitingTimes SHORT_WAITING_TIMES = new WaitingTimes(200L, 0L, WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS);

    private static final int OPAQUE_ALPHA = 0xFF;

    private static final @NotNull String HOST_NAME = "host";
    private static final @NotNull String JOINER_NAME = "joiner";
    private static final @NotNull String NO_PASSWORD = "";

    private static final @NotNull LaunchRequest CONTROLLED = new LaunchRequest.Builder().setControlPort(0).build();

    /**
     * Runs the frames of two clients in turns at a shared client time.
     */
    private static final class Frames {
        private final @NotNull GameSceneScenario first;
        private final @NotNull GameSceneScenario second;

        private long time;

        private Frames(@NotNull GameSceneScenario first, @NotNull GameSceneScenario second) {
            this.first  = first;
            this.second = second;

            this.time = 0;
        }

        /**
         * Runs one frame of each client one tick duration after the last one.
         */
        private void run() {
            this.time += GameSceneScenario.TICK_MILLIS;

            try {
                this.first.runFrame(this.time);
                this.second.runFrame(this.time);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }
    }

    /**
     * Holds the rooms of a host and a joiner whose game the host started.
     */
    private static final class StartedRooms {
        private final @NotNull RoomSession<NetworkAddress> host;
        private final @NotNull RoomSession<NetworkAddress> joiner;
        private final @NotNull DatagramEndpoint hostEndpoint;

        private StartedRooms(@NotNull RoomSession<NetworkAddress> host, @NotNull RoomSession<NetworkAddress> joiner,
                             @NotNull DatagramEndpoint hostEndpoint) {
            this.host         = host;
            this.joiner       = joiner;
            this.hostEndpoint = hostEndpoint;
        }
    }

    /**
     * Hosts a room on the first client over an in-memory network, joins it from the second client, readies both members and starts the game.
     */
    private static @NotNull StartedRooms startRooms(@NotNull GameSceneScenario first, @NotNull GameSceneScenario second) throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        DatagramEndpoint hostEndpoint = memory.open();
        LanNetwork hostNetwork = new LanNetwork(hostEndpoint);
        RoomSession<NetworkAddress> host = first.hostRoom(hostNetwork, HOST_NAME);
        RoomSession<NetworkAddress> joiner = second.joinRoom(new LanNetwork(memory.open()),
                                                             RoomJoin.direct(hostNetwork.getLocalAddress(), NO_PASSWORD), JOINER_NAME);
        Runnable poll = () -> pollRooms(host, joiner);

        waitUntil(() -> {
            RoomMember local = joiner.getLobby().findLocalMember();

            return local != null && local.getMapState() == LobbyMapState.PRESENT;
        }, poll);

        joiner.getLobby().request(RoomChange.ready(true));
        host.getLobby().request(RoomChange.ready(true));
        waitUntil(host::isReadyToStart, poll);
        host.start(SEED);
        waitUntil(() -> joiner.getNetworkGame().isStarted(), poll);

        return new StartedRooms(host, joiner, hostEndpoint);
    }

    /**
     * Runs rounds until a condition holds, at most {@value #WAIT_SECONDS} seconds, and fails if it does not.
     */
    private static void waitUntil(@NotNull BooleanSupplier condition, @NotNull Runnable round) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);

        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            round.run();
        }

        Assertions.assertTrue(condition.getAsBoolean(), "the clients did not get there in time");
    }

    private static void pollRooms(@NotNull RoomSession<?> host, @NotNull RoomSession<?> joiner) {
        try {
            host.poll();
            joiner.poll();
        } catch (IOException exception) {
            Assertions.fail(exception);
        }
    }

    /**
     * Decides a game: the player of the host's slot wins, every other player of a person or a computer loses.
     */
    private static void decide(@NotNull Game game, @NotNull PlayerSlot winner) {
        for (PlayerSlot slot : game.getSetup().getPlayers()) {
            if (slot.getControllerKind() == ControllerKind.HUMAN || slot.getControllerKind() == ControllerKind.COMPUTER) {
                game.getOutcome().decide(game.getPlayer(slot.getSlotIndex()), slot == winner ? PlayerOutcome.VICTORY : PlayerOutcome.DEFEAT);
            }
        }
    }

    private static @NotNull PlayerSlot findSlot(@NotNull NetworkGameScene scene) {
        Game game = scene.getSession().getGame();

        for (PlayerSlot slot : game.getSetup().getPlayers()) {
            if (game.getPlayer(slot.getSlotIndex()) == scene.getSession().findLocalPlayer()) {
                return slot;
            }
        }

        return Assertions.fail("The local player has no slot.");
    }

    /**
     * Finds the opaque team colour a scene shows the player of a slot in.
     */
    private static int findTeamColor(@NotNull NetworkGameScene scene, @NotNull PlayerSlot slot) {
        Player player = scene.getSession().getGame().getPlayer(slot.getSlotIndex());

        return scene.getScreen().getView().getPlayerView(player).getColor() << Byte.SIZE | OPAQUE_ALPHA;
    }

    /**
     * Draws a random value of a game outside its ticks, so that its state differs from the states of the other machines.
     */
    private static void drawRandomValue(@NotNull Game game) {
        DeterministicRandom random = game.getRandom();

        random.setActive(true);
        random.next();
        random.setActive(false);
    }

    /**
     * Connects a program to the control of a client. Frames of both clients run while the program waits for an answer.
     */
    private static @NotNull DevToolsClientScenario connect(@NotNull GameSceneScenario scenario, @NotNull Frames frames) throws IOException, InterruptedException {
        ClientControl control = Objects.requireNonNull(scenario.getClient().findControl());

        return DevToolsClientScenario.connect(URI.create(control.getSocketUrl()).getPort(), frames::run);
    }

    /**
     * Advances both games to a tick and asserts that both stopped there.
     */
    private static void advanceTo(@NotNull DevToolsClientScenario first, @NotNull DevToolsClientScenario second, int tick) {
        long firstId = postAdvance(first, tick);
        long secondId = postAdvance(second, tick);

        for (Map<String, Object> answer : List.of(first.awaitAnswer(firstId), second.awaitAnswer(secondId))) {
            Map<String, Object> result = DevToolsClientScenario.asObject(answer.get("result"));

            Assertions.assertEquals("ticks", result.get("stoppedBy"));
            Assertions.assertEquals((long) tick, result.get("tick"));
        }
    }

    private static long postAdvance(@NotNull DevToolsClientScenario program, int tick) {
        long current = (long) program.call("Game.getState", Map.of()).get("tick");

        return program.post("Game.advance", Map.of("ticks", tick - current));
    }

    /**
     * Clicks the centre of the drop button of a waiting dialog.
     */
    private static void clickDropButton(@NotNull DevToolsClientScenario program, @NotNull WaitingDialog dialog) {
        Button button = dialog.getDropButton();
        double x = dialog.getX() + button.getX() + button.getWidth() / 2;
        double y = dialog.getY() + button.getY() + button.getHeight() / 2;

        for (String type : List.of("mousePressed", "mouseReleased")) {
            program.call("Input.dispatchMouseEvent", Map.of("type", type, "x", x, "y", y, "button", "left"));
        }
    }

    private static long countFiles(@NotNull Path directory) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.count();
        }
    }


    @Test
    void two_clients_start_a_room_game_wait_for_each_other_chat_and_show_the_outcome(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                            ModException {
        try (GameSceneScenario first = new GameSceneScenario(storage.resolve(HOST_NAME));
             GameSceneScenario second = new GameSceneScenario(storage.resolve(JOINER_NAME))) {
            StartedRooms rooms = startRooms(first, second);
            RoomSession<NetworkAddress> host = rooms.host;
            RoomSession<NetworkAddress> joiner = rooms.joiner;
            Frames frames = new Frames(first, second);
            NetworkGameScene hostScene = first.startNetworkGame(host);
            Game hostGame = hostScene.getSession().getGame();
            String waiting = first.getStandard().getTexts().get(AppText.STATUS_WAITING);

            first.runFrame(GameSceneScenario.TICK_MILLIS);

            Assertions.assertEquals(0, hostGame.getClock().getTick(), "the game waits for the joiner's scene");
            Assertions.assertTrue(hostScene.describeStatus().endsWith(waiting), hostScene.describeStatus());
            Assertions.assertNotNull(hostScene.getScreen().findWaitingDialog(), "a network game shows a waiting dialog");
            Assertions.assertTrue(first.getMessages(hostScene).contains(first.getStandard().describe(hostGame.getSetup())), "the game's description");

            NetworkGameScene joinerScene = second.startNetworkGame(joiner);
            Game joinerGame = joinerScene.getSession().getGame();

            waitUntil(() -> hostGame.getClock().getTick() >= PLAYED_TICKS && joinerGame.getClock().getTick() >= PLAYED_TICKS, frames::run);

            Assertions.assertFalse(hostScene.describeStatus().endsWith(waiting), hostScene.describeStatus());
            Assertions.assertEquals(ControllerKind.HUMAN, findSlot(hostScene).getControllerKind(), "the host plays its member's slot");
            Assertions.assertNotEquals(findSlot(hostScene).getSlotIndex(), findSlot(joinerScene).getSlotIndex(), "each machine plays its own slot");

            second.typeLine("gl hf");
            first.typeLine("/whisper JOINER gg");
            first.typeLine("/whisper nobody gg");
            waitUntil(() -> first.getMessages(hostScene).contains("joiner: gl hf") && second.getMessages(joinerScene).contains("host: gg"),
                      frames::run);

            int joinerColor = findTeamColor(hostScene, findSlot(joinerScene));
            StyledText joinerLine = new StyledText.Builder().append(JOINER_NAME, joinerColor).append(": gl hf").build();

            Assertions.assertTrue(first.getStyledMessages(hostScene).contains(joinerLine), "the writer's name shows in its team colour");
            Assertions.assertTrue(second.getStyledMessages(joinerScene).contains(joinerLine), "the writer sees its own line");
            Assertions.assertTrue(first.getMessages(hostScene).contains("To JOINER: gg"), first.getMessages(hostScene).toString());
            Assertions.assertTrue(first.getMessages(hostScene).contains("No player is named nobody."), first.getMessages(hostScene).toString());

            PlayerSlot winner = findSlot(hostScene);

            decide(hostGame, winner);
            decide(joinerGame, winner);
            waitUntil(() -> first.getScene() instanceof StandardOutcomeScene && second.getScene() instanceof StandardOutcomeScene, frames::run);

            Assertions.assertTrue(hostScene.isLeft() && joinerScene.isLeft(), "the decided game ends the sessions");
            Assertions.assertTrue(host.getNetworkGame().isLeft() && joiner.getNetworkGame().isLeft(), "both machines leave the decided game");
            Assertions.assertEquals(PlayerOutcome.VICTORY, ((StandardOutcomeScene) first.getScene()).getOutcome());
            Assertions.assertEquals(PlayerOutcome.DEFEAT, ((StandardOutcomeScene) second.getScene()).getOutcome());
            Assertions.assertEquals(List.of(1L, 1L), List.of(countFiles(first.getReplaysDirectory()), countFiles(second.getReplaysDirectory())),
                                    "each machine stores the replay of the decided game once");
        }
    }

    @Test
    void open_should_close_the_room_when_the_command_card_fails(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario first = new GameSceneScenario(storage.resolve(HOST_NAME));
             GameSceneScenario second = new GameSceneScenario(storage.resolve(JOINER_NAME))) {
            StartedRooms rooms = startRooms(first, second);

            first.getLook().setCommandCardFailing(true);

            Assertions.assertThrows(IllegalStateException.class, () -> first.startNetworkGame(rooms.host));
            Assertions.assertTrue(rooms.host.getNetworkGame().isLeft(), "the failed scene leaves the game and closes the room");
        }
    }

    @Test
    void two_controlled_clients_advance_to_the_same_tick_and_report_desyncs_and_a_departure(@TempDir @NotNull Path storage) throws Exception {
        try (GameSceneScenario first = new GameSceneScenario(storage.resolve(HOST_NAME), CONTROLLED);
             GameSceneScenario second = new GameSceneScenario(storage.resolve(JOINER_NAME), CONTROLLED)) {
            StartedRooms rooms = startRooms(first, second);
            Frames frames = new Frames(first, second);

            first.startNetworkGame(rooms.host);

            NetworkGameScene joinerScene = second.startNetworkGame(rooms.joiner);

            try (DevToolsClientScenario host = connect(first, frames);
                 DevToolsClientScenario joiner = connect(second, frames)) {
                long joinerSlot = findSlot(joinerScene).getSlotIndex();
                Map<String, Object> state = host.call("Game.getState", Map.of());

                Assertions.assertEquals(List.of("held", "network", 0L, 0L),
                                        List.of(state.get("state"), state.get("kind"), state.get("tick"), state.get("desyncCount")));

                Map<String, Object> waiting = host.call("Game.advance", Map.of("ticks", PLAYED_TICKS, "timeLimit", WAIT_MILLIS));

                Assertions.assertEquals("timeLimit", waiting.get("stoppedBy"));
                Assertions.assertTrue((long) waiting.get("tick") < PLAYED_TICKS, waiting.toString());

                advanceTo(host, joiner, PLAYED_TICKS);

                Assertions.assertEquals(host.call("Game.getStateHash", Map.of()), joiner.call("Game.getStateHash", Map.of()));

                host.call("Game.enable", Map.of());
                drawRandomValue(joinerScene.getGame());
                advanceTo(host, joiner, CONTINUED_TICKS);

                Map<String, Object> desync = host.awaitEvent("Game.desynced");
                long desyncCount = (long) host.call("Game.getState", Map.of()).get("desyncCount");

                Assertions.assertEquals(List.of(joinerSlot, 1L), List.of(desync.get("player"), desync.get("count")));
                Assertions.assertFalse(String.valueOf(desync.get("message")).isEmpty());
                Assertions.assertTrue((long) desync.get("tick") > PLAYED_TICKS && (long) desync.get("tick") <= CONTINUED_TICKS, desync.toString());
                Assertions.assertTrue(desyncCount > 1L);
                Assertions.assertEquals(desyncCount - 1L, host.countEvents("Game.desynced"), "every desync is reported");

                joinerScene.leave();

                Assertions.assertEquals("ticks", host.call("Game.advance", Map.of("ticks", PLAYED_TICKS)).get("stoppedBy"));

                Map<String, Object> departure = host.awaitEvent("Game.departed");

                Assertions.assertEquals(List.of(joinerSlot, "left", 1L),
                                        List.of(departure.get("player"), departure.get("kind"), departure.get("reason")));
                Assertions.assertEquals(0, host.countEvents("Game.departed"));
                Assertions.assertEquals("held", host.call("Game.getState", Map.of()).get("state"));
            }
        }
    }

    @Test
    void a_program_drops_a_participant_with_the_waiting_dialog_during_an_advance(@TempDir @NotNull Path storage) throws Exception {
        try (GameSceneScenario first = new GameSceneScenario(storage.resolve(HOST_NAME), CONTROLLED);
             GameSceneScenario second = new GameSceneScenario(storage.resolve(JOINER_NAME), CONTROLLED)) {
            first.setWaitingTimes(SHORT_WAITING_TIMES);
            second.setWaitingTimes(SHORT_WAITING_TIMES);

            StartedRooms rooms = startRooms(first, second);
            Frames frames = new Frames(first, second);
            NetworkGameScene hostScene = first.startNetworkGame(rooms.host);
            WaitingDialog dialog = Objects.requireNonNull(hostScene.getScreen().findWaitingDialog());

            second.startNetworkGame(rooms.joiner);

            try (DevToolsClientScenario host = connect(first, frames)) {
                host.call("Game.enable", Map.of());

                long advance = host.post("Game.advance", Map.of("ticks", PLAYED_TICKS));

                waitUntil(() -> first.getClient().getLayers().contains(dialog) && dialog.getDropButton().isEnabled(), frames::run);

                long waitingTick = hostScene.getGame().getClock().getTick();

                Assertions.assertTrue(waitingTick < PLAYED_TICKS);
                Assertions.assertEquals(waitingTick, host.call("Page.captureScreenshot", Map.of()).get("tick"));
                Assertions.assertFalse(host.isAnswered(advance), "the advance continues");

                clickDropButton(host, dialog);

                Assertions.assertEquals("ticks", DevToolsClientScenario.asObject(host.awaitAnswer(advance).get("result")).get("stoppedBy"));
                Assertions.assertEquals("dropped", host.awaitEvent("Game.departed").get("kind"));
                Assertions.assertFalse(first.getClient().getLayers().contains(dialog));
            }
        }
    }

    @Test
    void a_client_without_a_control_waits_for_a_held_one(@TempDir @NotNull Path storage) throws Exception {
        try (GameSceneScenario first = new GameSceneScenario(storage.resolve(HOST_NAME), CONTROLLED);
             GameSceneScenario second = new GameSceneScenario(storage.resolve(JOINER_NAME))) {
            StartedRooms rooms = startRooms(first, second);
            Frames frames = new Frames(first, second);
            Game hostGame = first.startNetworkGame(rooms.host).getGame();
            Game joinerGame = second.startNetworkGame(rooms.joiner).getGame();

            try (DevToolsClientScenario host = connect(first, frames)) {
                Assertions.assertEquals((long) PLAYED_TICKS, host.call("Game.advance", Map.of("ticks", PLAYED_TICKS)).get("tick"));

                for (int frame = 0; frame < CONTINUED_TICKS; frame++) {
                    frames.run();
                }

                Assertions.assertEquals(PLAYED_TICKS, hostGame.getClock().getTick());
                Assertions.assertTrue(joinerGame.getClock().getTick() < CONTINUED_TICKS, "the joiner waits for the host");

                host.call("Game.resume", Map.of());
                waitUntil(() -> hostGame.getClock().getTick() >= CONTINUED_TICKS && joinerGame.getClock().getTick() >= CONTINUED_TICKS, frames::run);
            }
        }
    }

    @Test
    void a_network_failure_ends_a_controlled_game_with_an_error(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario first = new GameSceneScenario(storage.resolve(HOST_NAME), CONTROLLED);
             GameSceneScenario second = new GameSceneScenario(storage.resolve(JOINER_NAME))) {
            StartedRooms rooms = startRooms(first, second);
            ClientControl control = Objects.requireNonNull(first.getClient().findControl());

            first.addMenu();
            first.startNetworkGame(rooms.host);

            Assertions.assertEquals(SimulationControl.State.HELD, control.getSimulationControl().getState());

            rooms.hostEndpoint.close();
            first.runFrame(GameSceneScenario.TICK_MILLIS);

            SimulationEnd end = Objects.requireNonNull(first.getClient().getStage().findEnd());

            Assertions.assertEquals(SimulationEnd.ERROR_REASON, end.getReason());
            Assertions.assertFalse(end.getMessage().isEmpty());
            Assertions.assertTrue(rooms.host.getNetworkGame().isLeft());
        }
    }
}
