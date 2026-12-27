package org.fogofwarlabs.sc4j.example.game;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.StartLocation;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.example.content.ExampleContent;
import org.fogofwarlabs.sc4j.example.map.ExampleMaps;
import org.fogofwarlabs.sc4j.example.rules.ExampleRules;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Gives the engine the example's games ({@link ModGames}): its maps, the setups of games of computer players and new games of a setup in their
 * start state with the example's command types. The engine's default headless tasks, network games and default client run them. Its network
 * rooms have the engine's room rules ({@link ModGames#createRoomRules}): one slot of each start location, the factions the members pick, and the
 * room's turn rate as the mod data of its published description.
 * <p>
 * A game starts in the start state of {@link ExampleRules}, then the engine default populator puts the map into it: its ore fields for the
 * neutral slot, then the hall and the start workers of each player's faction at the player's start location.
 */
public final class ExampleGames implements ModGames {
    private final @NotNull GameDefinition definition;
    private final @NotNull ExampleContent content;
    private final @NotNull ExampleMaps maps;

    /**
     * Creates an {@link ExampleGames} instance.
     *
     * @param definition the game definition of the example, built from {@link ExampleRules}
     * @param content    the example's content
     * @param maps       the example's maps
     */
    public ExampleGames(@NotNull GameDefinition definition, @NotNull ExampleContent content, @NotNull ExampleMaps maps) {
        this.definition = definition;
        this.content    = content;
        this.maps       = maps;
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
     * @return the command types of the games by id
     */
    @Override
    public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
        return this.content.getOrders().getCommands();
    }


    /**
     * Creates the setup of a game of computer players on a map, every playing slot of the map taken: the player of a start location's slot
     * plays the faction of the slot index in content order, cycling through the factions, without team ({@link Team#NONE}) and in its own
     * colour; the map's neutral slots follow.
     *
     * @param map  the map, one of {@link #getMaps()}
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     * @throws IllegalArgumentException if the mod has no such map
     */
    @Override
    public @NotNull GameSetup createSetup(@NotNull MapReference map, long seed) {
        MapModel model = this.maps.require(map);
        List<Faction> factions = this.content.getFactions();
        GameSetup.Builder builder = new GameSetup.Builder(map);

        for (StartLocation location : model.getStartLocations()) {
            int slotIndex = location.getSlotIndex();

            builder.addPlayer(new PlayerSlot(slotIndex, ControllerKind.COMPUTER, Team.NONE, slotIndex, factions.get(slotIndex % factions.size())));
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
