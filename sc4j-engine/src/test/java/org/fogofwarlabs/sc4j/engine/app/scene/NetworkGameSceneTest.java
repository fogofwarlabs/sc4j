package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMapState;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomChange;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Tests the engine default network game scene: two clients in one process start the game of a room over an in-memory network, wait for each
 * other, chat in it and show the outcome of the decided game, and a scene that fails to open closes its room.
 */
final class NetworkGameSceneTest {
    private static final long SEED = 0x5C4A_2026_1218L;
    private static final long WAIT_SECONDS = 60L;
    private static final int PLAYED_TICKS = 20;

    private static final @NotNull String HOST_NAME = "host";
    private static final @NotNull String JOINER_NAME = "joiner";
    private static final @NotNull String NO_PASSWORD = "";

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
            this.time += GameSceneScenario.TICK_MILLISECONDS;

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
        private final @NotNull RoomSession<InetSocketAddress> host;
        private final @NotNull RoomSession<InetSocketAddress> joiner;

        private StartedRooms(@NotNull RoomSession<InetSocketAddress> host, @NotNull RoomSession<InetSocketAddress> joiner) {
            this.host   = host;
            this.joiner = joiner;
        }
    }

    /**
     * Hosts a room on the first client over an in-memory network, joins it from the second client, readies both members and starts the game.
     */
    private static @NotNull StartedRooms startRooms(@NotNull GameSceneScenario first, @NotNull GameSceneScenario second) throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        LanNetwork hostNetwork = new LanNetwork(memory.open());
        RoomSession<InetSocketAddress> host = first.hostRoom(hostNetwork, HOST_NAME);
        RoomSession<InetSocketAddress> joiner = second.joinRoom(new LanNetwork(memory.open()),
                                                                RoomJoin.direct(hostNetwork.getLocalAddress(), NO_PASSWORD), JOINER_NAME);
        Runnable poll = () -> pollRooms(host, joiner);

        waitUntil(() -> {
            RoomMember local = joiner.getLobby().getLocalMember();

            return local != null && local.getMapState() == LobbyMapState.PRESENT;
        }, poll);

        joiner.getLobby().request(RoomChange.ready(true));
        host.getLobby().request(RoomChange.ready(true));
        waitUntil(host::isReadyToStart, poll);
        host.start(SEED);
        waitUntil(() -> joiner.getNetworkGame().isStarted(), poll);

        return new StartedRooms(host, joiner);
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
            if (game.getPlayer(slot.getSlotIndex()) == scene.getSession().getLocalPlayer()) {
                return slot;
            }
        }

        return Assertions.fail("The local player has no slot.");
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
            RoomSession<InetSocketAddress> host = rooms.host;
            RoomSession<InetSocketAddress> joiner = rooms.joiner;
            Frames frames = new Frames(first, second);
            NetworkGameScene hostScene = first.startNetworkGame(host);
            Game hostGame = hostScene.getSession().getGame();
            String waiting = first.getStandard().getTexts().get(AppText.STATUS_WAITING);

            first.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertEquals(0, hostGame.getClock().getTick(), "the game waits for the joiner's scene");
            Assertions.assertTrue(hostScene.describeStatus().endsWith(waiting), hostScene.describeStatus());
            Assertions.assertNotNull(hostScene.getScreen().getWaitingDialog(), "a network game shows a waiting dialog");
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

            Assertions.assertTrue(second.getMessages(joinerScene).contains("joiner: gl hf"), "the writer sees its own line");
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
}
