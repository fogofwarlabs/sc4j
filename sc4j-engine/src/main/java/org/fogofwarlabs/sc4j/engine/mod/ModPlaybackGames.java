package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameFactory;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.jetbrains.annotations.NotNull;

/**
 * Creates a mod's games for the replays the engine plays back without the mod's own code, such as the default headless task
 * {@code play-replay} ({@link org.fogofwarlabs.sc4j.engine.mod.task.PlayReplayTask}): a game of a setup in its start state, which the replay's
 * format then brings to the replay's start; the replay's player creates its games through them
 * ({@link org.fogofwarlabs.sc4j.engine.file.GamePlayback#createPlayer}). A mod whose maps, lobby and network games are its own registers only
 * these ({@link ModRegistration#registerPlaybackGames}); the games of a mod that registers them in full ({@link ModGames}) serve the playback
 * too.
 */
@FunctionalInterface
public interface ModPlaybackGames extends GameFactory {
    /**
     * Creates the playback games of a mod from its built game definition.
     */
    @FunctionalInterface
    interface Factory {
        /**
         * Creates the playback games of the mod.
         *
         * @param definition the definition the mod registered for its games
         * @return the created {@link ModPlaybackGames} instance
         */
        @NotNull ModPlaybackGames create(@NotNull GameDefinition definition);
    }

    /**
     * Creates a game of a setup in its start state, ready for its first tick.
     *
     * @param setup the setup, whose map is one of the mod's
     * @return the created {@link Game} instance
     * @throws IllegalArgumentException if the mod has no map of the setup
     */
    @Override
    @NotNull Game createGame(@NotNull GameSetup setup);
}
