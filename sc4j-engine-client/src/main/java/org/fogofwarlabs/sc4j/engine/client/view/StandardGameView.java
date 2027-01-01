package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.VisualState;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.spatial.UnitList;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Reads a {@link Game} through its systems as the engine default {@link GameView}. The unit views give the engine facets ({@link UnitFacets})
 * and the facets the {@link Builder} adds.
 * <p>
 * A player's view comes from its player slot; a player without a player slot has no faction, no team ({@link Team#NONE}), its own index as
 * colour index, and is neutral. Unit and projectile views are kept per pool slot and created on first use; the unit and projectile lists are
 * refilled at each call.
 */
public class StandardGameView implements GameView {
    /**
     * The default team colours by colour index, packed {@code 0xRRGGBB}.
     */
    public static final @NotNull List<@NotNull Integer> DEFAULT_TEAM_COLORS = List.of(
            0x3C78D8, 0xD8503C, 0x48B048, 0xD8C83C, 0x8C50D8, 0x3CC8D8, 0xD8883C, 0xC8C8C8
    );

    /**
     * Builds {@link StandardGameView} instances.
     */
    public static final class Builder {
        private final @NotNull Game game;

        private @Nullable Player localPlayer;
        private @NotNull List<@NotNull ResourceKind> resourceKinds;
        private int @NotNull [] teamColors;

        private final @NotNull List<@NotNull ViewFacet<?>> facets;
        private final @NotNull List<@NotNull UnitFacetFactory<?>> factories;

        /**
         * Creates a {@link Builder} instance for a game with no local player, every resource kind of the content, the
         * {@link #DEFAULT_TEAM_COLORS} and the engine facets.
         *
         * @param game the game
         */
        public Builder(@NotNull Game game) {
            this.game = game;

            this.localPlayer   = null;
            this.resourceKinds = game.getContent().getDefinition().getTypes(ResourceKind.KIND).getTypes();
            this.teamColors    = toColorArray(DEFAULT_TEAM_COLORS);

            this.facets    = new ArrayList<>();
            this.factories = new ArrayList<>();

            UnitFacets.addStandardFacets(this);
        }

        /**
         * Sets the player this client plays, which the view also starts with as its viewed player ({@link GameView#findViewedPlayer()}).
         *
         * @param localPlayer the player, or {@code null} for an observer or a replay viewer
         * @return this instance for chaining
         */
        public @NotNull Builder setLocalPlayer(@Nullable Player localPlayer) {
            this.localPlayer = localPlayer;

            return this;
        }

        /**
         * Sets the resource kinds the resource bar shows.
         *
         * @param resourceKinds the resource kinds in their order, copied
         * @return this instance for chaining
         */
        public @NotNull Builder setResourceKinds(@NotNull List<@NotNull ResourceKind> resourceKinds) {
            this.resourceKinds = List.copyOf(resourceKinds);

            return this;
        }

        /**
         * Sets the team colours by colour index.
         *
         * @param teamColors the colours, packed {@code 0xRRGGBB}, copied
         * @return this instance for chaining
         * @throws IllegalArgumentException if no colour is given
         */
        public @NotNull Builder setTeamColors(@NotNull List<@NotNull Integer> teamColors) {
            if (teamColors.isEmpty()) {
                throw Exceptions.newIllegalArgumentException("A game view needs at least one team colour.");
            }

            this.teamColors = toColorArray(teamColors);

            return this;
        }

        /**
         * Sets the factory of a facet, adding the facet or replacing the factory of a facet already set.
         *
         * @param <T>     the facet interface
         * @param facet   the facet
         * @param factory the factory of the facet of each unit
         * @return this instance for chaining
         */
        public <T extends UnitFacet> @NotNull Builder setFacet(@NotNull ViewFacet<T> facet, @NotNull UnitFacetFactory<T> factory) {
            int index = this.facets.indexOf(facet);

            if (index >= 0) {
                this.factories.set(index, factory);
            } else {
                this.facets.add(facet);
                this.factories.add(factory);
            }

            return this;
        }

        /**
         * Builds a {@link StandardGameView} instance.
         *
         * @return the built {@link StandardGameView} instance
         * @throws IllegalStateException if the game has no map
         */
        public @NotNull StandardGameView build() {
            return new StandardGameView(this);
        }
    }

    private static @NotNull List<@NotNull Player> createPlayers(@NotNull Game game) {
        List<Player> players = new ArrayList<>(game.getPlayerCount());

        for (int index = 0; index < game.getPlayerCount(); index++) {
            players.add(game.getPlayer(index));
        }

        return List.copyOf(players);
    }

