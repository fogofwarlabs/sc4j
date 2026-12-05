package org.fogofwarlabs.sc4j.demo.game;

import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Gives the engine the demo's games ({@link ModGames}): its maps, a game of two computer players ({@link DemoGames#createComputerSetup}) and a
 * game of a setup in its start state, so that the engine's default headless tasks run the demo.
 */
public final class DemoModGames implements ModGames {
    private final @NotNull DemoGames games;
    private final @NotNull DemoContent content;
    private final @NotNull DemoMaps maps;

    /**
     * Creates a {@link DemoModGames} instance.
     *
     * @param games   the demo's games of its game definition
     * @param content the demo's content
     * @param maps    the demo's maps
     */
    public DemoModGames(@NotNull DemoGames games, @NotNull DemoContent content, @NotNull DemoMaps maps) {
        this.games   = games;
        this.content = content;
        this.maps    = maps;
    }

    /**
     * @return the maps the mod offers, in the order it lists them; the first is the default map
     */
    @Override
    public @NotNull List<@NotNull MapReference> getMaps() {
        return this.maps.getReferences();
    }

    /**
     * @return the maps of this machine as a network lobby offers, sends and keeps them
     */
    @Override
    public @NotNull LobbyMaps getLobbyMaps() {
        return this.maps;
    }

    /**
     * @return the codec of the wire form of a game setup
     */
    @Override
    public @NotNull GameSetupCodec getSetupCodec() {
        return this.content.createSetupCodec();
    }

    /**
     * @return the command types of the mod's games by id
     */
    @Override
    public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
        return this.content.getOrders().getCommands();
    }

    /**
     * Creates the setup of a game of computer players on a map, every playing slot of the map taken.
     *
     * @param map  the map, one of {@link #getMaps()}
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     * @throws IllegalArgumentException if the mod has no such map
     */
    @Override
    public @NotNull GameSetup createSetup(@NotNull MapReference map, long seed) {
        return this.games.createComputerSetup(map, seed);
    }

    /**
     * Creates a game of a setup in its start state, ready for its first tick.
     *
     * @param setup the setup, whose map is one of the mod's
     * @return the created {@link Game} instance
     * @throws IllegalArgumentException if the mod has no map of the setup
     */
    @Override
    public @NotNull Game createGame(@NotNull GameSetup setup) {
        return this.games.createGame(setup);
    }
}
