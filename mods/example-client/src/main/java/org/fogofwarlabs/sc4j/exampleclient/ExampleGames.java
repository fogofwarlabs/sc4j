package org.fogofwarlabs.sc4j.exampleclient;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.StartLocation;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Creates the example's games ({@link ModGames}): a game of a computer player in every start slot of the map, all of the one faction, with
 * the map's neutral slot, and new games of a setup in their start state. The client watches these games; the engine's default headless tasks
 * play them as well.
 */
public final class ExampleGames implements ModGames {
    private final @NotNull GameDefinition definition;
    private final @NotNull ExampleMaps maps;

    private final @NotNull CommandRegistry<? extends CommandType<?>> commands;
    private final @NotNull GameSetupCodec setupCodec;
    private final @NotNull Faction faction;

    /**
     * Creates an {@link ExampleGames} instance.
     *
     * @param definition the game definition of the example's games
     * @param maps       the example's maps
     * @param commands   the command types of the games by id
     * @param setupCodec the codec of the wire form of a game setup
     * @param faction    the faction of every player
     */
    public ExampleGames(@NotNull GameDefinition definition, @NotNull ExampleMaps maps, @NotNull CommandRegistry<? extends CommandType<?>> commands,
                        @NotNull GameSetupCodec setupCodec, @NotNull Faction faction) {
        this.definition = definition;
        this.maps       = maps;

        this.commands   = commands;
        this.setupCodec = setupCodec;
        this.faction    = faction;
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
        return this.setupCodec;
    }

    /**
     * @return the command types of the mod's games by id
     */
    @Override
    public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
        return this.commands;
    }


    /**
     * Creates the setup of a game of computer players on a map, every playing slot of the map taken.
     * <p>
     * Each start location gets a computer player of the one faction, without team ({@link Team#NONE}) and its slot index as its colour; each
     * neutral slot of the map a neutral player.
     *
     * @param map  the map, one of {@link #getMaps()}
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     * @throws IllegalArgumentException if the mod has no such map
     */
    @Override
    public @NotNull GameSetup createSetup(@NotNull MapReference map, long seed) {
        GameSetup.Builder builder = new GameSetup.Builder(map);
        MapModel model = this.maps.require(map);

        for (StartLocation location : model.getStartLocations()) {
            int slotIndex = location.getSlotIndex();

            builder.addPlayer(new PlayerSlot(slotIndex, ControllerKind.COMPUTER, Team.NONE, slotIndex, this.faction));
        }

        for (int slotIndex : model.getNeutralSlots()) {
            builder.addPlayer(new PlayerSlot(slotIndex, ControllerKind.NEUTRAL, Team.NONE, slotIndex, null));
        }

        return builder.setSeed(seed).build();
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
        return Game.create(this.definition, setup);
    }
}
