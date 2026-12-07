package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.*;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Tests the playback modes of a {@link ReplayPlayer} on an engine test game: a game that cannot snapshot plays forward only, or seeks back by a
 * restart on a new game that runs the paused ticks held again, or only the recorded ticks when a seek back drops the held ticks, and a restart moves
 * a pacer that follows the game's clock to the new game, while a game that can snapshot seeks back over its timeline, from before its first held
 * tick when a seek back drops them, unless its player plays forward only, and fails where the restored game misses the snapshot's state hash; the
 * inputs may decide the end of a replay, a viewer pause runs no tick, and a pause with paused ticks runs the inputs' commands and the paused phases
 * through the simulation that ran the game's setup ticks, also after a seek back, a forward-only playback records every tick it runs, a seek to a
 * failed tick or an earlier one ends the failure, an update stops at a tick its host's gate refuses or after a change of the pause between two ticks,
 * a seek presents none of the ticks it runs, nor the setup ticks of a restart, and the player closes the start a restart replaces, its last start
 * when it is closed, and a start it rejects.
 */
final class ReplayPlayerModesTest {
    private static final int END_TICK = 8;
    private static final int SEEK_TICK = 5;
    private static final int LAST_GAME_TIME = 6;
    private static final int PLAYED_TICKS = 2;
    private static final int PAUSED_TICKS = 3;
    private static final int FAILED_TICK = 3;
    private static final int SNAPSHOT_INTERVAL = 1;
    private static final int HELD_COMMAND = -1;

    private static final @NotNull SystemKey<CounterSystem> KEY = SystemKey.of("counter", CounterSystem.class);

    /**
     * Counts the commands and the phase runs of the test game; it contributes to the state hash but writes no snapshot.
     */
    private static class CounterSystem implements GameSystem, StateHashContributor {
        int commands;
        int heldCommands;

