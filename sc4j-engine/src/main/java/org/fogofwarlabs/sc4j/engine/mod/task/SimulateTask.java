package org.fogofwarlabs.sc4j.engine.mod.task;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileStart;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Runs a game of computer players headless ({@value #NAME}): the mod's setup of the map and seed ({@link ModGames#createSetup}), ticked until
 * the game is decided or reaches the tick count, with the shared state hash after every tick
 * ({@link Simulation#computeSharedTickHash()}). Its arguments:
 * {@snippet lang = "text":
 * --map <name>           the map (default: the mod's first map)
 * --seed <number>        the seed of the game's random generator (default 1)
 * --ticks <number>       the most ticks to run (default 100000)
 * --tick-hashes <file>   writes the shared state hash after every tick, one hexadecimal number per line
 * --outcome <file>       writes the ticks and every player's outcome
 * --record <file>        records the game's replay in the mod's first replay format, every playing slot a member
 *}
 * Two runs of the same mod, map and seed write the same files on every machine.
 */
public final class SimulateTask implements ModTask {
    /**
     * The name of the task.
     */
    public static final @NotNull String NAME = "simulate";

    /**
     * The option that names the map.
     */
    public static final @NotNull String MAP_OPTION = "--map";
    /**
     * The option that gives the seed.
     */
    public static final @NotNull String SEED_OPTION = "--seed";
    /**
     * The option that gives the most ticks to run.
     */
    public static final @NotNull String TICKS_OPTION = "--ticks";
    /**
     * The option that names the file of the per-tick state hashes.
     */
    public static final @NotNull String TICK_HASHES_OPTION = "--tick-hashes";
    /**
     * The option that names the file of the game's outcome.
     */
    public static final @NotNull String OUTCOME_OPTION = "--outcome";
    /**
     * The option that names the file of the game's replay.
     */
    public static final @NotNull String RECORD_OPTION = "--record";

    /**
     * The seed of a game without {@value #SEED_OPTION}.
     */
    public static final long DEFAULT_SEED = 1L;
    /**
     * The most ticks a game without {@value #TICKS_OPTION} runs.
     */
    public static final int DEFAULT_TICK_LIMIT = 100000;

    /**
     * The ticks between two state hash checkpoints of a recorded replay.
     */
    public static final int CHECKPOINT_INTERVAL = 100;

    /**
     * The name of a recorded member before its slot number.
     */
    private static final @NotNull String MEMBER_NAME = "Player ";
    private static final @NotNull Set<@NotNull String> VALUE_OPTIONS = Set.of(MAP_OPTION, SEED_OPTION, TICKS_OPTION, TICK_HASHES_OPTION,
                                                                              OUTCOME_OPTION, RECORD_OPTION);

    /**
     * Creates the start of the recording: every playing slot is a member named {@code Player} and its slot index plus one, without recording
     * time, so that two runs write the same replay.
     */
    private static @NotNull GameFileStart createFileStart(@NotNull Game game) {
        GameFileStart.Builder start = new GameFileStart.Builder(game);

        for (PlayerSlot slot : GameFileSummary.findPlayingSlots(game.getSetup().getPlayers())) {
            start.addMember(MEMBER_NAME + (slot.getSlotIndex() + 1), game.getPlayer(slot.getSlotIndex()));
        }

        return start.build();
    }

    private static @NotNull GameRecording createRecording(@NotNull ModRun run, @NotNull Game game) throws ModException {
        GameFileFormat<?> format = run.getReplays().findWritingFormat();
        GameRecording recording = format == null ? null : format.createRecording(createFileStart(game), CHECKPOINT_INTERVAL);

        if (recording == null) {
            throw ModException.create("The task {0} records replays in the first replay format of the mod, which records no games: {1}.", NAME,
                                      format == null ? "none" : format.getName());
        }

        return recording;
    }


    /**
     * Creates a {@link SimulateTask} instance.
     */
    public SimulateTask() {
    }

    /**
     * @return the name of the task on the command line, {@value #NAME}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Runs the task until it is done.
     * <p>
     * Runs the game of computer players its arguments describe and writes the files they name.
     *
     * @param run     the mod's run: context, identity, game definition, games, resources, formats and services
     * @param request what the run is asked to start: a replay to play or a game to join
     * @throws ModException if the task refuses its arguments, the mod registered no games or no map of the name, or a file cannot be written
     */
    @Override
    public void run(@NotNull ModRun run, @NotNull LaunchRequest request) throws ModException {
        ProgramOptions options = run.getContext().getArguments().parseOptions(NAME, VALUE_OPTIONS, Set.of());
        ModGames games = run.requireGames();
        MapReference map = TaskOutputUtils.requireMap(NAME, games, options.find(MAP_OPTION));
        long seed = options.readLong(SEED_OPTION, DEFAULT_SEED);
        int tickLimit = options.readInt(TICKS_OPTION, DEFAULT_TICK_LIMIT, 0, Integer.MAX_VALUE);
        LocalFile recordFile = options.findSaveFile(RECORD_OPTION);

        GameSetup setup = games.createSetup(map, seed);

        try (Game game = games.createGame(setup)) {
            Simulation simulation = new Simulation(game);
            GameRecording recording = recordFile == null ? null : createRecording(run, game);
            List<Long> tickHashes = new ArrayList<>();

            simulation.setRecorder(recording);

            while (!game.getOutcome().isGameOver() && simulation.getTick() < tickLimit) {
                simulation.tick();
                tickHashes.add(simulation.computeSharedTickHash());
            }

            try {
                TaskOutputUtils.writeTickHashes(options.findSaveFile(TICK_HASHES_OPTION), tickHashes);
                TaskOutputUtils.writeOutcome(options.findSaveFile(OUTCOME_OPTION), game);

                if (recordFile != null && recording != null) {
                    recordFile.write(recording.write());
                }
            } catch (IOException exception) {
                throw ModException.create(exception, "The task {0} cannot write its files: {1}", NAME, exception.getMessage());
            }

            run.getContext().getLogger().info("TASK {0}: {1} with seed {2} ended after {3} ticks: {4}", NAME, map.getName(), seed,
                                              game.getClock().getTick(), TaskOutputUtils.describeOutcome(game));
        }
    }
}
