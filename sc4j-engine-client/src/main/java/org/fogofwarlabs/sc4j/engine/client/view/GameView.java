package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;

/**
 * Shows the client what it may see of a running game: the game time, the players with their presentation ({@link PlayerView}) and relations, the
 * map, the units, the dying units and what a player sees of them, the players' resources and capacities, and the placement rules the placement
 * footprint shows.
 * The view is read only; the client changes the game only through commands ({@link org.fogofwarlabs.sc4j.engine.command.CommandSink}) and asks
 * the game's rules whether an action may run ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions}).
 * <p>
 * Identities cross the view as objects: units and players are the game's own {@link Unit} and {@link Player} objects, which name them in
 * commands; their state is read through {@link #getUnitView} and {@link #getPlayerView}, never changed. Positions and sizes are world units.
 * <p>
 * The placement rules and the unit facets ({@link UnitView#find}) are optional: a game whose construction and unit state are its own implements
 * the view with its own placement rules or none ({@link #findPlacementRules}) and with unit views that give its own facets or none. The client
 * then shows no placement footprint and no facet panels, and the game alone decides what a command does.
 */
public interface GameView {
    /**
     * @return the game time: the number of ticks that advanced the game
     */
    int getGameTime();

    /**
     * @return the players of the game in slot order
     */
    @NotNull List<@NotNull Player> getPlayers();

    /**
     * @return the player this client plays, or {@code null} for an observer or a replay viewer
     */
    @Nullable Player getLocalPlayer();

    /**
     * Returns the presentation of a player: faction, team, colour and controller.
     *
     * @param player the player
     * @return the player's view
     */
    @NotNull PlayerView getPlayerView(@NotNull Player player);

    /**
     * @return the relations of the players (allies, enemies, shared vision), which the client reads and never changes
     */
    @NotNull PlayerRelations getRelations();

    /**
     * Returns the terrain of the game, which changes while the game runs: the layers that draw it hear its changes ({@link GameTerrain#addListener}).
     * Its map terrain is the map's, as loaded ({@link GameTerrain#getMapTerrain()}).
     *
     * @return the terrain of the game
     */
    @NotNull GameTerrain getTerrain();

    /**
     * @return the map width in world units
     */
    default int getMapWidth() {
        return this.getTerrain().getTileGrid().getWorldWidth();
    }

    /**
     * @return the map height in world units
     */
    default int getMapHeight() {
        return this.getTerrain().getTileGrid().getWorldHeight();
    }

    /**
     * Finds the rules of where buildings may stand, which the placement footprint shows. The default is none.
     *
     * @return the placement rules, or {@code null} if the client shows no placement footprint and the game alone decides the site of a build command
     */
    default @Nullable PlacementRules findPlacementRules() {
        return null;
    }

    /**
     * Returns the units of the game in pool order, for the layers that draw them all. A view may refill one list at each call, so the list is
     * read before the next call.
     *
     * @return the units at the time of the call, a read-only list
     */
    @NotNull List<@NotNull Unit> getUnits();

    /**
     * Returns the dying units in the order they died, for the layers that draw their death: units that left the game
     * ({@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#DYING}) and keep their owner, type, position and visual until their slot is
     * freed. They are not among {@link #getUnits()}, and the spatial index no longer holds them, so {@link #findUnits} and {@link #findUnitAt}
     * never find them: they are never selected or targeted. A view may refill one list at each call, so the list is read before the next call.
     *
     * @return the dying units at the time of the call, a read-only list
     */
    @NotNull List<@NotNull Unit> getDyingUnits();

    /**
     * Returns the read-only state of a unit.
     *
     * @param unit the unit
     * @return the unit's view
     */
    @NotNull UnitView getUnitView(@NotNull Unit unit);

    /**
     * Returns the projectiles in flight in pool order, for their pictures. A view may refill one list at each call, so the list is read before the
     * next call.
     *
     * @return the projectiles at the time of the call, a read-only list
     */
    @NotNull List<@NotNull ProjectileView> getProjectiles();

    /**
     * Finds the placed units whose bounds overlap a world rectangle, edges inclusive, through the game's spatial index, in its order.
     *
     * @param left   the left edge
     * @param top    the top edge
     * @param right  the right edge
     * @param bottom the bottom edge
     * @param result the collection the found units are added to
     */
    void findUnits(int left, int top, int right, int bottom, @NotNull Collection<@NotNull Unit> result);

    /**
     * Finds the unit shown at a world position: of the placed units whose bounds hold the position, the one with the lowest bottom edge
     * (drawn last), the first in pool order among equals.
     *
     * @param x the world x
     * @param y the world y
     * @return the unit, or {@code null} if no unit holds the position
     */
    @Nullable Unit findUnitAt(int x, int y);

    /**
     * Checks whether a player currently sees a world position.
     *
     * @param player the player
     * @param x      the world x
     * @param y      the world y
     * @return {@code true} if the player sees the position, {@code false} otherwise
     */
    boolean isVisible(@NotNull Player player, int x, int y);

    /**
     * Checks whether a player has ever seen a world position.
     *
     * @param player the player
     * @param x      the world x
     * @param y      the world y
     * @return {@code true} if the position is explored, {@code false} otherwise
     */
    boolean isExplored(@NotNull Player player, int x, int y);

    /**
     * Checks whether a player sees a unit.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the player sees the unit, {@code false} otherwise
     */
    boolean isUnitVisible(@NotNull Player player, @NotNull Unit unit);

    /**
     * @return the resource kinds the resource bar shows, in their order
     */
    @NotNull List<@NotNull ResourceKind> getResourceKinds();

    /**
     * Returns the amount of a resource a player holds.
     *
     * @param player       the player
     * @param resourceKind the resource kind
     * @return the amount
     */
    int getResourceAmount(@NotNull Player player, @NotNull ResourceKind resourceKind);

    /**
     * @return the capacity kinds of the content in content order, the capacities the resource bar shows
     */
    @NotNull List<@NotNull CapacityKind> getCapacityKinds();

    /**
     * Returns the capacity of a kind a player's units use, as the game's economy counts it for the player.
     *
     * @param player the player
     * @param kind   the capacity kind
     * @return the used capacity
     */
    int getCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind);

    /**
     * Returns the capacity of a kind a player's units provide, as the game's economy counts it for the player.
     *
     * @param player the player
     * @param kind   the capacity kind
     * @return the provided capacity
     */
    int getCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind);
}
