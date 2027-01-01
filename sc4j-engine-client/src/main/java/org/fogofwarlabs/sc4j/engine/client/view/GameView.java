package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;

/**
 * Reads a running game for the client: game time, players and relations, map, units, dying units, projectiles, visibility, resources,
 * capacities and placement rules. The client changes the game only through commands ({@link CommandSink}).
 * <p>
 * Units and players are the game's own {@link Unit} and {@link Player} objects; their state is read through {@link #getUnitView} and
 * {@link #getPlayerView}. Positions and sizes are in world units.
 * <p>
 * Placement rules ({@link #findPlacementRules}) and unit facets ({@link UnitView#find}) are optional; without them the client shows no placement
 * footprint and no facet panels.
 */
public interface GameView {
    /**
     * @return the game time in ticks
     */
    int getGameTime();

    /**
     * @return the players of the game in slot order
     */
    @NotNull List<@NotNull Player> getPlayers();

    /**
     * Returns the player this client plays, who gives the commands. It stays the same for the session; the player whose sight the client shows
     * is the viewed player ({@link #findViewedPlayer()}).
     *
     * @return the player this client plays, or {@code null} for an observer or a replay viewer
     */
    @Nullable Player findLocalPlayer();

    /**
     * Finds the player whose sight the client shows: the fog, the minimap, the drawn and picked units and the HUD's resources follow it. The
     * default returns the local player.
     *
     * @return the viewed player, or {@code null} to show everything without fog
     */
    default @Nullable Player findViewedPlayer() {
        return this.findLocalPlayer();
    }

    /**
     * Sets the player whose sight the client shows, for example the player a replay's viewer follows. The local player stays the same. The
     * default throws {@link UnsupportedOperationException}.
     *
     * @param player the player, or {@code null} to show everything without fog
     * @throws UnsupportedOperationException if the view keeps the local player's sight
     */
    default void setViewedPlayer(@Nullable Player player) {
        throw Exceptions.newUnsupportedOperationException("The game view shows the sight of its local player only.");
    }

    /**
     * Returns the presentation of a player: faction, team, colour and controller.
     *
     * @param player the player
     * @return the player's view
     */
    @NotNull PlayerView getPlayerView(@NotNull Player player);

    /**
     * @return the relations of the players: allies, enemies and shared vision
     */
    @NotNull PlayerRelations getRelations();

    /**
     * Returns the terrain of the game. It changes while the game runs ({@link GameTerrain#addListener}); its map terrain is the map as loaded
     * ({@link GameTerrain#getMapTerrain()}).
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
     * Finds the rules of where buildings may stand. The default returns {@code null}.
     *
     * @return the placement rules, or {@code null} if the client shows no placement footprint
     */
    default @Nullable PlacementRules findPlacementRules() {
        return null;
    }

    /**
     * Returns the units of the game in pool order. A view may refill the same list at the next call.
     *
     * @return the units at the time of the call, a read-only list
     */
    @NotNull List<@NotNull Unit> getUnits();

    /**
     * Returns the dying units ({@link UnitLifecycleState#DYING}) in the order they died. They keep their owner,
     * type, position and visual until their slot is freed, are not among {@link #getUnits()} and are never found by {@link #findUnits} or
     * {@link #findUnitAt}. A view may refill the same list at the next call.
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
     * Returns the projectiles in flight in pool order. A view may refill the same list at the next call.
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
     * Finds the placed unit whose bounds hold a world position and whose bottom edge is lowest, the first in pool order among equals.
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
     * @return the capacity kinds the resource bar shows, in content order
     */
    @NotNull List<@NotNull CapacityKind> getCapacityKinds();

    /**
     * Returns the capacity of a kind a player's units use.
     *
     * @param player the player
     * @param kind   the capacity kind
     * @return the used capacity
     */
    int getCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind);

    /**
     * Returns the capacity of a kind a player's units provide.
     *
     * @param player the player
     * @param kind   the capacity kind
     * @return the provided capacity
     */
    int getCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind);
}