        int runningPhases;
        int pausedPhases;
        int setupPhases;

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash) {
            hash.mix(this.commands);
            hash.mix(this.heldCommands);
            hash.mix(this.runningPhases);
            hash.mix(this.pausedPhases);
        }
    }

    /**
     * Counts like {@link CounterSystem} and writes its counts into the state snapshot, so that its game can snapshot.
     */
    private static final class SavedCounterSystem extends CounterSystem implements SnapshotContributor {
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.commands);
            writer.writeInt(this.heldCommands);
            writer.writeInt(this.runningPhases);
            writer.writeInt(this.pausedPhases);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.commands      = reader.readInt();
            this.heldCommands  = reader.readInt();
            this.runningPhases = reader.readInt();
            this.pausedPhases  = reader.readInt();
        }
    }

    /**
     * Counts like {@link CounterSystem} but writes only the commands into the state snapshot, so that a restored game misses the state hash of
     * the snapshot's tick.
     */
    private static final class PartlySavedCounterSystem extends CounterSystem implements SnapshotContributor {
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.commands);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.commands = reader.readInt();
        }
    }

    /**
     * Counts one run of a phase schedule in the counter system.
     */
    private static final class CountingPhase implements TickPhase {
        private final @NotNull PhaseSchedule schedule;

        private CountingPhase(@NotNull PhaseSchedule schedule) {
            this.schedule = schedule;
        }

        @Override
        public @NotNull PhaseSchedule getSchedule() {
            return this.schedule;
        }

        @Override
        public void run(@NotNull Game game) {
            CounterSystem counter = game.getSystem(KEY);

            if (this.schedule == PhaseSchedule.RUNNING) {
                counter.runningPhases++;
            } else if (this.schedule == PhaseSchedule.RUNNING_AND_PAUSED) {
                counter.pausedPhases++;
            } else {
                counter.setupPhases++;
            }
        }
    }

    /**
     * Counts a command: a game time, or {@value #HELD_COMMAND} for a command of a held tick.
     */
    private static final class CountType implements CommandType<Integer> {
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
            CounterSystem counter = game.getSystem(KEY);

            if (command == HELD_COMMAND) {
                counter.heldCommands++;
            } else {
                counter.commands++;
            }
        }
    }

    /**
     * A command stream that follows the game time: one command at each game time up to its last one, and one at every held tick, as a
     * viewer's control that acts while paused.
     */
    private static final class GameTimeInputs implements TickInputs {
        private final @NotNull CountType type;

        private GameTimeInputs() {
            this.type = new CountType();
        }

        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            int gameTime = game.getClock().getGameTime();

            if (game.getClock().isHeld()) {
                sink.submit(game.getPlayer(0), this.type, HELD_COMMAND);
            } else if (gameTime < LAST_GAME_TIME) {
                sink.submit(game.getPlayer(0), this.type, gameTime);
            }
        }

        /**
         * Ends the replay at the stream's last game time; paused ticks run on.
         */
        private boolean isEnded(@NotNull Game game, boolean pausedTick) {
            return !pausedTick && game.getClock().getGameTime() >= LAST_GAME_TIME;
        }
    }

    /**
     * Records the restarts and the seek progress a player reports.
     */
    private static final class SeekLog implements ReplayPlayer.Listener {
        private final @NotNull List<@NotNull String> events;

        private SeekLog() {
            this.events = new ArrayList<>();
        }

        @Override
        public void onRestarted(@NotNull ReplayPlayer player, @NotNull Game previousGame) {
            this.events.add("restart");
        }

        @Override
        public void onSeekProgress(@NotNull ReplayPlayer player, int firstTick, int targetTick) {
            this.events.add(firstTick + ">" + player.getTick());
        }
    }

    /**
     * Records the ticks and the commands a simulation runs.
     */
    private static final class ListRecorder implements TickRecorder {
        private final @NotNull List<@NotNull Integer> ticks;

        private int commands;

        private ListRecorder() {
            this.ticks = new ArrayList<>();

            this.commands = 0;
        }

        @Override
        public void recordTick(int tick, @NotNull LongSupplier tickHash) {
            this.ticks.add(tick);
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.commands++;
        }
    }

    /**
     * Submits one effect of each setup tick and each tick to the simulation's journal; a played effect notes its tick.
     */
    private static final class TickEffectSubmitter implements TickListener {
        private final @NotNull TickEffects effects;
        private final @NotNull List<@NotNull Integer> played;

        private TickEffectSubmitter(@NotNull TickEffects effects, @NotNull List<@NotNull Integer> played) {
            this.effects = effects;
            this.played  = played;
        }

        @Override
        public void onSetupTick(@NotNull Game game) {
            this.submit(TickEffects.SETUP_TICK);
        }

        @Override
        public void onTick(@NotNull Game game, int tick) {
            this.submit(tick);
        }

        private void submit(int tick) {
            this.effects.submit(tick, "tick", tick, () -> this.played.add(tick));
        }
    }

    private static @NotNull Game createGame(boolean snapshots) {
        Supplier<CounterSystem> counter = snapshots ? SavedCounterSystem::new : CounterSystem::new;

        return createGame(counter);
    }

    private static @NotNull Game createGame(@NotNull Supplier<@NotNull CounterSystem> counter) {
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(KEY, context -> counter.get())
                .addTickPhase(new CountingPhase(PhaseSchedule.RUNNING))
                .addTickPhase(new CountingPhase(PhaseSchedule.RUNNING_AND_PAUSED))
                .addTickPhase(new CountingPhase(PhaseSchedule.RUNNING_AND_SETUP))
                .build();
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                .build();

        return Game.create(definition, setup);
    }

    /**
     * Creates the start of a playback over a new test game that ends where its game time inputs end, and notes the created game.
     */
    private static @NotNull ReplayStart createStart(boolean snapshots, @NotNull List<@NotNull Game> createdGames) {
        Game game = createGame(snapshots);
        GameTimeInputs inputs = new GameTimeInputs();

        createdGames.add(game);

        return new ReplayStart(new Simulation(game), inputs, inputs::isEnded);
    }

    /**
     * Creates the start of a playback over a new test game that cannot snapshot, whose close notes the number of the start in a list.
     */
    private static @NotNull ReplayStart createClosingStart(@NotNull List<@NotNull Game> createdGames, @NotNull List<@NotNull String> closes) {
        Game game = createGame(false);
        GameTimeInputs inputs = new GameTimeInputs();
        int number = createdGames.size();

        createdGames.add(game);

        return new ReplayStart(new Simulation(game), inputs, inputs::isEnded, () -> closes.add("close " + number));
    }

    /**
     * Creates the start of a playback over a new test game whose inputs fail at tick {@value #FAILED_TICK}.
     */
    private static @NotNull ReplayStart createFailingStart(boolean snapshots) {
        Game game = createGame(snapshots);
        GameTimeInputs inputs = new GameTimeInputs();
        TickInputs failing = (inputGame, tick, sink) -> {
            if (tick == FAILED_TICK) {
                throw Exceptions.newIllegalStateException("The commands of tick {0} fail.", tick);
            }

            inputs.submitInputs(inputGame, tick, sink);
        };

        return new ReplayStart(new Simulation(game), failing, inputs::isEnded);
    }

    /**
     * Creates the start of a playback over a new test game that cannot snapshot, whose simulation runs one setup tick and submits one effect of
     * each setup tick and each tick.
     */
    private static @NotNull ReplayStart createEffectStart(@NotNull List<@NotNull Integer> played) {
        Game game = createGame(false);
        Simulation simulation = new Simulation(game);
        GameTimeInputs inputs = new GameTimeInputs();

        simulation.addTickListener(new TickEffectSubmitter(simulation.getEffects(), played));
        simulation.setupTick();

        return new ReplayStart(simulation, inputs, inputs::isEnded);
    }

    /**
     * Computes the state hash a new test game reaches after a number of ticks that run without a pause.
     */
    private static long computeUnpausedHash(boolean snapshots, int ticks) throws IOException {
        ReplayPlayer player = new ReplayPlayer(() -> createStart(snapshots, new ArrayList<>()), ReplayPlayer.PauseMode.PAUSED_TICKS,
                                               SNAPSHOT_INTERVAL);

        player.seek(ticks);

        return player.getSimulation().getGame().computeStateHash();
    }


    @Test
    void a_game_that_cannot_snapshot_plays_forward_only() throws IOException {
        Game game = createGame(false);
        ReplayPlayer player = new ReplayPlayer(game, new GameTimeInputs(), END_TICK);

        Assertions.assertFalse(game.canSnapshot());
        Assertions.assertFalse(player.canSeekBack());
        Assertions.assertNull(player.findTimeline());
        Assertions.assertEquals(0, player.getSnapshotInterval());

        player.seek(SEEK_TICK);

        Assertions.assertEquals(SEEK_TICK, player.getTick());
        Assertions.assertEquals(SEEK_TICK, game.getSystem(KEY).commands);
        Assertions.assertThrows(UnsupportedOperationException.class, () -> player.seek(SEEK_TICK - 1), "no seek back");

        while (player.runTick()) {
            Assertions.assertFalse(player.getSimulation().isFailed());
        }

        Assertions.assertTrue(player.isFinished());
        Assertions.assertEquals(END_TICK, player.getTick());
        Assertions.assertEquals(LAST_GAME_TIME, game.getSystem(KEY).commands);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void a_forward_only_playback_records_every_tick_paused_ticks_included(boolean snapshots) throws IOException {
        Game game = createGame(snapshots);
        GameTimeInputs inputs = new GameTimeInputs();
        int snapshotInterval = snapshots ? ReplayPlayer.FORWARD_ONLY : SNAPSHOT_INTERVAL;
        ReplayPlayer player = new ReplayPlayer(new Simulation(game), inputs, inputs::isEnded, ReplayPlayer.PauseMode.PAUSED_TICKS, snapshotInterval);
        CounterSystem counter = game.getSystem(KEY);
        ListRecorder recorder = new ListRecorder();

        player.getSimulation().setRecorder(recorder);

        Assertions.assertEquals(snapshots, game.canSnapshot());
        Assertions.assertFalse(player.canSeekBack());
        Assertions.assertNull(player.findTimeline());
        Assertions.assertEquals(0, player.getSnapshotInterval());
        Assertions.assertTrue(player.runTick());
        Assertions.assertTrue(player.runPausedTick());

        player.seek(SEEK_TICK);

        Assertions.assertThrows(UnsupportedOperationException.class, () -> player.seek(1), "no seek back");

        while (player.runTick()) {
            Assertions.assertFalse(player.getSimulation().isFailed());
        }

        List<Integer> expected = new ArrayList<>();

        for (int tick = 0; tick < player.getTick(); tick++) {
            expected.add(tick);
        }

        Assertions.assertEquals(expected, recorder.ticks, "every tick is recorded once, in order");
        Assertions.assertEquals(counter.commands + counter.heldCommands, recorder.commands, "the recorder hears every command");
        Assertions.assertEquals(1, counter.heldCommands);
    }

    @Test
    void a_player_rejects_a_negative_snapshot_interval() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ReplayPlayer(createGame(true), new GameTimeInputs(), END_TICK, -1));
    }

    @Test
    void a_game_that_cannot_snapshot_seeks_back_by_a_restart_that_runs_the_paused_ticks_held_again() throws IOException {
        List<Game> createdGames = new ArrayList<>();
        ReplayPlayer player = new ReplayPlayer(() -> createStart(false, createdGames), ReplayPlayer.PauseMode.PAUSED_TICKS, SNAPSHOT_INTERVAL);
        SeekLog log = new SeekLog();

        player.addListener(log);
        player.runTick();
        player.runTick();
        player.runPausedTick();
        player.runTick();

        long hash = player.getSimulation().getGame().computeStateHash();

        Assertions.assertTrue(player.canSeekBack());
        Assertions.assertNull(player.findTimeline());

        player.seek(1);
        player.seek(PAUSED_TICKS + 1);

        Game game = player.getSimulation().getGame();
        CounterSystem counter = game.getSystem(KEY);

        Assertions.assertEquals(List.of("restart", "0>1", "1>2", "1>3", "1>4"), log.events);
        Assertions.assertEquals(2, createdGames.size());
        Assertions.assertSame(createdGames.get(1), game);
        Assertions.assertEquals(hash, game.computeStateHash(), "the restarted game takes the course of the first one");
        Assertions.assertEquals(1, counter.heldCommands);

        player.seek(1);

        Assertions.assertTrue(player.runPausedTick());
        Assertions.assertEquals(2, player.getTick());
        Assertions.assertEquals(1, player.getSimulation().getGame().getClock().getGameTime(), "the playback goes on from the seek's tick");

        player.seek(SEEK_TICK);

        Game continued = player.getSimulation().getGame();

        Assertions.assertEquals(1, continued.getSystem(KEY).heldCommands, "the paused tick dropped the later ticks of the first course");
        Assertions.assertEquals(SEEK_TICK - 1, continued.getClock().getGameTime());
    }

    @Test
    void a_restart_moves_the_pacer_that_follows_the_game_clock_to_the_new_game() throws IOException {
        List<Game> createdGames = new ArrayList<>();
        ReplayPlayer player = new ReplayPlayer(() -> createStart(false, createdGames), ReplayPlayer.PauseMode.NO_TICKS, SNAPSHOT_INTERVAL);
        SimulationPacer pacer = player.getPacer();

        pacer.setGameClock(createdGames.getFirst().getClock());
        player.seek(SEEK_TICK);
        player.seek(PLAYED_TICKS);

        Assertions.assertEquals(2, createdGames.size(), "the seek back restarts the playback");
        Assertions.assertSame(createdGames.getLast().getClock(), pacer.getGameClock());
    }

    @Test
    void a_restart_closes_the_start_it_replaces_and_a_closed_player_its_last_start() throws IOException {
        List<Game> createdGames = new ArrayList<>();
        SeekLog log = new SeekLog();
        ReplayPlayer player = new ReplayPlayer(() -> createClosingStart(createdGames, log.events), ReplayPlayer.PauseMode.NO_TICKS,
                                               SNAPSHOT_INTERVAL);

        player.addListener(log);
        player.seek(SEEK_TICK);
        player.seek(PLAYED_TICKS);

        Assertions.assertEquals(2, createdGames.size(), "the seek back restarts the playback");
        Assertions.assertEquals(List.of("restart", "close 0"), log.events.stream().filter(event -> !event.contains(">")).toList(),
                                "the previous start closes once the listeners heard the restart");

        player.close();
        player.close();

        Assertions.assertEquals(List.of("restart", "close 0", "close 1"), log.events.stream().filter(event -> !event.contains(">")).toList(),
                                "the player closes its last start once");
    }

    @Test
    void a_player_closes_a_start_it_rejects() {
        List<String> closes = new ArrayList<>();

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new ReplayPlayer(() -> createClosingStart(new ArrayList<>(), closes), ReplayPlayer.PauseMode.NO_TICKS, -1));
        Assertions.assertEquals(List.of("close 0"), closes);
    }

    @Test
    void a_seek_back_that_drops_the_held_ticks_restarts_on_a_game_that_runs_only_the_recorded_ticks() throws IOException {
        List<Game> createdGames = new ArrayList<>();
        ReplayPlayer player = new ReplayPlayer(() -> createStart(false, createdGames), ReplayPlayer.PauseMode.PAUSED_TICKS, SNAPSHOT_INTERVAL);
        SeekLog log = new SeekLog();

        Assertions.assertEquals(ReplayPlayer.SeekBackMode.REPEAT_HELD_TICKS, player.getSeekBackMode());

        player.addListener(log);
        player.setSeekBackMode(ReplayPlayer.SeekBackMode.DROP_HELD_TICKS);
        player.runTick();
        player.runPausedTick();
        player.runTick();
        player.runTick();
        player.seek(PLAYED_TICKS);

        Game game = player.getSimulation().getGame();
        CounterSystem counter = game.getSystem(KEY);

        Assertions.assertEquals(ReplayPlayer.SeekBackMode.DROP_HELD_TICKS, player.getSeekBackMode());
        Assertions.assertEquals(List.of("restart", "0>1", "0>2"), log.events);
        Assertions.assertSame(createdGames.getLast(), game);
        Assertions.assertEquals(PLAYED_TICKS, game.getClock().getGameTime(), "the restarted game runs no held tick");
        Assertions.assertEquals(0, counter.heldCommands);

        player.seek(SEEK_TICK);

        Assertions.assertEquals(2, createdGames.size());
        Assertions.assertEquals(SEEK_TICK, counter.commands, "the playback goes on with the replay's ticks");
        Assertions.assertEquals(computeUnpausedHash(false, SEEK_TICK), game.computeStateHash());
    }

    @Test
    void a_game_that_can_snapshot_drops_the_held_ticks_on_a_seek_back_from_before_the_first_held_tick() throws IOException {
        List<Game> createdGames = new ArrayList<>();
        ReplayPlayer player = new ReplayPlayer(() -> createStart(true, createdGames), ReplayPlayer.PauseMode.PAUSED_TICKS, SNAPSHOT_INTERVAL);
        Timeline timeline = player.findTimeline();

        Assertions.assertNotNull(timeline);

        player.setSeekBackMode(ReplayPlayer.SeekBackMode.DROP_HELD_TICKS);
        player.runTick();
        player.runPausedTick();
        player.runTick();
        player.runTick();
        player.seek(PAUSED_TICKS);

        Game game = createdGames.getFirst();

        Assertions.assertEquals(1, createdGames.size(), "no restart");
        Assertions.assertEquals(PAUSED_TICKS, timeline.getPresentTick(), "the course from the first held tick on is dropped");
        Assertions.assertEquals(PAUSED_TICKS, game.getClock().getGameTime());
        Assertions.assertEquals(0, game.getSystem(KEY).heldCommands);
        Assertions.assertEquals(computeUnpausedHash(true, PAUSED_TICKS), game.computeStateHash());

        player.seek(1);

        Assertions.assertEquals(1, player.getTick());
        Assertions.assertEquals(PAUSED_TICKS, timeline.getPresentTick(), "a seek back over a course without held ticks keeps the course");
    }

    @Test
    void a_game_that_can_snapshot_seeks_back_over_its_timeline_without_a_restart() throws IOException {
        List<Game> createdGames = new ArrayList<>();
        ReplayPlayer player = new ReplayPlayer(() -> createStart(true, createdGames), ReplayPlayer.PauseMode.NO_TICKS, SNAPSHOT_INTERVAL);
        SeekLog log = new SeekLog();

        player.addListener(log);
        player.seek(SEEK_TICK);
        player.seek(PLAYED_TICKS);

        Timeline timeline = player.findTimeline();

        Assertions.assertNotNull(timeline);
        Assertions.assertEquals(ReplayPlayer.DEFAULT_SNAPSHOT_BYTE_LIMIT, timeline.getSnapshotByteLimit());
        Assertions.assertEquals(1, createdGames.size(), "no restart");
        Assertions.assertEquals(List.of("0>1", "0>2", "0>3", "0>4", "0>5"), log.events, "the seek back restores its snapshot at once");
        Assertions.assertEquals(PLAYED_TICKS, createdGames.getFirst().getSystem(KEY).commands);
    }

    @Test
    void a_seek_back_fails_when_the_restored_game_does_not_reach_the_state_hash_of_its_snapshot() throws IOException {
        ReplayPlayer player = new ReplayPlayer(createGame(PartlySavedCounterSystem::new), new GameTimeInputs(), END_TICK);
        Timeline timeline = player.findTimeline();

        Assertions.assertNotNull(timeline);
        Assertions.assertTrue(timeline.isRestoreChecked(), "a replay player checks the restores of its timeline");

        player.seek(SEEK_TICK);

        Assertions.assertTrue(timeline.hasSnapshotHash(timeline.findSnapshotTick(PLAYED_TICKS)), "the snapshot keeps its state hash");
        Assertions.assertThrows(IOException.class, () -> player.seek(PLAYED_TICKS));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void a_seek_to_a_failed_tick_or_an_earlier_one_ends_the_failure_and_the_same_inputs_fail_again(boolean snapshots) throws IOException {
        ReplayPlayer player = new ReplayPlayer(() -> createFailingStart(snapshots), ReplayPlayer.PauseMode.NO_TICKS, SNAPSHOT_INTERVAL);

        Assertions.assertThrows(IllegalStateException.class, () -> player.seek(SEEK_TICK));
        Assertions.assertTrue(player.getSimulation().isFailed());
        Assertions.assertEquals(FAILED_TICK, player.getTick());

        player.seek(FAILED_TICK);

        Assertions.assertFalse(player.getSimulation().isFailed(), "a seek to the failed tick ends the failure");
        Assertions.assertEquals(FAILED_TICK, player.getTick());
        Assertions.assertEquals(FAILED_TICK, player.getSimulation().getGame().getSystem(KEY).commands);
        Assertions.assertThrows(IllegalStateException.class, player::runTick, "the same inputs fail the same tick again");
        Assertions.assertTrue(player.getSimulation().isFailed());

        player.seek(1);

        Assertions.assertFalse(player.getSimulation().isFailed(), "a seek to an earlier tick ends the failure");
        Assertions.assertEquals(1, player.getSimulation().getGame().getSystem(KEY).commands);
    }

    @Test
    void a_requested_seek_runs_its_ticks_over_the_updates_within_the_budget() throws IOException {
        Game game = createGame(true);
        ReplayPlayer player = new ReplayPlayer(game, new GameTimeInputs(), END_TICK);
        SeekLog log = new SeekLog();

        player.addListener(log);
        player.setPaused(true);
        player.setSeekBudget(0);
        player.requestSeek(PAUSED_TICKS);

        Assertions.assertTrue(player.isSeeking());
        Assertions.assertEquals(PAUSED_TICKS, player.getSeekTarget());
        Assertions.assertEquals(0, player.getTick(), "the updates run the ticks");

        for (int tick = 1; tick <= PAUSED_TICKS; tick++) {
            Assertions.assertEquals(1, player.update(0), "a budget of 0 runs one tick per update, paused or not");
            Assertions.assertEquals(tick, player.getTick());
        }

        Assertions.assertFalse(player.isSeeking(), "the seek ends at its target");
        Assertions.assertEquals(ReplayPlayer.NO_SEEK_TARGET, player.getSeekTarget());
        Assertions.assertEquals(List.of("0>1", "0>2", "0>3"), log.events);
        Assertions.assertEquals(0, player.update(game.getDefinition().getTickRate().getMilliseconds()), "the paused playback runs no tick");

        player.setSeekBudget(Long.MAX_VALUE);
        player.requestSeek(1);

        Assertions.assertEquals(0, player.getTick(), "a seek back restores the snapshot before its target at once");
        Assertions.assertEquals(1, player.update(0));
        Assertions.assertFalse(player.isSeeking());

        player.requestSeek(END_TICK);

        Assertions.assertEquals(END_TICK - 1, player.update(0), "an unlimited budget runs the whole seek in one update");
        Assertions.assertFalse(player.isSeeking());
        Assertions.assertTrue(player.isFinished());
        Assertions.assertThrows(IllegalArgumentException.class, () -> player.setSeekBudget(-1));
    }

    @Test
    void a_requested_seek_back_restarts_at_once_and_a_cancel_keeps_the_reached_tick() throws IOException {
        List<Game> createdGames = new ArrayList<>();
        ReplayPlayer player = new ReplayPlayer(() -> createStart(false, createdGames), ReplayPlayer.PauseMode.NO_TICKS, SNAPSHOT_INTERVAL);
        SeekLog log = new SeekLog();

        player.addListener(log);
        player.seek(SEEK_TICK);
        player.setSeekBudget(0);
        player.requestSeek(PAUSED_TICKS);

        Assertions.assertEquals(List.of("0>1", "0>2", "0>3", "0>4", "0>5", "restart"), log.events, "the restart runs at the request");
        Assertions.assertEquals(2, createdGames.size());
        Assertions.assertEquals(0, player.getTick());
        Assertions.assertEquals(1, player.update(0));

        player.cancelSeek();

        Assertions.assertFalse(player.isSeeking());
        Assertions.assertEquals(1, player.getTick(), "the playback goes on from the tick the seek reached");

        player.seek(SEEK_TICK);

        Assertions.assertEquals(SEEK_TICK, createdGames.getLast().getSystem(KEY).commands);
    }

    @Test
    void a_seek_presents_none_of_its_ticks_and_the_ticks_after_its_target_play_their_effects() throws IOException {
        Game game = createGame(true);
        ReplayPlayer player = new ReplayPlayer(game, new GameTimeInputs(), END_TICK);
        TickEffects effects = player.getSimulation().getEffects();
        List<Integer> played = new ArrayList<>();

        player.getSimulation().addTickListener((tickGame, tick) -> effects.submit(tick, "tick", tick, () -> played.add(tick)));
        player.seek(SEEK_TICK);

        Assertions.assertEquals(0, effects.play(), "the seek presents none of its ticks");
        Assertions.assertTrue(effects.isPresenting(), "the seek switches the journal back");
        Assertions.assertTrue(player.runTick());
        Assertions.assertEquals(1, effects.play());

        player.setSeekBudget(0);
        player.requestSeek(PLAYED_TICKS);

        for (int tick = 0; tick < PLAYED_TICKS; tick++) {
            Assertions.assertEquals(1, player.update(0));
            Assertions.assertEquals(0, effects.play(), "each update of a requested seek presents none of its ticks");
        }

        Assertions.assertFalse(player.isSeeking());
        Assertions.assertTrue(player.runTick());
        Assertions.assertEquals(1, effects.play(), "a tick after the target that runs again plays its effects again");
        Assertions.assertEquals(List.of(SEEK_TICK, PLAYED_TICKS), played);

        effects.setPresenting(false);
        player.seek(END_TICK);

        Assertions.assertFalse(effects.isPresenting(), "the seek keeps the switch of a client that does not present");
    }

    @Test
    void a_seek_back_by_a_restart_presents_neither_the_setup_ticks_of_the_new_game_nor_its_ticks() throws IOException {
        List<Integer> played = new ArrayList<>();
        ReplayPlayer player = new ReplayPlayer(() -> createEffectStart(played), ReplayPlayer.PauseMode.NO_TICKS, SNAPSHOT_INTERVAL);

        Assertions.assertEquals(1, player.getSimulation().getEffects().play(), "the setup tick of the first start plays its effect");

        player.seek(SEEK_TICK);
        player.seek(PLAYED_TICKS);

        TickEffects effects = player.getSimulation().getEffects();

        Assertions.assertEquals(0, effects.play(), "the restart drops the effect of the new game's setup tick");
        Assertions.assertEquals(1, effects.getDroppedCount());
        Assertions.assertTrue(player.runTick());
        Assertions.assertEquals(1, effects.play(), "the ticks after the target play their effects");
        Assertions.assertEquals(List.of(TickEffects.SETUP_TICK, PLAYED_TICKS), played);

        effects.setPresenting(false);
        player.seek(PLAYED_TICKS);

        Assertions.assertNotSame(effects, player.getSimulation().getEffects(), "the seek back restarted the playback");
        Assertions.assertFalse(player.getSimulation().getEffects().isPresenting(), "the restart keeps the switch of a client that does not present");
    }

    @Test
    void update_should_stop_at_the_first_tick_the_gate_refuses() {
        Game game = createGame(true);
        ReplayPlayer player = new ReplayPlayer(game, new GameTimeInputs(), END_TICK);
        int tickMilliseconds = game.getDefinition().getTickRate().getMilliseconds();
        int[] asked = {0};

        Assertions.assertEquals(PLAYED_TICKS, player.update(tickMilliseconds * PAUSED_TICKS, () -> asked[0]++ < PLAYED_TICKS));
        Assertions.assertEquals(PLAYED_TICKS, player.getTick());
        Assertions.assertEquals(PLAYED_TICKS + 1, asked[0], "the gate is asked before each tick");
        Assertions.assertEquals(1, player.update(0), "the pacer keeps the time of the refused tick");
    }

    @Test
    void update_should_stop_the_paused_ticks_when_the_playback_resumes_between_ticks() {
        Game game = createGame(false);
        GameTimeInputs inputs = new GameTimeInputs();
        ReplayPlayer player = new ReplayPlayer(new Simulation(game), inputs, inputs::isEnded, ReplayPlayer.PauseMode.PAUSED_TICKS, SNAPSHOT_INTERVAL);
        int tickMilliseconds = game.getDefinition().getTickRate().getMilliseconds();
        int[] asked = {0};

        player.setPaused(true);

        int ran = player.update(tickMilliseconds * END_TICK, () -> {
            asked[0]++;

            if (asked[0] > PAUSED_TICKS) {
                player.setPaused(false);
            }

            return true;
        });

        Assertions.assertEquals(PAUSED_TICKS, ran, "the update stops when the viewer resumes the playback");
        Assertions.assertEquals(PAUSED_TICKS, game.getSystem(KEY).heldCommands);
        Assertions.assertEquals(0, game.getClock().getGameTime());
        Assertions.assertEquals(1, player.update(0), "the next update runs the ticks of the resumed playback");
        Assertions.assertEquals(1, game.getClock().getGameTime());
    }

    @Test
    void update_should_ask_the_gate_before_each_tick_of_a_requested_seek() throws IOException {
        Game game = createGame(true);
        ReplayPlayer player = new ReplayPlayer(game, new GameTimeInputs(), END_TICK);
        int[] allowed = {PLAYED_TICKS};

        player.setSeekBudget(Long.MAX_VALUE);
        player.requestSeek(SEEK_TICK);

        Assertions.assertEquals(0, player.update(0, () -> false), "a refused tick runs no tick of the seek");
        Assertions.assertTrue(player.isSeeking());
        Assertions.assertEquals(PLAYED_TICKS, player.update(0, () -> allowed[0]-- > 0));
        Assertions.assertEquals(PLAYED_TICKS, player.getTick());
        Assertions.assertEquals(SEEK_TICK - PLAYED_TICKS, player.update(0));
        Assertions.assertFalse(player.isSeeking());
    }

    @Test
    void the_inputs_may_decide_the_end_of_a_replay() throws IOException {
        Game game = createGame(true);
        GameTimeInputs inputs = new GameTimeInputs();
        ReplayPlayer player = new ReplayPlayer(new Simulation(game), inputs, inputs::isEnded, ReplayPlayer.PauseMode.NO_TICKS, SNAPSHOT_INTERVAL);

        Assertions.assertTrue(game.canSnapshot());
        Assertions.assertTrue(player.canSeekBack());
        Assertions.assertEquals(ReplayEnd.UNKNOWN_TICK, player.getEndTick());

        player.seek(Integer.MAX_VALUE);

        Assertions.assertTrue(player.isFinished());
        Assertions.assertEquals(LAST_GAME_TIME, player.getTick(), "a seek stops where the inputs end the replay");
        Assertions.assertFalse(player.runTick());

        player.seek(SEEK_TICK - 1);

        Assertions.assertEquals(SEEK_TICK - 1, game.getSystem(KEY).commands, "a seek back restores the game");
        Assertions.assertThrows(IllegalArgumentException.class, () -> ReplayEnd.atTick(-1));
    }

    @Test
    void a_viewer_pause_runs_no_tick() {
        Game game = createGame(true);
        ReplayPlayer player = new ReplayPlayer(game, new GameTimeInputs(), END_TICK);
        int tickMilliseconds = game.getDefinition().getTickRate().getMilliseconds();

        player.setPaused(true);

        Assertions.assertEquals(ReplayPlayer.PauseMode.NO_TICKS, player.getPauseMode());
        Assertions.assertEquals(0, player.update(tickMilliseconds * PAUSED_TICKS));
        Assertions.assertEquals(0, player.getTick());
    }

    @Test
    void a_pause_with_paused_ticks_runs_the_inputs_and_the_paused_phases() {
        Game game = createGame(false);
        GameTimeInputs inputs = new GameTimeInputs();
        Simulation simulation = new Simulation(game);
        CounterSystem counter = game.getSystem(KEY);
        int tickMilliseconds = game.getDefinition().getTickRate().getMilliseconds();

        simulation.setupTick();

        ReplayPlayer player = new ReplayPlayer(simulation, inputs, inputs::isEnded, ReplayPlayer.PauseMode.PAUSED_TICKS, SNAPSHOT_INTERVAL);

        Assertions.assertEquals(1, counter.setupPhases, "the setup tick ran through the player's simulation");
        Assertions.assertEquals(PLAYED_TICKS, player.update(tickMilliseconds * PLAYED_TICKS));

        player.setPaused(true);

        Assertions.assertEquals(PAUSED_TICKS, player.update(tickMilliseconds * PAUSED_TICKS));
        Assertions.assertEquals(PLAYED_TICKS + PAUSED_TICKS, player.getTick(), "paused ticks count");
        Assertions.assertEquals(PLAYED_TICKS, game.getClock().getGameTime(), "paused ticks do not advance the game");
        Assertions.assertEquals(PAUSED_TICKS, counter.heldCommands, "the inputs act while paused");
        Assertions.assertEquals(PLAYED_TICKS, counter.runningPhases);
        Assertions.assertEquals(PLAYED_TICKS + PAUSED_TICKS, counter.pausedPhases);
        Assertions.assertFalse(game.getClock().isPaused(), "the game's own pause flag stays");

        player.setPaused(false);

        while (player.runTick()) {
            Assertions.assertFalse(game.getClock().isHeld());
        }

        Assertions.assertEquals(LAST_GAME_TIME, game.getClock().getGameTime());
        Assertions.assertTrue(player.runPausedTick(), "the end lets paused ticks run on");
        Assertions.assertEquals(PAUSED_TICKS + 1, counter.heldCommands);
    }

    @Test
    void paused_ticks_after_a_seek_back_go_on_from_there_and_play_again_held() throws IOException {
        Game game = createGame(true);
        GameTimeInputs inputs = new GameTimeInputs();
        ReplayPlayer player = new ReplayPlayer(new Simulation(game), inputs, inputs::isEnded, ReplayPlayer.PauseMode.PAUSED_TICKS, SNAPSHOT_INTERVAL);
        CounterSystem counter = game.getSystem(KEY);
        Timeline timeline = player.findTimeline();

        Assertions.assertNotNull(timeline);

        player.seek(SEEK_TICK);
        player.seek(PLAYED_TICKS);

        Assertions.assertTrue(player.runPausedTick());
        Assertions.assertEquals(PLAYED_TICKS + 1, timeline.getPresentTick(), "the ticks after the seek target are dropped");
        Assertions.assertEquals(PLAYED_TICKS, game.getClock().getGameTime());
        Assertions.assertTrue(player.runTick());

        long hash = game.computeStateHash();

        player.seek(1);
        player.seek(PLAYED_TICKS + 2);

        Assertions.assertEquals(hash, game.computeStateHash(), "the held tick plays again held");
        Assertions.assertEquals(1, counter.heldCommands);
        Assertions.assertEquals(PLAYED_TICKS + 1, counter.commands);
    }
}
