package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the summary of one game file ({@link GameFileFormat#readSummary}): the map name, the tick at the end of the file, the number of
 * players and, if the format reads them, the slots of the human and computer players.
 */
public class GameFileSummary {
    /**
     * Returns the human and computer slots of a setup, in slot order.
     *
     * @param slots the slots of a game's setup
     * @return the playing slots
     */
    public static @NotNull List<@NotNull PlayerSlot> findPlayingSlots(@NotNull List<@NotNull PlayerSlot> slots) {
        List<PlayerSlot> playing = new ArrayList<>(slots.size());

        for (PlayerSlot slot : slots) {
            if (slot.getControllerKind() == ControllerKind.HUMAN || slot.getControllerKind() == ControllerKind.COMPUTER) {
                playing.add(slot);
            }
        }

        return playing;
    }


    private final @NotNull String mapName;
    private final int tick;

    private final int playerCount;
    private final @NotNull List<@NotNull PlayerSlot> players;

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
    }

    /**
     * Creates a {@link GameFileSummary} instance with the slots of the players; the number of players is the slot count.
     *
     * @param mapName the name of the game's map
     * @param tick    the tick of the game at the end of the file
     * @param players the slots of the players who played, copied
     */
    public GameFileSummary(@NotNull String mapName, int tick, @NotNull List<@NotNull PlayerSlot> players) {
        this.mapName = mapName;
        this.tick    = tick;

        this.playerCount = players.size();
        this.players     = List.copyOf(players);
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
}
