package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.mod.room.ModRoomRules;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomGames;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Creates a mod's games for the parts of the engine that run games without the mod's own code, such as the default headless tasks
 * ({@link org.fogofwarlabs.sc4j.engine.mod.task}): the maps the mod offers, a setup of a game of computer players on one of them, a game of
 * a setup in its start state with its command types ({@link GameSource}, which a network game takes as it is), and what a network room needs
 * (the wire form of a setup, the maps of a lobby: {@link RoomGames}; the room rules at a room's host: {@link #createRoomRules}). How a game
 * ends is the game's own outcome ({@link Game#getOutcome()}). The games also serve the playback of replays ({@link ModPlaybackGames}). A mod
 * registers a {@link Factory} ({@link ModRegistration#registerGames}); the mod host creates the games once the game definition is built.
 */
public interface ModGames extends ModPlaybackGames, RoomGames {
    /**
     * Creates the games of a mod from its built game definition.
     */
    @FunctionalInterface
    interface Factory extends ModPlaybackGames.Factory {
        /**
         * Creates the games of the mod.
         *
         * @param definition the definition the mod registered for its games
         * @return the created {@link ModGames} instance
         */
        @Override
        @NotNull ModGames create(@NotNull GameDefinition definition);
    }

    /**
     * @return the maps the mod offers, in the order it lists them; the first is the default map
     */
    @NotNull List<@NotNull MapReference> getMaps();

    /**
     * @return the maps of this machine as a network lobby offers, sends and keeps them
     */
    @Override
    @NotNull LobbyMaps getLobbyMaps();

    /**
     * @return the codec of the wire form of a game setup
     */
    @Override
    @NotNull GameSetupCodec getSetupCodec();

    /**
     * Creates a game of a setup in its start state, ready for its first tick.
     *
     * @param setup the setup, whose map is one of the mod's
     * @return the created {@link Game} instance
     * @throws IllegalArgumentException if the mod has no map of the setup
     */
    @Override
    @NotNull Game createGame(@NotNull GameSetup setup);

    /**
     * Creates the setup of a game of computer players on a map, every playing slot of the map taken.
     *
     * @param map  the map, one of {@link #getMaps()}
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     * @throws IllegalArgumentException if the mod has no such map
     */
    @NotNull GameSetup createSetup(@NotNull MapReference map, long seed);

    /**
     * Creates the room rules of the mod's network games at a room's host, such as the rooms of the engine's network tasks: by default the
     * engine's {@link ModRoomRules} over these games, whose rooms publish their turn rate as their mod data
     * ({@link NetworkGameSettings#createTurnRateData()}). A mod overrides it for rules of its own, such as a subclass with its own limits.
     *
     * @param settings how this machine runs the network games, which give the turn rates
     * @return the created {@link ModRoomRules} instance, whose members play as human players
     */
    default @NotNull ModRoomRules createRoomRules(@NotNull NetworkGameSettings settings) {
        ModRoomRules rules = new ModRoomRules(this);

        rules.setModData(settings.createTurnRateData());

        return rules;
    }
}
