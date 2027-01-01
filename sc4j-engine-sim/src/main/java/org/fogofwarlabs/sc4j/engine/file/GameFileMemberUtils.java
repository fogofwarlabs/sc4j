package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes and reads the session members of a game file, the same way in a replay and in a saved game.
 * <p>
 * Layout: the number of members (two bytes), then each member's name ({@link DataOutput#writeUTF}) and slot index (two bytes,
 * {@value #OBSERVER_SLOT} for an observer).
 */
public final class GameFileMemberUtils {
    /**
     * The slot index of a member that observes.
     */
    private static final int OBSERVER_SLOT = -1;

    /**
     * Creates the members of a game file from those of a game.
     *
     * @param start the game with its members
     * @return the members in session order
     * @throws IllegalArgumentException if a member plays a player without a slot in the setup
     */
    public static @NotNull List<GameFileSummary.@NotNull Member> create(@NotNull GameFileStart start) {
        GameSetup setup = start.getGame().getSetup();
        List<GameFileSummary.Member> members = new ArrayList<>(start.getMembers().size());

        for (GameFileStart.Member member : start.getMembers()) {
            Player player = member.findPlayer();
            PlayerSlot slot = player == null ? null : findSlot(setup, player.getIndex());

            if (player != null && slot == null) {
                throw Exceptions.newIllegalArgumentException("The member {0} plays the player {1}, which has no slot in the setup.",
                                                             member.getName(), player);
            }

            members.add(new GameFileSummary.Member(member.getName(), slot));
        }

        return members;
    }

    /**
     * Writes members.
     *
     * @param members the members in session order
     * @param output  the output
     * @throws IOException if the output cannot be written
     */
    public static void write(@NotNull List<GameFileSummary.@NotNull Member> members, @NotNull DataOutput output) throws IOException {
        output.writeShort(members.size());

        for (GameFileSummary.Member member : members) {
            PlayerSlot slot = member.findSlot();

            output.writeUTF(member.getName());
            output.writeShort(slot != null ? slot.getSlotIndex() : OBSERVER_SLOT);
        }
    }

    /**
     * Reads members.
     *
     * @param input the input
     * @param setup the setup of the game, whose slots the members play
     * @return the members in session order
     * @throws IOException if the input cannot be read or a member plays a slot the setup does not have
     */
    public static @NotNull List<GameFileSummary.@NotNull Member> read(@NotNull DataInput input, @NotNull GameSetup setup) throws IOException {
        int count = input.readUnsignedShort();
        List<GameFileSummary.Member> members = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            String name = input.readUTF();
            int slotIndex = input.readShort();
            PlayerSlot slot = slotIndex == OBSERVER_SLOT ? null : findSlot(setup, slotIndex);

            if (slotIndex != OBSERVER_SLOT && slot == null) {
                throw Exceptions.newIOException("The member {0} of the game file plays the slot {1}, which the setup does not have.",
                                                name, slotIndex);
            }

            members.add(new GameFileSummary.Member(name, slot));
        }

        return members;
    }

    private static @Nullable PlayerSlot findSlot(@NotNull GameSetup setup, int slotIndex) {
        for (PlayerSlot slot : setup.getPlayers()) {
            if (slot.getSlotIndex() == slotIndex) {
                return slot;
            }
        }

        return null;
    }


    private GameFileMemberUtils() {
    }
}
