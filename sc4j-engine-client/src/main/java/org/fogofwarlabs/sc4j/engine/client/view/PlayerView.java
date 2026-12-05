package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shows one player for presentation: the faction it plays, its team, its colour and who controls it, the one player object of the HUD and the
 * world layers ({@link GameView#getPlayerView}). Friend and enemy come from the game's relations ({@link GameView#getRelations}), not from the
 * team.
 */
public final class PlayerView {
    private final @NotNull Player player;

    private final @Nullable Faction faction;
    private final int team;
    private final @NotNull ControllerKind controllerKind;

    private final int colorIndex;
    private final int color;

    /**
     * Creates a {@link PlayerView} instance.
     *
     * @param player         the player
     * @param faction        the faction the player plays, or {@code null} for none (for example neutral)
     * @param team           the team
     * @param controllerKind who controls the player
     * @param colorIndex     the index of the player colour
     * @param color          the team colour, packed {@code 0xRRGGBB}
     */
    public PlayerView(@NotNull Player player, @Nullable Faction faction, int team, @NotNull ControllerKind controllerKind,
                      int colorIndex, int color) {
        this.player = player;

        this.faction        = faction;
        this.team           = team;
        this.controllerKind = controllerKind;

        this.colorIndex = colorIndex;
        this.color      = color;
    }

    /**
     * @return the player
     */
    public @NotNull Player getPlayer() {
        return this.player;
    }

    /**
     * @return the faction the player plays, or {@code null} for none (for example neutral)
     */
    public @Nullable Faction getFaction() {
        return this.faction;
    }

    /**
     * @return the team of the player's setup slot
     */
    public int getTeam() {
        return this.team;
    }

    /**
     * @return who controls the player
     */
    public @NotNull ControllerKind getControllerKind() {
        return this.controllerKind;
    }

    /**
     * @return the index of the player colour
     */
    public int getColorIndex() {
        return this.colorIndex;
    }

    /**
     * @return the team colour, packed {@code 0xRRGGBB}
     */
    public int getColor() {
        return this.color;
    }


    /**
     * @return the player with its faction, team and controller kind, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.player + " (" + this.faction + ", team " + this.team + ", " + this.controllerKind + ")";
    }
}
