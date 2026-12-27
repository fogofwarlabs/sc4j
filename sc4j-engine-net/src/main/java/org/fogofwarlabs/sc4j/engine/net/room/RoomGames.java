package org.fogofwarlabs.sc4j.engine.net.room;

import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGameFactory;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives a room the games it plays: the game of a setup with its command types ({@link GameSource}), the wire form of a setup, this machine's
 * maps as a network lobby offers, sends and keeps them, and the factory of a room's network game parts.
 */
public interface RoomGames extends GameSource {
    /**
     * @return the codec of the wire form of a game setup
     */
    @NotNull GameSetupCodec getSetupCodec();

    /**
     * @return the maps of this machine as a network lobby offers, sends and keeps them
     */
    @NotNull LobbyMaps getLobbyMaps();

    /**
     * Creates the factory of the parts of one room's network game ({@link RoomSession}). A mod overrides it to change parts of its network games,
     * for example with a subclass of {@link StandardNetworkGameFactory}.
     *
     * @param <A>      the type of the network's addresses
     * @param settings the settings of the game's links, transport timing and snapshot interval
     * @param clock    the clock of the link conditions
     * @param format   the replay format of the started game's recording, or {@code null} to record none
     * @return the created factory, by default a {@link StandardNetworkGameFactory} of the arguments
     */
    default <A> @NotNull NetworkGameFactory<A> createNetworkGameFactory(@NotNull NetworkGameSettings settings, @NotNull NetworkClock clock,
                                                                        @Nullable GameFileFormat<?> format) {
        return new StandardNetworkGameFactory<>(settings, clock, format);
    }
}
