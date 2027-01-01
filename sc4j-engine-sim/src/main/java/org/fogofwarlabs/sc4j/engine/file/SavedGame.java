package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameFactory;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds one saved game read by its format ({@link GameFileFormat#readSave}): the setup of the game and its state when it was saved. A game
 * created from {@link #getSetup()} takes the saved state with {@link #restore}; {@link #createGame} does both.
 */
public interface SavedGame {
    /**
     * @return the setup the game was created from
     */
    @NotNull GameSetup getSetup();


    /**
     * Restores the saved state into a game created from {@link #getSetup()}, replacing its state.
     *
     * @param game the game
     * @throws IOException if the saved state does not fit the game or does not reach the saved state hash
     */
    void restore(@NotNull Game game) throws IOException;

    /**
     * Creates the game of the saved game: a game of {@link #getSetup()} with the saved state ({@link #restore}), ready for its next tick. The caller
     * closes the game ({@link Game#close()}); a failed restore closes it.
     *
     * @param games creates the game from its setup
     * @return the created {@link Game} instance
     * @throws IllegalArgumentException if the factory cannot create a game of the saved setup, for example because it has no map of it
     * @throws IOException              if the saved state does not fit the game
     */
    default @NotNull Game createGame(@NotNull GameFactory games) throws IOException {
        Game game = games.createGame(this.getSetup());

        try {
            this.restore(game);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                game.close();
            } catch (RuntimeException closeFailure) {
                failure.addSuppressed(closeFailure);
            }

            throw failure;
        }

        return game;
    }
}