    private static @NotNull PlayerView @NotNull [] createPlayerViews(@NotNull Game game, int @NotNull [] teamColors) {
        PlayerView[] views = new PlayerView[game.getPlayerCount()];

        for (int index = 0; index < views.length; index++) {
            int color = teamColors[Math.floorMod(index, teamColors.length)];

            views[index] = new PlayerView(game.getPlayer(index), null, Team.NONE, ControllerKind.NEUTRAL, index, color);
        }

        for (Player player : game.getPlayers()) {
            PlayerSlot slot = game.findSlot(player);

            if (slot != null) {
                int color = teamColors[Math.floorMod(slot.getColorIndex(), teamColors.length)];

                views[player.getIndex()] = new PlayerView(player, slot.findFaction(), slot.getTeam(), slot.getControllerKind(),
                                                          slot.getColorIndex(), color);
            }
        }

        return views;
    }

    private static int @NotNull [] toColorArray(@NotNull List<@NotNull Integer> colors) {
        int[] array = new int[colors.size()];

        for (int index = 0; index < array.length; index++) {
            array[index] = colors.get(index);
        }

        return array;
    }


    private final @NotNull Game game;
    private final @NotNull GameTerrain terrain;

    private final @Nullable Player localPlayer;
    private final @NotNull List<@NotNull ResourceKind> resourceKinds;

    private @Nullable Player viewedPlayer;

    private final @NotNull List<@NotNull Player> players;
    private final @NotNull PlayerView @NotNull [] playerViews;

    private final @NotNull ViewFacet<?> @NotNull [] facets;
    private final @NotNull UnitFacetFactory<?> @NotNull [] factories;

    private final @NotNull SpatialIndex spatialIndex;
    private final @NotNull UnitList foundUnits;

    private @Nullable StandardUnitView @NotNull [] unitViews;

    private final @NotNull List<@NotNull Unit> units;
    private final @NotNull List<@NotNull Unit> unitList;

    private final @NotNull List<@NotNull Unit> dyingUnits;
    private final @NotNull List<@NotNull Unit> dyingUnitList;

    private final @Nullable MotionState projectileMotion;
    private final @Nullable VisualState projectileVisuals;

    private @Nullable StandardProjectileView @NotNull [] projectileViews;

    private final @NotNull List<@NotNull ProjectileView> projectiles;
    private final @NotNull List<@NotNull ProjectileView> projectileList;

    /**
     * Creates a {@link StandardGameView} instance with the settings of a builder.
     *
     * @param builder the builder
     * @throws IllegalStateException if the game has no map
     */
    protected StandardGameView(@NotNull Builder builder) {
        Game game = builder.game;
        int unitCapacity = game.getPool(Unit.KIND).getCapacity();
        AnimationSystem animation = game.findSystem(AnimationSystem.KEY);

        this.game    = game;
        this.terrain = game.getTerrain();

        this.localPlayer   = builder.localPlayer;
        this.resourceKinds = builder.resourceKinds;

        this.viewedPlayer = builder.localPlayer;

        this.players     = createPlayers(game);
        this.playerViews = createPlayerViews(game, builder.teamColors);

        this.facets    = builder.facets.toArray(new ViewFacet<?>[0]);
        this.factories = builder.factories.toArray(new UnitFacetFactory<?>[0]);

        this.spatialIndex = game.getSystem(SpatialIndex.KEY);
        this.foundUnits   = new UnitList(unitCapacity + 1);

        this.unitViews = new StandardUnitView[unitCapacity + 1];

        this.units    = new ArrayList<>();
        this.unitList = Collections.unmodifiableList(this.units);

        this.dyingUnits    = new ArrayList<>();
        this.dyingUnitList = Collections.unmodifiableList(this.dyingUnits);

        this.projectileMotion  = game.getSystem(ProjectileSystem.KEY).findMotionState();
        this.projectileVisuals = animation != null ? animation.findVisuals(Projectile.KIND) : null;

        this.projectileViews = new StandardProjectileView[game.getPool(Projectile.KIND).getCapacity() + 1];

        this.projectiles    = new ArrayList<>();
        this.projectileList = Collections.unmodifiableList(this.projectiles);
    }

    /**
     * @return the game time in ticks
     */
    @Override
    public int getGameTime() {
        return this.game.getClock().getGameTime();
    }

    /**
     * @return the players of the game in slot order
     */
    @Override
    public @NotNull List<@NotNull Player> getPlayers() {
        return this.players;
    }

    /**
     * @return the player this client plays, or {@code null} for an observer or a replay viewer
     */
    @Override
    public @Nullable Player findLocalPlayer() {
        return this.localPlayer;
    }

