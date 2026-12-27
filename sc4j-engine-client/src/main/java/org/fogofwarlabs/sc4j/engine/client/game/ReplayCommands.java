package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.camera.CameraFollow;
import org.fogofwarlabs.sc4j.engine.client.command.Selection;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Holds the engine's slash commands of a replay: {@code /seek} (a game time), {@code /view} (whose sight the view shows) and {@code /follow}
 * (keep the selected unit in the center of the camera).
 * <p>
 * The viewed players are the human and computer players of the game the replay's player runs when the commands are created
 * ({@link #findViewablePlayers}), numbered from {@code 1} in slot order; the commands belong to the screen of that game, and a scene creates them
 * again with the screen of a restarted playback's new game. The replay controls step through the same players ({@link #viewNextPlayer}).
 */
public final class ReplayCommands {
    private static final @NotNull String EVERY_UNIT = "all";
    private static final @NotNull String NEXT_PLAYER = "next";
    private static final @NotNull String FOLLOW_OFF = "off";

    /**
     * Finds the players a replay view steps through: the players of the human and computer slots of a game
     * ({@link GameFileSummary#findPlayingSlots}), in slot order.
     *
     * @param game the game
     * @return the players
     */
    public static @NotNull List<@NotNull Player> findViewablePlayers(@NotNull Game game) {
        List<PlayerSlot> slots = GameFileSummary.findPlayingSlots(game.getSetup().getPlayers());
        List<Player> players = new ArrayList<>(slots.size());

        for (PlayerSlot slot : slots) {
            players.add(game.getPlayer(slot.getSlotIndex()));
        }

        return players;
    }


    private final @NotNull ReplayPlayer player;
    private final @NotNull Game game;
    private final @NotNull GameView view;
    private final @NotNull Selection selection;
    private final @NotNull CameraFollow follow;

    /**
     * Creates a {@link ReplayCommands} instance.
     *
     * @param player    the player of the replay, which {@code /seek} seeks, at the game the view shows
     * @param view      the view whose viewed player {@code /view} sets ({@link GameView#setViewedPlayer})
     * @param selection the selection whose first unit {@code /follow} follows
     * @param follow    the camera follow of the screen
     */
    public ReplayCommands(@NotNull ReplayPlayer player, @NotNull GameView view, @NotNull Selection selection, @NotNull CameraFollow follow) {
        this.player    = player;
        this.game      = player.getSimulation().getGame();
        this.view      = view;
        this.selection = selection;
        this.follow    = follow;
    }


    /**
     * Shows the sight of the next viewable player ({@link #findViewablePlayers}) after the viewed one, or every unit after the last one.
     *
     * @throws UnsupportedOperationException if the view shows the sight of its local player only
     */
    public void viewNextPlayer() {
        this.view.setViewedPlayer(this.findNextPlayer());
    }

    /**
     * Registers the replay commands.
     *
     * @param registry the registry of the client's commands
     */
    public void register(@NotNull ConsoleCommandRegistry registry) {
        registry.register(ConsoleCommand.of("/seek", "<time>", "jump to a game time of the replay")
                                        .describe("Plays forward to the game time over the next frames, or goes back to it from the nearest " +
                                                  "earlier snapshot of the playback, or from the start of the replay for a game without " +
                                                  "snapshots. The time is minutes and seconds, or seconds.")
                                        .otherwise("<time>", "jump to the game time", this::seek)
                                        .availability("in a replay.")
                                        .example("/seek 2:30"));
        registry.register(ConsoleCommand.of("/view", "[all|next|<player>]", "show or choose whose sight the view shows")
                                        .describe("The players are numbered from 1 in slot order. All shows every unit.")
                                        .whenEmpty("show whose sight the view shows", arguments -> this.describeView())
                                        .otherwise("all|next|<player>", "show every unit, the next player or a player", this::view)
                                        .availability("in a replay.")
                                        .example("/view 2"));
        registry.register(ConsoleCommand.of("/follow", "[off]", "keep the selected unit in the center")
                                        .describe("The camera follows the first selected unit until it leaves the game.")
                                        .whenEmpty("follow the selected unit", arguments -> this.followSelection())
                                        .subcommand(FOLLOW_OFF, "", "stop following", arguments -> this.stopFollowing())
                                        .availability("in a replay.")
                                        .example("/follow"));
    }

    private @NotNull String seek(@NotNull String @NotNull [] arguments) {
        ReplayPlayer playing = this.player;
        TickRate tickRate = playing.getSimulation().getGame().getDefinition().getTickRate();
        int target = arguments.length == 1 ? GameTimeUtils.parse(arguments[0], tickRate) : -1;

        if (target < 0) {
            return "Use /seek with a game time, for example /seek 2:30.";
        }

        try {
            playing.requestSeek(target);
        } catch (IOException | UnsupportedOperationException exception) {
            return "The seek failed: " + exception.getMessage();
        }

        String endTime = GameTimeUtils.format(playing.getEndTick(), tickRate);

        if (playing.isSeeking()) {
            return "Seeking to " + GameTimeUtils.format(playing.getSeekTarget(), tickRate) + " / " + endTime;
        }

        return GameTimeUtils.format(playing.getTick(), tickRate) + " / " + endTime;
    }

    private @NotNull String view(@NotNull String @NotNull [] arguments) {
        List<Player> players = findViewablePlayers(this.game);
        String choice = arguments.length == 1 ? arguments[0].toLowerCase(Locale.ROOT) : "";
        Player chosen;

        if (choice.equals(EVERY_UNIT)) {
            chosen = null;
        } else if (choice.equals(NEXT_PLAYER)) {
            chosen = this.findNextPlayer();
        } else {
            int number;

            try {
                number = Integer.parseInt(choice);
            } catch (NumberFormatException exception) {
                number = 0;
            }

            if (number < 1 || number > players.size()) {
                return "Use /view with all, next or a player from 1 to " + players.size() + ".";
            }

            chosen = players.get(number - 1);
        }

        try {
            this.view.setViewedPlayer(chosen);
        } catch (UnsupportedOperationException exception) {
            return "This view shows one player's sight only.";
        }

        return this.describeView();
    }

    private @NotNull String describeView() {
        Player viewed = this.view.findViewedPlayer();

        if (viewed == null) {
            return "Viewing every unit.";
        }

        return "Viewing player " + (findViewablePlayers(this.game).indexOf(viewed) + 1) + ".";
    }

    private @Nullable Player findNextPlayer() {
        List<Player> players = findViewablePlayers(this.game);
        int next = players.indexOf(this.view.findViewedPlayer()) + 1;

        return next < players.size() ? players.get(next) : null;
    }

    private @NotNull String followSelection() {
        if (this.selection.isEmpty()) {
            return "Select a unit to follow.";
        }

        this.follow.setTarget(this.selection.getUnits().getFirst());

        return "Following the selected unit.";
    }

    private @NotNull String stopFollowing() {
        this.follow.setTarget(null);

        return "Stopped following.";
    }
}
