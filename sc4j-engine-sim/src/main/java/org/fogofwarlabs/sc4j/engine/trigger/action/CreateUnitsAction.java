package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.jetbrains.annotations.NotNull;

/**
 * Creates complete units of a unit type for each selected player, each at the free position nearest to the current center of a region
 * ({@link UnitLifecycle#spawn}, {@link UnitLifecycle#complete}, {@link TriggerContext#resolveRegion}). A unit without a free position or pool slot
 * is not created. It does nothing when the player selector names no player of the game, and always finishes.
 */
public final class CreateUnitsAction implements TriggerAction {
    private final @NotNull PlayerSelector player;
    private final @NotNull UnitType unitType;
    private final @NotNull WorldRegion region;
    private final int count;

    /**
     * Creates a {@link CreateUnitsAction} instance.
     *
     * @param player   the owners of the created units
     * @param unitType the unit type
     * @param region   the region the units are created in
     * @param count    the number of units of each owner
     */
    public CreateUnitsAction(@NotNull PlayerSelector player, @NotNull UnitType unitType, @NotNull WorldRegion region, int count) {
        this.player   = player;
        this.unitType = unitType;
        this.region   = region;
        this.count    = count;
    }

    /**
     * @return the owners of the created units
     */
    public @NotNull PlayerSelector getPlayer() {
        return this.player;
    }

    /**
     * @return the unit type
     */
    public @NotNull UnitType getUnitType() {
        return this.unitType;
    }

    /**
     * @return the region the units are created in
     */
    public @NotNull WorldRegion getRegion() {
        return this.region;
    }

    /**
     * @return the number of units of each owner
     */
    public int getCount() {
        return this.count;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Spawns and completes the units through the unit lifecycle, player by player in slot order.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        Game game = context.getGame();
        WorldRegion area = context.resolveRegion(this.region);

        for (int index = 0; index < game.getPlayerCount(); index++) {
            Player owner = game.getPlayer(index);

            if (this.player.selects(context, owner)) {
                this.createUnits(game, owner, area);
            }
        }

        return true;
    }

    private void createUnits(@NotNull Game game, @NotNull Player owner, @NotNull WorldRegion area) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        UnitPlacement placement = game.getSystem(CollisionSystem.KEY);

        for (int created = 0; created < this.count; created++) {
            Unit unit = lifecycle.spawn(owner, this.unitType, area.getCenterX(), area.getCenterY(), placement);

            if (unit != null) {
                lifecycle.complete(unit);
            }
        }
    }
}