    /**
     * Finds the player whose sight the client shows: the fog, the minimap, the drawn and picked units and the HUD's resources follow it. It
     * starts as the local player.
     *
     * @return the viewed player, or {@code null} to show everything without fog
     */
    @Override
    public @Nullable Player findViewedPlayer() {
        return this.viewedPlayer;
    }

    /**
     * Sets the player whose sight the client shows, for example the player a replay's viewer follows. The local player stays the same.
     *
     * @param player the player, or {@code null} to show everything without fog
     */
    @Override
    public void setViewedPlayer(@Nullable Player player) {
        this.viewedPlayer = player;
    }

    /**
     * Returns the presentation of a player: faction, team, colour and controller.
     *
     * @param player the player
     * @return the player's view
     */
    @Override
    public @NotNull PlayerView getPlayerView(@NotNull Player player) {
        return this.playerViews[player.getIndex()];
    }

    /**
     * @return the relations of the players: allies, enemies and shared vision
     */
    @Override
    public @NotNull PlayerRelations getRelations() {
        return this.game.getRelations();
    }

    /**
     * Returns the terrain of the game. It changes while the game runs ({@link GameTerrain#addListener}); its map terrain is the map as loaded
     * ({@link GameTerrain#getMapTerrain()}).
     *
     * @return the terrain of the game
     */
    @Override
    public @NotNull GameTerrain getTerrain() {
        return this.terrain;
    }

    /**
     * Finds the rules of where buildings may stand.
     *
     * @return the placement rules of the game's construction system, or {@code null} if the game has none
     */
    @Override
    public @Nullable PlacementRules findPlacementRules() {
        ConstructionSystem construction = this.game.findSystem(ConstructionSystem.KEY);

        return construction != null ? construction.getPlacementRules() : null;
    }

    /**
     * Returns the units of the game in pool order. The view refills the same list at the next call.
     *
     * @return the units at the time of the call, a read-only list
     */
    @Override
    public @NotNull List<@NotNull Unit> getUnits() {
        EntityPool<Unit> pool = this.game.getPool(Unit.KIND);

        this.units.clear();

        for (Unit unit = pool.findFirstUsed(); unit != null; unit = pool.findNextUsed(unit)) {
            this.units.add(unit);
        }

        return this.unitList;
    }

    /**
     * Returns the dying units, the retired slots of the unit pool ({@link EntityPool#findFirstRetired()}), in the order they died. They keep their
     * owner, type, position and visual until their slot is freed, are not among {@link #getUnits()} and are never found by {@link #findUnits} or
     * {@link #findUnitAt}. The view refills the same list at the next call.
     *
     * @return the dying units at the time of the call, a read-only list
     */
    @Override
    public @NotNull List<@NotNull Unit> getDyingUnits() {
        EntityPool<Unit> pool = this.game.getPool(Unit.KIND);

        this.dyingUnits.clear();

        for (Unit unit = pool.findFirstRetired(); unit != null; unit = pool.findNextRetired(unit)) {
            this.dyingUnits.add(unit);
        }

        return this.dyingUnitList;
    }

    /**
     * Returns the read-only state of a unit: the view of its pool slot, created on first use.
     *
     * @param unit the unit
     * @return the unit's view
     */
    @Override
    public @NotNull UnitView getUnitView(@NotNull Unit unit) {
        int index = unit.getIndex();

        if (index >= this.unitViews.length) {
            this.unitViews = Arrays.copyOf(this.unitViews, Math.max(index, this.game.getPool(Unit.KIND).getCapacity()) + 1);
        }

        StandardUnitView view = this.unitViews[index];

        if (view == null || view.getUnit() != unit) {
            view = new StandardUnitView(this.game, unit, this.facets, this.factories);

            this.unitViews[index] = view;
        }

        return view;
    }

    /**
     * Returns the projectiles in flight in pool order. The view refills the same list at the next call.
     * <p>
     * The list is empty if the projectile system gives no motion state ({@link ProjectileSystem#findMotionState()} is {@code null}).
     *
     * @return the projectiles at the time of the call, a read-only list
     */
    @Override
    public @NotNull List<@NotNull ProjectileView> getProjectiles() {
        EntityPool<Projectile> pool = this.game.getPool(Projectile.KIND);
        MotionState motion = this.projectileMotion;

        this.projectiles.clear();

        if (motion == null) {
            return this.projectileList;
        }

        if (pool.getCapacity() >= this.projectileViews.length) {
            this.projectileViews = Arrays.copyOf(this.projectileViews, pool.getCapacity() + 1);
        }

        for (Projectile projectile = pool.findFirstUsed(); projectile != null; projectile = pool.findNextUsed(projectile)) {
            int index = projectile.getIndex();
            StandardProjectileView view = this.projectileViews[index];

            if (view == null || view.getProjectile() != projectile) {
                view = new StandardProjectileView(pool, motion, this.projectileVisuals, projectile);

                this.projectileViews[index] = view;
            }

            this.projectiles.add(view);
        }

        return this.projectileList;
    }

