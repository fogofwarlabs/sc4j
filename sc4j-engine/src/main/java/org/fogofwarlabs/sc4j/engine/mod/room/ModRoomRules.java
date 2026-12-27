package org.fogofwarlabs.sc4j.engine.mod.room;

import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomSlot;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.lobby.StandardRoomRules;
import org.fogofwarlabs.sc4j.engine.net.room.RoomModData;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the room rules of a mod's games at a room's host: the engine's default checks, the room's slots from the playing slots of the mod's setup
 * of a map ({@link ModGames#createSetup}), and the game setup at the start over that setup
 * ({@link RoomState#createSetup(GameSetup, ControllerKind)}): the members and the computer players of the room's slots with their chosen
 * factions, the mod's faction of a slot without one, and the map's neutral players. The mod data of the room's published description comes
 * from a hook ({@link RoomModData}), none by default. A mod extends it for its own limits.
 */
public class ModRoomRules extends StandardRoomRules {
    /**
     * The seed of the mod's setup that gives a new room its slots and options; they do not depend on it.
     */
    private static final long SLOT_SEED = 0L;

    /**
     * Creates an open room slot of every player slot of a setup a person or a computer plays, with that slot's team and colour and no faction.
     */
    private static @NotNull List<@NotNull RoomSlot> createSlots(@NotNull GameSetup setup) {
        List<RoomSlot> slots = new ArrayList<>();

        for (PlayerSlot player : setup.getPlayers()) {
            if (player.getControllerKind().isPlaying()) {
                slots.add(RoomSlot.open(player.getSlotIndex(), player.getTeam(), player.getColorIndex()));
            }
        }

        return slots;
    }


    private final @NotNull ModGames games;

    private @NotNull ControllerKind memberKind;
    private @NotNull RoomModData modData;

    /**
     * Creates a {@link ModRoomRules} instance whose members play as human players and whose rooms publish no mod data.
     *
     * @param games the mod's games, which make the setups
     */
    public ModRoomRules(@NotNull ModGames games) {
        this.games = games;

        this.memberKind = ControllerKind.HUMAN;
        this.modData    = RoomModData.NONE;
    }

    /**
     * @return the mod's games, which make the setups
     */
    public @NotNull ModGames getGames() {
        return this.games;
    }

    /**
     * @return the controller kind of the members' player slots in the setup
     */
    public @NotNull ControllerKind getMemberKind() {
        return this.memberKind;
    }

    /**
     * Sets the controller kind of the members' player slots in the setup: {@link ControllerKind#HUMAN} for people,
     * {@link ControllerKind#COMPUTER} for computer players every machine runs, such as in a headless task.
     *
     * @param memberKind the controller kind
     */
    public void setMemberKind(@NotNull ControllerKind memberKind) {
        this.memberKind = memberKind;
    }

    /**
     * @return the hook of the mod data of the room's published description
     */
    public @NotNull RoomModData getModData() {
        return this.modData;
    }

    /**
     * Sets the hook of the mod data of the room's published description, for example the room's turn rate.
     *
     * @param modData the hook, {@link RoomModData#NONE} for none
     */
    public void setModData(@NotNull RoomModData modData) {
        this.modData = modData;
    }


    /**
     * Creates a room without members on a map that takes one member per room slot ({@link #createRoom(MapReference, int, SessionRules)}).
     *
     * @param map   the room's map, one of the mod's
     * @param rules the rules of the game's session
     * @return the created {@link RoomState} instance
     * @throws IllegalArgumentException if the mod has no such map, or its setup of the map has no playing slot or more than a room takes
     */
    public @NotNull RoomState createRoom(@NotNull MapReference map, @NotNull SessionRules rules) {
        GameSetup setup = this.games.createSetup(map, SLOT_SEED);
        List<RoomSlot> slots = createSlots(setup);

        return RoomState.create(map, slots, slots.size(), setup.getOptions(), rules);
    }

    /**
     * Creates a room without members on a map: an open room slot of every playing slot of the mod's setup of the map, with that slot's team and
     * colour and no faction, the game options of that setup and the session rules.
     *
     * @param map      the room's map, one of the mod's
     * @param capacity the members the room takes, the host included
     * @param rules    the rules of the game's session
     * @return the created {@link RoomState} instance
     * @throws IllegalArgumentException if the mod has no such map or the capacity is out of range
     */
    public @NotNull RoomState createRoom(@NotNull MapReference map, int capacity, @NotNull SessionRules rules) {
        GameSetup setup = this.games.createSetup(map, SLOT_SEED);

        return RoomState.create(map, createSlots(setup), capacity, setup.getOptions(), rules);
    }

    /**
     * Creates the game setup of the room at the start over the mod's setup of the room's map
     * ({@link RoomState#createSetup(GameSetup, ControllerKind)}): the members' slots of the member kind, the computer players' slots, each with
     * its chosen faction or the mod's, and the map's neutral players.
     *
     * @param room the room
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     * @throws IllegalArgumentException if the mod has no map of the room
     */
    @Override
    public @NotNull GameSetup createSetup(@NotNull RoomState room, long seed) {
        return room.createSetup(this.games.createSetup(room.getMap(), seed), this.memberKind);
    }

    /**
     * Creates the mod's data of the room's published description through the hook ({@link #getModData()}).
     *
     * @param room the room
     * @return the data of the hook
     */
    @Override
    public byte @NotNull [] describe(@NotNull RoomState room) {
        return this.modData.create(room);
    }
}
