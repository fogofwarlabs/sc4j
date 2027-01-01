package org.fogofwarlabs.sc4j.engine.mod.task;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.file.*;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.ResourceType;
import org.fogofwarlabs.sc4j.engine.session.ReplayEnd;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.ReplayStart;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Tests that the replay playback task plays the replay of a mod that registers only its playback games through the forward-only player the
 * replay's own format creates over a start of its own (a setup per game, setup ticks, tick listener, an end its inputs decide), with the format
 * created from the run's context.
 */
final class PlayReplayTaskTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "driven", "name": {"en": "Driven"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.DrivenMod"}
                                                    """.formatted(EngineVersion.CURRENT);

    private static final byte @NotNull [] MAGIC = {'D', 'R', 'V', '1'};
    private static final int SETUP_TICKS = 2;
    private static final int PLAYED_TICKS = 5;

    /**
     * A provider without resources.
     */
    private static final class EmptyProvider implements ResourceProvider {
        @Override
        public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException {
            throw ResourceNotFoundException.create(type, key);
        }
    }

    /**
     * Hands over no command, ends its replay after the played ticks and hears every tick, as a game's own replay session does.
     */
    private static final class DrivenSession implements PlaybackInputs, ReplayEnd, TickListener {
        private final @NotNull List<@NotNull String> events;

        private DrivenSession(@NotNull List<@NotNull String> events) {
            this.events = events;
        }

        @Override
        public int getMismatchCount() {
            return 0;
        }

        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
        }

        @Override
        public boolean isReached(@NotNull Game game, boolean pausedTick) {
            return game.getClock().getTick() >= PLAYED_TICKS;
        }

        @Override
        public void onTick(@NotNull Game game, int tick) {
            this.events.add("tick");
        }
    }

    /**
     * Plays its replay with its own session after its setup ticks, on a game of a setup of its own; it has neither a start to restore nor inputs
     * apart from its start.
     */
    private static final class DrivenPlayback implements GamePlayback {
        private final @NotNull List<@NotNull String> events;

        private DrivenPlayback(@NotNull List<@NotNull String> events) {
            this.events = events;
        }

        @Override
        public @NotNull GameSetup getSetup() {
            return new GameSetup.Builder(new MapReference("driven", 0L, new byte[0]))
                    .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.NONE, 0, null))
                    .build();
        }

        @Override
        public int getEndTick() {
            return ReplayEnd.UNKNOWN_TICK;
        }


        @Override
        public @NotNull GameSetup createSetup() {
            this.events.add("game");

            return this.getSetup();
        }

        @Override
        public @NotNull ReplayStart createStart(@NotNull GameFactory games) {
            Game game = games.createGame(this.createSetup());
            DrivenSession session = new DrivenSession(this.events);
            Simulation simulation = new Simulation(game);

            simulation.addTickListener(session);

            for (int tick = 0; tick < SETUP_TICKS; tick++) {
                simulation.setupTick();
                this.events.add("setup");
            }

            return new ReplayStart(simulation, session, session);
        }

        @Override
        public @NotNull ReplayPlayer createPlayer(@NotNull GameFactory games, int snapshotInterval) throws IOException {
            ReplayPlayer player = new ReplayPlayer(() -> this.createStart(games), ReplayPlayer.PauseMode.PAUSED_TICKS, snapshotInterval);

            this.events.add(player.canSeekBack() ? "seeking player" : "forward-only player");

            return player;
        }
    }

    /**
     * Reads every file that starts with its magic as a driven replay; keeps the run's context it was created with.
     */
    private static final class DrivenFormat implements GameFileFormat<GameFileSummary> {
        private final @NotNull GameFileContext context;
        private final @NotNull List<@NotNull String> events;

        private DrivenFormat(@NotNull GameFileContext context, @NotNull List<@NotNull String> events) {
            this.context = context;
            this.events  = events;
        }

        @Override
        public @NotNull String getName() {
            return "driven replay";
        }

        @Override
        public @NotNull String getFileExtension() {
            return "drv";
        }


        @Override
        public boolean matches(byte @NotNull [] contents) {
            return contents.length >= MAGIC.length && Arrays.equals(contents, 0, MAGIC.length, MAGIC, 0, MAGIC.length);
        }

        @Override
        public @NotNull GameFileSummary readSummary(byte @NotNull [] contents) {
            return new GameFileSummary("driven", 0, 1);
        }

        @Override
        public @NotNull GamePlayback readPlayback(byte @NotNull [] contents) {
            return new DrivenPlayback(this.events);
        }
    }

    /**
     * Registers a resource provider, its playback games and its own replay format, and nothing else.
     */
    private static final class DrivenMod implements Mod {
        private final @NotNull List<@NotNull String> events;
        private final @NotNull ResourceProvider provider;

        private DrivenMod(@NotNull List<@NotNull String> events, @NotNull ResourceProvider provider) {
            this.events   = events;
            this.provider = provider;
        }

        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
            registration.registerResourceProvider(this.provider);
            registration.registerPlaybackGames(definition -> setup -> Game.create(definition, setup));
            registration.registerReplayFormat(fileContext -> new DrivenFormat(fileContext, this.events));
        }

        @Override
        public void close() {
        }
    }

    @Test
    void a_mod_with_playback_games_only_plays_its_replay_through_the_player_of_its_format(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                                                                   ModException,
                                                                                                                                   IOException,
                                                                                                                                   SettingValuesException {
        List<String> events = new ArrayList<>();
        ResourceProvider provider = new EmptyProvider();
        Path file = directory.resolve("game.drv");

        Files.write(file, MAGIC);

        try (ModHost host = TestModHost.open(ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)), new DrivenMod(events, provider),
                                             directory)) {
            ModRun run = host.getRun();
            DrivenFormat format = Assertions.assertInstanceOf(DrivenFormat.class, run.getReplays().getFormats().getFirst());

            Assertions.assertSame(run.getIdentity(), format.context.getIdentity());
            Assertions.assertSame(run.getGameDefinition(), format.context.getGameDefinition());
            Assertions.assertSame(provider, format.context.findResourceProvider());
            Assertions.assertNull(run.findGames());
            Assertions.assertNotNull(run.findPlaybackGames());
            Assertions.assertEquals(List.of(PlayReplayTask.NAME), host.getTaskNames(), "playback games give the playback task only");

            host.launch(new LaunchRequest.Builder().setTask(PlayReplayTask.NAME).setReplay(new ReplayRequest(LocalFile.of(file), format)).build());
        }

        Assertions.assertEquals(List.of("game", "setup", "setup", "forward-only player"), events.subList(0, SETUP_TICKS + 2),
                                "the task plays the replay forward only");
        Assertions.assertEquals(PLAYED_TICKS, Collections.frequency(events, "tick"), "the inputs decide the end");
        Assertions.assertEquals(2 + SETUP_TICKS + PLAYED_TICKS, events.size());
    }
}
