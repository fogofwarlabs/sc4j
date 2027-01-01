package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the default playback of a replay format that supplies only its setup, end tick and inputs, and when it closes its games.
 */
final class GamePlaybackTest {
    private static final int END_TICK = 9;
    private static final int FORWARD_TICK = 7;
    private static final int BACK_TICK = 3;
    private static final int SNAPSHOT_INTERVAL = 1;

    private static final @NotNull SystemKey<TotalSystem> KEY = SystemKey.of("total", TotalSystem.class);

    /**
     * Adds up the commands of its game and counts its closes; a state hash contributor without snapshot support.
     */
    private static final class TotalSystem implements GameSystem, StateHashContributor, AutoCloseable {
        private int total;
        private int closeCount;

        private TotalSystem() {
            this.total      = 0;
            this.closeCount = 0;
        }

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mix(this.total);
        }

        @Override
        public void close() {
            this.closeCount++;
        }
    }

    /**
     * Adds its value to the total of the game.
     */
    private static final class AddType implements CommandType<Integer> {
        @Override
        public int getId() {
            return 0;
        }

        @Override
        public @NotNull Integer read(@NotNull CommandInput input) throws IOException {
            return input.readInt();
        }

        @Override
        public void write(@NotNull Integer command, @NotNull CommandOutput output) {
            output.writeInt(command);
        }

        @Override
        public void execute(@NotNull Game game, @NotNull Player player, @NotNull Integer command) {
            game.getSystem(KEY).total += command;
        }
    }

    /**
     * Adds the tick plus one at every tick.
     */
    private static final class AddingInputs implements PlaybackInputs {
        private final @NotNull AddType type;

        private AddingInputs() {
            this.type = new AddType();
        }

        @Override
        public int getMismatchCount() {
            return 0;
        }

        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            sink.submit(game.getPlayer(0), this.type, tick + 1);
        }
    }

    /**
     * Supplies its setup, end tick and inputs only, with a new setup for every game.
     */
    private static class AddingPlayback implements GamePlayback {
        private final @NotNull List<@NotNull GameSetup> createdSetups;

        private AddingPlayback() {
            this.createdSetups = new ArrayList<>();
        }

        @Override
        public @NotNull GameSetup getSetup() {
            return new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                    .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                    .build();
        }

        @Override
        public int getEndTick() {
            return END_TICK;
        }


        @Override
        public @NotNull GameSetup createSetup() {
            GameSetup setup = this.getSetup();

            this.createdSetups.add(setup);

            return setup;
        }

        @Override
        public @NotNull PlaybackInputs createInputs() {
            return new AddingInputs();
        }
    }

    /**
     * Records the restarts and the seek progress a player reports.
     */
    private static final class SeekRecorder implements ReplayPlayer.Listener {
        private final @NotNull List<@NotNull Game> previousGames;
        private final @NotNull List<@NotNull String> progress;

        private SeekRecorder() {
            this.previousGames = new ArrayList<>();
            this.progress      = new ArrayList<>();
        }

        @Override
        public void onRestarted(@NotNull ReplayPlayer player, @NotNull Game previousGame) {
            this.previousGames.add(previousGame);
        }

        @Override
        public void onSeekProgress(@NotNull ReplayPlayer player, int firstTick, int targetTick) {
            this.progress.add(firstTick + ">" + player.getTick() + "/" + targetTick);
        }
    }

    private static @NotNull GameFactory createGames() {
        GameDefinition definition = new GameDefinition.Builder().useSystem(KEY, context -> new TotalSystem()).build();

        return setup -> Game.create(definition, setup);
    }


    @Test
    void one_playback_plays_several_games_each_from_a_setup_of_its_own() throws IOException {
        AddingPlayback playback = new AddingPlayback();
        GameFactory games = createGames();
        ReplayPlayer first = playback.createPlayer(games, SNAPSHOT_INTERVAL);
        ReplayPlayer second = playback.createPlayer(games, SNAPSHOT_INTERVAL);
        Game firstGame = first.getSimulation().getGame();
        Game secondGame = second.getSimulation().getGame();

        Assertions.assertNotSame(firstGame, secondGame);
        Assertions.assertEquals(2, playback.createdSetups.size());
        Assertions.assertSame(playback.createdSetups.get(0), firstGame.getSetup());
        Assertions.assertSame(playback.createdSetups.get(1), secondGame.getSetup());

        while (first.runTick()) {
            second.runTick();

            Assertions.assertEquals(firstGame.computeStateHash(), secondGame.computeStateHash());
        }

        Assertions.assertTrue(second.isFinished());
        Assertions.assertEquals(END_TICK * (END_TICK + 1) / 2, firstGame.getSystem(KEY).total);
    }

    @Test
    void a_game_that_cannot_snapshot_seeks_back_by_a_restart_on_a_new_game() throws IOException {
        AddingPlayback playback = new AddingPlayback();
        GameFactory games = createGames();
        ReplayPlayer player = playback.createPlayer(games, SNAPSHOT_INTERVAL);
        ReplayPlayer straight = playback.createPlayer(games, SNAPSHOT_INTERVAL);
        SeekRecorder recorder = new SeekRecorder();
        Game firstGame = player.getSimulation().getGame();

        player.addListener(recorder);

        Assertions.assertFalse(firstGame.canSnapshot());
        Assertions.assertNull(player.findTimeline());
        Assertions.assertTrue(player.canSeekBack(), "the player restarts the game through the playback");

        player.seek(FORWARD_TICK);

        Assertions.assertTrue(recorder.previousGames.isEmpty(), "a seek forward runs on");
        Assertions.assertEquals(FORWARD_TICK, recorder.progress.size());

        recorder.progress.clear();

        player.seek(BACK_TICK);

        Game restartedGame = player.getSimulation().getGame();

        Assertions.assertEquals(List.of(firstGame), recorder.previousGames);
        Assertions.assertNotSame(firstGame, restartedGame);
        Assertions.assertEquals(1, firstGame.getSystem(KEY).closeCount, "the player closes the game it leaves");
        Assertions.assertEquals(0, restartedGame.getSystem(KEY).closeCount);
        Assertions.assertEquals(List.of("0>1/3", "0>2/3", "0>3/3"), recorder.progress, "the restarted game runs from the replay's start");
        Assertions.assertEquals(BACK_TICK, player.getTick());
        Assertions.assertEquals(BACK_TICK * (BACK_TICK + 1) / 2, restartedGame.getSystem(KEY).total);
        Assertions.assertEquals(3, playback.createdSetups.size(), "the restart creates its game from a new setup");

        straight.seek(BACK_TICK);

        Assertions.assertEquals(straight.getSimulation().getGame().computeStateHash(), restartedGame.computeStateHash());

        player.seek(END_TICK);
        straight.seek(END_TICK);

        Assertions.assertTrue(player.isFinished());
        Assertions.assertEquals(0, restartedGame.getSystem(KEY).closeCount);

        player.close();

        Assertions.assertEquals(1, restartedGame.getSystem(KEY).closeCount);
        Assertions.assertEquals(straight.getSimulation().getGame().computeStateHash(), restartedGame.computeStateHash());
    }

    @Test
    void a_game_whose_start_or_state_cannot_be_restored_should_be_closed() {
        List<Game> created = new ArrayList<>();
        GameFactory games = setup -> {
            Game game = createGames().createGame(setup);

            created.add(game);

            return game;
        };
        GamePlayback playback = new AddingPlayback() {
            @Override
            public void restoreStart(@NotNull Game game) throws IOException {
                throw new IOException("The start does not fit.");
            }
        };
        SavedGame saved = new SavedGame() {
            @Override
            public @NotNull GameSetup getSetup() {
                return playback.getSetup();
            }

            @Override
            public void restore(@NotNull Game game) throws IOException {
                throw new IOException("The state does not fit.");
            }
        };

        Assertions.assertThrows(IOException.class, () -> playback.createStart(games));
        Assertions.assertThrows(IOException.class, () -> saved.createGame(games));
        Assertions.assertEquals(List.of(1, 1), created.stream().map(game -> game.getSystem(KEY).closeCount).toList());
    }

    @Test
    void a_forward_only_player_of_the_playback_restarts_no_game() throws IOException {
        AddingPlayback playback = new AddingPlayback();
        ReplayPlayer player = playback.createPlayer(createGames(), ReplayPlayer.FORWARD_ONLY);

        Assertions.assertFalse(player.canSeekBack());
        Assertions.assertNull(player.findTimeline());

        player.seek(FORWARD_TICK);

        Assertions.assertThrows(UnsupportedOperationException.class, () -> player.seek(BACK_TICK));
        Assertions.assertEquals(FORWARD_TICK, player.getTick());
        Assertions.assertEquals(1, playback.createdSetups.size(), "a forward-only player creates one game");
    }
}
