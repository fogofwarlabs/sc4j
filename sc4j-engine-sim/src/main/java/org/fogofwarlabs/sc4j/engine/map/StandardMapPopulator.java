package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.FactionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Puts a map into a new game through its unit lifecycle ({@link UnitLifecycle#spawn}, {@link UnitLifecycle#complete}): the engine default
 * {@link MapPopulator}, which a game definition uses unless it sets another one.
 * <p>
 * The order: the map's content settings ({@link MapModel#getContentSettings()}); the preplaced units in map order for the players of their slots,
 * a resource container that names a kind filled with its resources through the harvest system if the game has one (an amount of {@code 0}
 * empties it); then, for every player slot of the setup in ascending order that has a faction and a start location on the map, the faction's
 * town hall at the start location and each start unit of the faction at the free position nearest to it ({@link FactionProperties#TOWN_HALL},
 * {@link FactionProperties#START_UNITS}). Every unit is spawned complete at the free position nearest to its map position that the collision
 * system finds (its map position in a game without collision). A unit whose slot the game does not have, or that finds no free position, is not
 * placed.
 */
public final class StandardMapPopulator implements MapPopulator {
    /**
     * Spawns a complete unit at the free position the placement finds near a point.
     */
    private static @Nullable Unit spawnUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type,
                                            int x, int y, @NotNull UnitPlacement placement) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, type, x, y, placement);

        if (unit != null) {
            lifecycle.complete(unit);
        }

        return unit;
    }

    /**
     * Creates a {@link StandardMapPopulator} instance.
     */
    public StandardMapPopulator() {
    }

    /**
     * Puts the content of a map into a new game.
     *
     * @param game the game, created and attached
     * @param map  the game's map
     */
    @Override
    public void populate(@NotNull Game game, @NotNull MapModel map) {
        UnitPlacement placement = game.getSystem(CollisionSystem.KEY);
        HarvestSystem harvest = game.findSystem(HarvestSystem.KEY);

        map.getContentSettings().apply(game.getContent());

        for (PreplacedUnit preplaced : map.getPreplacedUnits()) {
            if (preplaced.getOwnerSlotIndex() >= game.getPlayerCount()) {
                continue;
            }

            Player owner = game.getPlayer(preplaced.getOwnerSlotIndex());
            Unit unit = spawnUnit(game, owner, preplaced.getType(), preplaced.getX(), preplaced.getY(), placement);
            ResourceKind resourceKind = preplaced.getResourceKind();

            if (unit != null && resourceKind != null && harvest != null) {
                harvest.setResources(unit, resourceKind, preplaced.getResourceAmount());
            }
        }

        for (Player owner : game.getPlayers()) {
            PlayerSlot slot = game.findSlot(owner);
            Faction faction = slot != null ? slot.getFaction() : null;
            StartLocation start = map.findStartLocation(owner.getIndex());

            if (faction == null || start == null) {
                continue;
            }

            TypeDefinition<Faction> definition = game.getContent().getDefinition().getDefinition(faction);
            UnitType townHall = definition.get(FactionProperties.TOWN_HALL);

            if (townHall != null) {
                spawnUnit(game, owner, townHall, start.getX(), start.getY(), placement);
            }

            for (UnitType startUnit : definition.get(FactionProperties.START_UNITS)) {
                spawnUnit(game, owner, startUnit, start.getX(), start.getY(), placement);
            }
        }
    }
}
