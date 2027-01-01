package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names the players a trigger condition or action refers to. The engine selectors name the player whose triggers run ({@link #CURRENT}), the
 * player of one slot ({@link #ofSlot}) or several players ({@link #ALL}, {@link #ALLIES}, {@link #ENEMIES}, {@link #NEUTRAL},
 * {@link #ofTeam}); a mod names others by implementing the interface, such as the players that hold a control point.
 * {@snippet :
 * PlayerSelector leader = (context, player) -> player == ranking.findLeader(context.getGame());
 *}
 * <p>
 * A condition or action works on every selected player in slot order. A condition does not hold and an action does nothing when the selector
 * selects no player of the game.
 * <p>
 * Determinism contract: a selector is immutable, shared by every game of its map, allocates nothing per call and depends only on the context
 * and the player.
 */
@FunctionalInterface
public interface PlayerSelector {
    /**
     * Selects the player whose triggers run.
     */
    @NotNull PlayerSelector CURRENT = (context, player) -> player == context.findCurrentPlayer();
    /**
     * Selects every participant of the game ({@link GameOutcome#getParticipants()}).
     */
    @NotNull PlayerSelector ALL = (context, player) -> context.getGame().getOutcome().getParticipants().contains(player);
    /**
     * Selects the other participants that the player whose triggers run treats as allies ({@link PlayerRelations#isAlly}), nobody outside the
     * triggers of a player.
     */
    @NotNull PlayerSelector ALLIES = (context, player) -> {
        Player current = context.findCurrentPlayer();

        return current != null && player != current && ALL.selects(context, player) && context.getGame().getRelations().isAlly(current, player);
    };
    /**
     * Selects the participants that the player whose triggers run treats as enemies ({@link PlayerRelations#isEnemy}), nobody outside the
     * triggers of a player.
     */
    @NotNull PlayerSelector ENEMIES = (context, player) -> {
        Player current = context.findCurrentPlayer();

        return current != null && ALL.selects(context, player) && context.getGame().getRelations().isEnemy(current, player);
    };
    /**
     * Selects the players of the setup slots that are {@link ControllerKind#NEUTRAL}.
     */
    @NotNull PlayerSelector NEUTRAL = (context, player) -> {
        PlayerSlot slot = context.getGame().findSlot(player);

        return slot != null && slot.getControllerKind() == ControllerKind.NEUTRAL;
    };

    /**
     * Creates a {@link PlayerSelector} instance that selects the player of a player slot.
     *
     * @param slotIndex the player slot index, at least {@code 0}
     * @return the created {@link PlayerSelector} instance
     * @throws IllegalArgumentException if the slot index is negative
     */
    static @NotNull PlayerSelector ofSlot(int slotIndex) {
        return new SlotPlayerSelector(slotIndex);
    }

    /**
     * Creates a {@link PlayerSelector} instance that selects every participant of a team of the setup.
     *
     * @param team the team
     * @return the created {@link PlayerSelector} instance
     * @throws IllegalArgumentException if the team is {@link Team#NONE}
     */
    static @NotNull PlayerSelector ofTeam(@NotNull Team team) {
        return new TeamPlayerSelector(team);
    }

    /**
     * Checks whether the selector names a player.
     *
     * @param context the context of the evaluation
     * @param player  the player of the game
     * @return {@code true} if the selector names the player, {@code false} otherwise
     */
    boolean selects(@NotNull TriggerContext context, @NotNull Player player);

    /**
     * Finds the first player in slot order that the selector names.
     *
     * @param context the context of the evaluation
     * @return the player, or {@code null} if the selector names no player of the game
     */
    default @Nullable Player findFirst(@NotNull TriggerContext context) {
        Game game = context.getGame();

        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player player = game.getPlayer(index);

            if (this.selects(context, player)) {
                return player;
            }
        }

        return null;
    }
}
