package org.fogofwarlabs.sc4j.demo.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.demo.order.DemoOrders;
import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.definition.FactionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.StartLocation;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomSlot;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.lobby.SlotState;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates the demo's games from the demo's game definition: the setups of the menu's game kinds and new games of a setup in their start
 * state with the demo's command types (the {@link GameSource} of a network game).
 * <p>
 * A game starts in the start state of {@link DemoRules}, then the engine default populator puts the map into it: its gold mines for the neutral slot,
 * then the town hall and the start workers of each player's faction at the player's start location.
 */
public final class DemoGames implements GameSource {
    /**
     * The slot index of the first player, at the first start location.
     */
    public static final int FIRST_SLOT = 0;
    /**
     * The slot index of the second player, at the second start location.
     */
    public static final int SECOND_SLOT = 1;

    private final @NotNull GameDefinition definition;
    private final @NotNull DemoContent content;
    private final @NotNull DemoMaps maps;

    /**
     * Creates a {@link DemoGames} instance.
     *
     * @param definition the game definition of the demo, built from {@link DemoRules}
     * @param content    the demo's content
     * @param maps       the demo's maps
     */
    public DemoGames(@NotNull GameDefinition definition, @NotNull DemoContent content, @NotNull DemoMaps maps) {
        this.definition = definition;
        this.content    = content;
        this.maps       = maps;
    }

    /**
     * @return the game definition of the demo
     */
    public @NotNull GameDefinition getDefinition() {
        return this.definition;
    }

    /**
     * @return the demo's content
     */
    public @NotNull DemoContent getContent() {
        return this.content;
    }

    /**
     * @return the demo's maps
     */
    public @NotNull DemoMaps getMaps() {
        return this.maps;
    }

