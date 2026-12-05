package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds what a file list shows of one game file ({@link GameFileFormat#readSummary}): the map name, the tick of the game at the end of the
 * file (the tick a saved game was saved at, the end tick of a replay), the number of players and, when the format reads them, the slots of
 * the players who played (people and computers, not the neutral slot or observers).
 */
public class GameFileSummary {
    /**
     * Returns the slots of a setup that play: the people and computer players, in slot order.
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
     * Creates a {@link GameFileSummary} instance with the slots of the players who played; the number of players is their number.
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
     * @return the tick of the game at the end of the file: the tick a saved game was saved at, the end tick of a replay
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
