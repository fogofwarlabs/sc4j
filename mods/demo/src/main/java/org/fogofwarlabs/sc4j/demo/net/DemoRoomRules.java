package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.lobby.StandardRoomRules;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the rules of a demo room at its host: the engine's default checks, the setup of the room's two-player map with its neutral slot and
 * the default factions ({@link DemoGames#createNetworkSetup}), and the room's turn rate as the mod data of its published description (one
 * byte), which a room list shows before a guest joins the room.
 */
public final class DemoRoomRules extends StandardRoomRules {
    /**
     * The length of a room description's mod data: the room's turn rate.
     */
    private static final int MOD_DATA_LENGTH = 1;
    private static final int UNSIGNED_BYTE = 0xFF;

    /**
     * Reads the turn rate of a room's rules.
     *
     * @param rules the rules
     * @return the turn rate of turn-based rules of a demo rate, or {@link DemoNetworkSettings#DEFAULT_TURN_RATE} otherwise
     */
    public static int getTurnRate(@NotNull SessionRules rules) {
        TurnSchedule schedule = rules.getTurnSchedule();
        int turnRate = schedule == null ? 0 : DemoNetworkSettings.TICKS_PER_SECOND / schedule.getTicksPerTurn();

        return DemoNetworkSettings.TURN_RATES.contains(turnRate) ? turnRate : DemoNetworkSettings.DEFAULT_TURN_RATE;
    }

    /**
     * Reads the turn rate of a room from its description's mod data.
     *
     * @param description the room's description
     * @return the room's turn rate, or {@link DemoNetworkSettings#DEFAULT_TURN_RATE} if its mod data names none of the demo's
     */
    public static int readTurnRate(@NotNull RoomDescription description) {
        byte[] data = description.getModData();
        int turnRate = data.length == MOD_DATA_LENGTH ? data[0] & UNSIGNED_BYTE : 0;

        return DemoNetworkSettings.TURN_RATES.contains(turnRate) ? turnRate : DemoNetworkSettings.DEFAULT_TURN_RATE;
    }


    private final @NotNull DemoGames games;

    private @NotNull ControllerKind memberKind;

    /**
     * Creates a {@link DemoRoomRules} instance whose members play as human players.
     *
     * @param games the demo's games, which make the setup
     */
    public DemoRoomRules(@NotNull DemoGames games) {
        this.games = games;

        this.memberKind = ControllerKind.HUMAN;
    }

    /**
     * @return the controller kind of the members' player slots in the setup
     */
    public @NotNull ControllerKind getMemberKind() {
        return this.memberKind;
    }

    /**
     * Sets the controller kind of the members' player slots in the setup: {@link ControllerKind#HUMAN} for human players,
     * {@link ControllerKind#COMPUTER} for computer players every machine runs (the headless task).
     *
     * @param memberKind the controller kind
     */
    public void setMemberKind(@NotNull ControllerKind memberKind) {
        this.memberKind = memberKind;
    }


    /**
     * Creates the game setup of the room at the start ({@link DemoGames#createNetworkSetup}).
     *
     * @param room the room
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     */
    @Override
    public @NotNull GameSetup createSetup(@NotNull RoomState room, long seed) {
        return this.games.createNetworkSetup(room, this.memberKind, seed);
    }

    /**
     * Creates the mod's data of the room's published description: its turn rate (one byte).
     *
     * @param room the room
     * @return the turn rate as one byte
     */
    @Override
    public byte @NotNull [] describe(@NotNull RoomState room) {
        return new byte[]{(byte) getTurnRate(room.getRules())};
    }
}
