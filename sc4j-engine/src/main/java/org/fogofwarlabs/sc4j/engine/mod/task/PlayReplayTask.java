package org.fogofwarlabs.sc4j.engine.mod.task;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.profile.PacerProfile;
import org.fogofwarlabs.sc4j.engine.profile.Profile;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Plays a replay back headless ({@value #NAME}) and checks that it reproduces its game. The task reads the replay of the run's
 * {@code --replay} by its format ({@link GameFileFormat#readPlayback}) and plays it to its end with the
 * forward-only player the replay creates ({@link GamePlayback#createPlayer} with {@link ReplayPlayer#FORWARD_ONLY}) on a game the mod creates
 * from the replay's setup ({@link ModPlaybackGames#createGame}), keeping the shared state hash after every tick
 * ({@link Simulation#computeSharedTickHash()}). It fails when a state hash checkpoint of the replay differs. Each tick is one frame of a
 * profile of its own ({@link PacerProfile}), which logs a report of each report interval ({@link Profile#DEFAULT_REPORT_INTERVAL}) and one of
 * the whole playback. A mod with games or with playback games only ({@link ModRegistration#registerPlaybackGames}) has it. Its arguments:
 * {@snippet lang = "text":
 * --tick-hashes <file>   writes the shared state hash after every tick, one hexadecimal number per line
 * --outcome <file>       writes the ticks and every player's outcome
 *}
 */
public final class PlayReplayTask implements ModTask {
    /**
     * The name of the task.
     */
    public static final @NotNull String NAME = "play-replay";

    /**
     * The option that names the file of the per-tick state hashes.
     */
    public static final @NotNull String TICK_HASHES_OPTION = "--tick-hashes";
    /**
     * The option that names the file of the game's outcome.
     */
    public static final @NotNull String OUTCOME_OPTION = "--outcome";

    private static final @NotNull Set<@NotNull String> VALUE_OPTIONS = Set.of(TICK_HASHES_OPTION, OUTCOME_OPTION);

    private static @NotNull ReplayPlayer createPlayer(@NotNull ModPlaybackGames games, @NotNull GamePlayback replay,
                                                      @NotNull LocalFile file) throws ModException, IOException {
        try {
            return replay.createPlayer(games, ReplayPlayer.FORWARD_ONLY);
        } catch (IllegalArgumentException exception) {
            throw ModException.create(exception, "The replay {0} is of a map the mod does not have: {1}", file, replay.getSetup().getMap().getName());
        }
    }


    /**
     * Creates a {@link PlayReplayTask} instance.
     */
    public PlayReplayTask() {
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
     * Plays the requested replay to its end and writes the files its arguments name.
     *
     * @param run     the mod's run: context, identity, game definition, games, resources, formats and services
     * @param request what the run is asked to start: the replay to play
     * @throws ModException if the task refuses its arguments or the request, the mod has no playback games or no map of the replay, the replay cannot be read or does not reproduce its game, or a file cannot be written
     */
    @Override
    public void run(@NotNull ModRun run, @NotNull LaunchRequest request) throws ModException {
        ProgramOptions options = run.getContext().getArguments().parseOptions(NAME, VALUE_OPTIONS, Set.of());
        ModPlaybackGames games = run.requirePlaybackGames();
        ReplayRequest replayRequest = request.findReplay();

        if (replayRequest == null) {
            throw ModException.create("The task {0} plays the replay of --replay; none is given.", NAME);
        }

        LocalFile file = replayRequest.getFile();
        List<Long> tickHashes = new ArrayList<>();

        try {
            GamePlayback replay = replayRequest.getFormat().readPlayback(file.readAllBytes());

            if (replay == null) {
                throw ModException.create("The task {0} plays replays of a format that plays games back, not {1}.", NAME,
                                          replayRequest.getFormat().getName());
            }

            try (ReplayPlayer player = createPlayer(games, replay, file)) {
                Simulation simulation = player.getSimulation();
                Profile profile = new Profile(NAME, Profile.DEFAULT_REPORT_INTERVAL);
                PacerProfile ticks = new PacerProfile(profile, null);
                BooleanSupplier playerTick = player::runTick;
                BooleanSupplier measuredTick = () -> ticks.runTick(playerTick);

                profile.startSession();

                while (profile.runFrame(measuredTick)) {
                    tickHashes.add(simulation.computeSharedTickHash());
                }

                profile.endSession();

                TaskOutputUtils.writeTickHashes(options.findSaveFile(TICK_HASHES_OPTION), tickHashes);
                TaskOutputUtils.writeOutcome(options.findSaveFile(OUTCOME_OPTION), simulation.getGame());

                if (player.getMismatchCount() > 0) {
                    throw ModException.create("The replay {0} does not reproduce its game: {1} state hash checkpoints differ.", file,
                                              player.getMismatchCount());
                }

                Game game = simulation.getGame();

                run.getContext().getLogger().info("TASK {0}: {1} ended after {2} ticks: {3}", NAME, file, game.getClock().getTick(),
                                                  TaskOutputUtils.describeOutcome(game));
            }
        } catch (IOException exception) {
            throw ModException.create(exception, "The task {0} failed on {1}: {2}", NAME, file, exception.getMessage());
        }
    }
}
