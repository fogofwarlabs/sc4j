package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.Team;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Selects the participants whose setup slot has a team ({@link PlayerSelector#ofTeam}). The team of a slot does not change during a game,
 * whatever the relations of its player.
 */
public final class TeamPlayerSelector implements PlayerSelector {
    private final @NotNull Team team;

    /**
     * Creates a {@link TeamPlayerSelector} instance.
     *
     * @param team the team
     * @throws IllegalArgumentException if the team is {@link Team#NONE}
     */
    TeamPlayerSelector(@NotNull Team team) {
        if (team.equals(Team.NONE)) {
            throw Exceptions.newIllegalArgumentException("A trigger selects the players of a team, not of {0}.", team);
        }

        this.team = team;
    }

    /**
     * @return the team
     */
    public @NotNull Team getTeam() {
        return this.team;
    }


    /**
     * Checks whether the selector names a player.
     * <p>
     * Compares the team of the player's setup slot.
     *
     * @param context the context of the evaluation
     * @param player  the player of the game
     * @return {@code true} if the selector names the player, {@code false} otherwise
     */
    @Override
    public boolean selects(@NotNull TriggerContext context, @NotNull Player player) {
        PlayerSlot slot = context.getGame().findSlot(player);

        return slot != null && this.team.equals(slot.getTeam()) && ALL.selects(context, player);
    }
}