    /**
     * Finds the placed units whose bounds overlap a world rectangle, edges inclusive, through the game's spatial index, in its order.
     *
     * @param left   the left edge
     * @param top    the top edge
     * @param right  the right edge
     * @param bottom the bottom edge
     * @param result the collection the found units are added to
     */
    @Override
    public void findUnits(int left, int top, int right, int bottom, @NotNull Collection<@NotNull Unit> result) {
        UnitList found = this.foundUnits;

        found.ensureCapacity(this.game.getPool(Unit.KIND).getCapacity() + 1);
        this.spatialIndex.findInRectangle(left, top, right, bottom, UnitFilter.ANY, found);

        for (int index = 0; index < found.size(); index++) {
            result.add(found.get(index));
        }
    }

    /**
     * Finds the placed unit whose bounds hold a world position and whose bottom edge is lowest, the first in pool order among equals.
     *
     * @param x the world x
     * @param y the world y
     * @return the unit, or {@code null} if no unit holds the position
     */
    @Override
    public @Nullable Unit findUnitAt(int x, int y) {
        UnitList found = this.foundUnits;
        Unit shown = null;
        int shownBottom = Integer.MIN_VALUE;

        found.ensureCapacity(this.game.getPool(Unit.KIND).getCapacity() + 1);
        this.spatialIndex.findInRectangle(x, y, x, y, UnitFilter.ANY, found);

        for (int index = 0; index < found.size(); index++) {
            Unit unit = found.get(index);
            int bottom = this.game.getUnitBounds().getBottom(unit);

            if (shown == null || bottom > shownBottom || bottom == shownBottom && unit.getIndex() < shown.getIndex()) {
                shown       = unit;
                shownBottom = bottom;
            }
        }

        return shown;
    }

    /**
     * Checks whether a player currently sees a world position.
     *
     * @param player the player
     * @param x      the world x
     * @param y      the world y
     * @return {@code true} if the player sees the position, {@code false} otherwise
     */
    @Override
    public boolean isVisible(@NotNull Player player, int x, int y) {
        return this.game.getSystem(VisibilitySystem.KEY).isVisible(player, x, y);
    }

    /**
     * Checks whether a player has ever seen a world position.
     *
     * @param player the player
     * @param x      the world x
     * @param y      the world y
     * @return {@code true} if the position is explored, {@code false} otherwise
     */
    @Override
    public boolean isExplored(@NotNull Player player, int x, int y) {
        return this.game.getSystem(VisibilitySystem.KEY).isExplored(player, x, y);
    }

    /**
     * Checks whether a player sees a unit.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the player sees the unit, {@code false} otherwise
     */
    @Override
    public boolean isUnitVisible(@NotNull Player player, @NotNull Unit unit) {
        return this.game.getSystem(VisibilitySystem.KEY).isUnitVisible(player, unit);
    }

    /**
     * @return the resource kinds the resource bar shows, in their order
     */
    @Override
    public @NotNull List<@NotNull ResourceKind> getResourceKinds() {
        return this.resourceKinds;
    }

    /**
     * Returns the amount of a resource a player holds.
     *
     * @param player       the player
     * @param resourceKind the resource kind
     * @return the amount
     */
    @Override
    public int getResourceAmount(@NotNull Player player, @NotNull ResourceKind resourceKind) {
        return this.game.getSystem(EconomySystem.KEY).getAmount(player, resourceKind);
    }

    /**
     * @return the capacity kinds the resource bar shows, in content order
     */
    @Override
    public @NotNull List<@NotNull CapacityKind> getCapacityKinds() {
        return this.game.getContent().getDefinition().getTypes(CapacityKind.KIND).getTypes();
    }

    /**
     * Returns the capacity of a kind a player's units use, for the player's faction if the kind counts per faction.
     *
     * @param player the player
     * @param kind   the capacity kind
     * @return the used capacity
     */
    @Override
    public int getCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind) {
        return this.game.getSystem(EconomySystem.KEY).getCapacityUsed(player, kind, this.getPlayerView(player).findFaction());
    }

    /**
     * Returns the capacity of a kind a player's units provide, for the player's faction if the kind counts per faction.
     *
     * @param player the player
     * @param kind   the capacity kind
     * @return the provided capacity
     */
    @Override
    public int getCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind) {
        return this.game.getSystem(EconomySystem.KEY).getCapacityProvided(player, kind, this.getPlayerView(player).findFaction());
    }
}