    /**
     * @return the demo's command types by id
     */
    @Override
    public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
        return this.content.getOrders().getCommands();
    }

    /**
     * Creates the setup of a game of two computer players on a two-player map: Dawnhold in the first player slot, Cindermaw in the second,
     * and the map's neutral slot.
     *
     * @param map  the map reference, one of {@link DemoMaps#getReferences()}
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     * @throws IllegalArgumentException if the demo has no such map
     */
    public @NotNull GameSetup createComputerSetup(@NotNull MapReference map, long seed) {
        GameSetup.Builder builder = new GameSetup.Builder(map)
                .addPlayer(new PlayerSlot(FIRST_SLOT, ControllerKind.COMPUTER, FIRST_SLOT, FIRST_SLOT, this.content.getDawnhold()))
                .addPlayer(new PlayerSlot(SECOND_SLOT, ControllerKind.COMPUTER, SECOND_SLOT, SECOND_SLOT, this.content.getCindermaw()));

        return this.addNeutralSlots(builder, map).setSeed(seed).build();
    }

    /**
     * Creates the setup of a game of the local player against a computer player on a two-player map: the local player in the first player
     * slot, the computer player in the second, and the map's neutral slot.
     *
     * @param map             the map reference, one of {@link DemoMaps#getReferences()}
     * @param faction         the local player's faction
     * @param opponentFaction the computer player's faction
     * @param seed            the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     * @throws IllegalArgumentException if the demo has no such map
     */
    public @NotNull GameSetup createPersonSetup(@NotNull MapReference map, @NotNull Faction faction, @NotNull Faction opponentFaction, long seed) {
        GameSetup.Builder builder = new GameSetup.Builder(map)
                .addPlayer(new PlayerSlot(FIRST_SLOT, ControllerKind.HUMAN, FIRST_SLOT, FIRST_SLOT, faction))
                .addPlayer(new PlayerSlot(SECOND_SLOT, ControllerKind.COMPUTER, SECOND_SLOT, SECOND_SLOT, opponentFaction));

        return this.addNeutralSlots(builder, map).setSeed(seed).build();
    }

    /**
     * Creates the setup of a network game on a two-player map from its room: the room slot a member plays is a player of the given
     * controller kind with the faction it chose (Dawnhold in the first player slot and Cindermaw in the second if it chose none), a room slot
     * no member plays is a computer player of its slot's faction, and the map's neutral slot. The members' player slots are
     * {@link ControllerKind#HUMAN} for human players, or {@link ControllerKind#COMPUTER} for computer players every machine runs.
     *
     * @param room       the room, on one of {@link DemoMaps#getReferences()}, with the first and the second room slot
     * @param memberKind the controller kind of the members' player slots
     * @param seed       the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     * @throws IllegalArgumentException if the demo has no such map, or the room lacks the first or the second room slot
     */
    public @NotNull GameSetup createNetworkSetup(@NotNull RoomState room, @NotNull ControllerKind memberKind, long seed) {
        MapReference map = room.getMap();
        GameSetup.Builder builder = new GameSetup.Builder(map);
        Faction[] defaultFactions = {this.content.getDawnhold(), this.content.getCindermaw()};

        for (int index = FIRST_SLOT; index <= SECOND_SLOT; index++) {
            RoomSlot slot = room.findSlot(index);

            if (slot == null) {
                throw Exceptions.newIllegalArgumentException("The room has no slot {0} of a two-player game.", index);
            }

            Faction faction = slot.getFaction() != null ? slot.getFaction() : defaultFactions[index];
            ControllerKind kind = slot.getState() == SlotState.HUMAN ? memberKind : ControllerKind.COMPUTER;

            builder.addPlayer(new PlayerSlot(index, kind, slot.getTeam(), slot.getColorIndex(), faction));
        }

        return this.addNeutralSlots(builder, map).setOptions(room.getOptions()).setSeed(seed).build();
    }

    /**
     * Adds a neutral player for every neutral slot of a map, with the slot index as its team and colour.
     */
    private @NotNull GameSetup.Builder addNeutralSlots(@NotNull GameSetup.Builder builder, @NotNull MapReference map) {
        for (int slotIndex : this.maps.require(map).getNeutralSlots()) {
            builder.addPlayer(new PlayerSlot(slotIndex, ControllerKind.NEUTRAL, slotIndex, slotIndex, null));
        }

        return builder;
    }

    /**
     * Creates the order of a player to send its first worker, in pool order, to the first start location of the map that is not the
     * player's. The move order replaces the worker's orders.
     *
     * @param game   the game, whose map is one of the demo's maps
     * @param player the player
     * @return the created {@link IssueOrderCommand} instance, or {@code null} if the player has no faction, no worker type or no worker, or the map no other start location
     * @throws IllegalArgumentException if the demo has no map of the game's setup
     */
    public @Nullable IssueOrderCommand createScoutOrder(@NotNull Game game, @NotNull Player player) {
        Faction faction = null;

        for (PlayerSlot slot : game.getSetup().getPlayers()) {
            if (slot.getSlotIndex() == player.getIndex()) {
                faction = slot.getFaction();
            }
        }

        TypeDefinition<Faction> definition = faction == null ? null : this.definition.getContentDefinition().getDefinition(faction);
        UnitType worker = definition == null ? null : definition.get(FactionProperties.WORKER);
        StartLocation target = null;

        for (StartLocation location : this.maps.require(game.getSetup()).getStartLocations()) {
            if (target == null && location.getSlotIndex() != player.getIndex()) {
                target = location;
            }
        }

        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null && worker != null && target != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() == player && unit.getType() == worker) {
                DemoOrders orders = this.content.getOrders();

                return orders.getOrderCommand().create(game, unit, orders.getMove(), OrderTarget.ofPoint(target.getX(), target.getY()), false);
            }
        }

        return null;
    }

    /**
     * Creates a game of a setup in its start state, ready for its first tick.
     *
     * @param setup the setup, whose map is one of the demo's maps
     * @return the created {@link Game} instance
     * @throws IllegalArgumentException if the demo has no map of the setup's name and digest
     */
    @Override
    public @NotNull Game createGame(@NotNull GameSetup setup) {
        return Game.create(this.definition, setup);
    }
}
