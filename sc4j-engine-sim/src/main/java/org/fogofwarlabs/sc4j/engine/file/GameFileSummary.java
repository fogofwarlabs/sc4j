package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentityMismatch;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Holds the summary of one game file ({@link GameFileFormat#readSummary}): the map name, the tick at the end of the file, the number of
 * players and, if the format reads them, the slots of the human and computer players, the members of the game's session, the time the
 * game was recorded and how the session identity that wrote the file differs from the running one. A summary reads a file of another
 * identity, which shows as another version; reading the file itself refuses it. A format with more to show extends the summary.
 */
public class GameFileSummary {
    /**
     * The recording time of a file that holds none.
     */
    public static final long NO_RECORDING_TIME = Long.MIN_VALUE;

    /**
     * Holds one member of a recorded game's session: its name and the slot of the player it plays, none for an observer.
     */
    public static final class Member {
        private final @NotNull String name;
        private final @Nullable PlayerSlot slot;

        /**
         * Creates a {@link Member} instance.
         *
         * @param name the name the member plays under
         * @param slot the slot of the player the member plays, or {@code null} for an observer
         */
        public Member(@NotNull String name, @Nullable PlayerSlot slot) {
            this.name = name;
            this.slot = slot;
        }

        /**
         * @return the name the member plays under
         */
        public @NotNull String getName() {
            return this.name;
        }

        /**
         * @return the slot of the player the member plays, or {@code null} for an observer
         */
        public @Nullable PlayerSlot findSlot() {
            return this.slot;
        }

        /**
         * @return {@code true} if the member plays no player, {@code false} otherwise
         */
        public boolean isObserver() {
            return this.slot == null;
        }


        /**
         * Tests whether another object is a member with the same name and slot.
         *
         * @param other the other object
         * @return {@code true} if the other object is an equal member, {@code false} otherwise
         */
        @Override
        public boolean equals(@Nullable Object other) {
            if (this == other) {
                return true;
            }

            if (!(other instanceof Member member)) {
                return false;
            }

            return this.name.equals(member.name) && Objects.equals(this.slot, member.slot);
        }

        /**
         * @return the hash code of the name and the slot
         */
        @Override
        public int hashCode() {
            return 31 * this.name.hashCode() + Objects.hashCode(this.slot);
        }

        /**
         * @return the name and the slot index, for diagnostics
         */
        @Override
        public @NotNull String toString() {
            return this.name + (this.slot != null ? " (slot " + this.slot.getSlotIndex() + ")" : " (observer)");
        }
    }

    /**
     * Returns the human and computer slots of a setup ({@link ControllerKind#isPlaying()}), in slot order.
     *
     * @param slots the slots of a game's setup
     * @return the playing slots
     */
    public static @NotNull List<@NotNull PlayerSlot> findPlayingSlots(@NotNull List<@NotNull PlayerSlot> slots) {
        List<PlayerSlot> playing = new ArrayList<>(slots.size());

        for (PlayerSlot slot : slots) {
            if (slot.getControllerKind().isPlaying()) {
                playing.add(slot);
            }
        }

        return playing;
    }


    private final @NotNull String mapName;
    private final int tick;

    private final int playerCount;
    private final @NotNull List<@NotNull PlayerSlot> players;

    private final @NotNull List<@NotNull Member> members;
    private final long recordingMillis;

    private final @Nullable SessionIdentityMismatch mismatch;

    /**
     * Creates a {@link GameFileSummary} instance of a format that reads only the number of players.
     *
     * @param mapName     the name of the game's map
     * @param tick        the tick of the game at the end of the file
     * @param playerCount the number of players of the game
     */
    public GameFileSummary(@NotNull String mapName, int tick, int playerCount) {
        this.mapName = mapName;
        this.tick    = tick;

        this.playerCount = playerCount;
        this.players     = List.of();

        this.members         = List.of();
        this.recordingMillis = NO_RECORDING_TIME;

        this.mismatch = null;
    }

    /**
     * Creates a {@link GameFileSummary} instance with the slots of the players; the number of players is the slot count.
     *
     * @param mapName the name of the game's map
     * @param tick    the tick of the game at the end of the file
     * @param players the slots of the players who played, copied
     */
    public GameFileSummary(@NotNull String mapName, int tick, @NotNull List<@NotNull PlayerSlot> players) {
        this(mapName, tick, players, List.of(), NO_RECORDING_TIME, null);
    }

    /**
     * Creates a {@link GameFileSummary} instance of a file the running session identity wrote, with the slots of the players, the members of
     * the game's session and the time the game was recorded; the number of players is the slot count.
     *
     * @param mapName         the name of the game's map
     * @param tick            the tick of the game at the end of the file
     * @param players         the slots of the players who played, copied
     * @param members         the members of the game's session in session order, copied; empty for a game without session
     * @param recordingMillis the time the game was recorded in milliseconds since the epoch, or {@link #NO_RECORDING_TIME}
     */
    public GameFileSummary(@NotNull String mapName, int tick, @NotNull List<@NotNull PlayerSlot> players, @NotNull List<@NotNull Member> members,
                           long recordingMillis) {
        this(mapName, tick, players, members, recordingMillis, null);
    }

    /**
     * Creates a {@link GameFileSummary} instance with the slots of the players, the members of the game's session, the time the game was
     * recorded and how the identity that wrote the file differs from the running one; the number of players is the slot count.
     *
     * @param mapName         the name of the game's map
     * @param tick            the tick of the game at the end of the file
     * @param players         the slots of the players who played, copied
     * @param members         the members of the game's session in session order, copied; empty for a game without session
     * @param recordingMillis the time the game was recorded in milliseconds since the epoch, or {@link #NO_RECORDING_TIME}
     * @param mismatch        the first part in which the file's writer differs from the running session identity, or {@code null} if it does not
     */
    public GameFileSummary(@NotNull String mapName, int tick, @NotNull List<@NotNull PlayerSlot> players, @NotNull List<@NotNull Member> members,
                           long recordingMillis, @Nullable SessionIdentityMismatch mismatch) {
        this.mapName = mapName;
        this.tick    = tick;

        this.playerCount = players.size();
        this.players     = List.copyOf(players);

        this.members         = List.copyOf(members);
        this.recordingMillis = recordingMillis;

        this.mismatch = mismatch;
    }

    /**
     * @return the name of the game's map
     */
    public @NotNull String getMapName() {
        return this.mapName;
    }

    /**
     * @return the tick of the game at the end of the file
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the number of players of the game
     */
    public int getPlayerCount() {
        return this.playerCount;
    }

    /**
     * @return the slots of the players who played, empty when the format reads only their number
     */
    public @NotNull List<@NotNull PlayerSlot> getPlayers() {
        return this.players;
    }

    /**
     * @return the members of the game's session in session order, empty for a game without session or when the format reads none
     */
    public @NotNull List<@NotNull Member> getMembers() {
        return this.members;
    }

    /**
     * Finds the name of the member that played a slot.
     *
     * @param slotIndex the index of the slot ({@link PlayerSlot#getSlotIndex()})
     * @return the name, or {@code null} if no member played the slot, such as that of a computer player
     */
    public @Nullable String findMemberName(int slotIndex) {
        for (Member member : this.members) {
            PlayerSlot slot = member.findSlot();

            if (slot != null && slot.getSlotIndex() == slotIndex) {
                return member.getName();
            }
        }

        return null;
    }

    /**
     * @return the time the game was recorded in milliseconds since the epoch, or {@link #NO_RECORDING_TIME} if the file holds none
     */
    public long getRecordingMillis() {
        return this.recordingMillis;
    }

    /**
     * Returns how the session identity that wrote the file differs from the running one: a file of another version or content of the mod,
     * which the list shows and the format refuses to read.
     *
     * @return the first differing part, or {@code null} if the running identity wrote the file or the format names no identity
     */
    public @Nullable SessionIdentityMismatch findMismatch() {
        return this.mismatch;
    }
}
