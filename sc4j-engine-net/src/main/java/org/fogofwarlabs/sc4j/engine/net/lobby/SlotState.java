package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.jetbrains.annotations.Nullable;

/**
 * Names what a player slot of a room holds ({@link RoomSlot}). The code is the state's byte on the wire.
 */
public enum SlotState {
    /**
     * Nobody holds the slot; a member may take it.
     */
    OPEN(0),
    /**
     * The host closed the slot: nobody takes it and the game has no player in it.
     */
    CLOSED(1),
    /**
     * A member of the room plays the slot ({@link RoomSlot#findMember()}).
     */
    HUMAN(2),
    /**
     * A computer player that every machine runs plays the slot.
     */
    COMPUTER(3);

    /**
     * Finds the state of a wire code.
     *
     * @param code the code
     * @return the state, or {@code null} if no state has the code
     */
    public static @Nullable SlotState find(int code) {
        for (SlotState state : values()) {
            if (state.code == code) {
                return state;
            }
        }

        return null;
    }


    private final int code;

    SlotState(int code) {
        this.code = code;
    }

    /**
     * @return the code of the state on the wire
     */
    public int getCode() {
        return this.code;
    }
}
