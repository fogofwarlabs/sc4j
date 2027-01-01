package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Implements {@link ConstructionSystem} for a game without construction: no worker constructs, every construction is
 * {@link ActionVerdict#UNSUPPORTED} and the placement rules take no site. Keeps no state and places no building; its phase does nothing.
 */
public final class NoConstruction implements ConstructionSystem, TickPhase {
    /**
     * Implements {@link PlacementRules} that take no building: a footprint is one world unit and no unit blocks.
     */
    private static final class NoSites implements PlacementRules {
        /**
         * Returns the width of a building's footprint.
         *
         * @param type the building type
         * @return {@code 1}: no building is placed
         */
        @Override
        public int getFootprintWidth(@NotNull UnitType type) {
            return 1;
        }

        /**
         * Returns the height of a building's footprint.
         *
         * @param type the building type
         * @return {@code 1}: no building is placed
         */
        @Override
        public int getFootprintHeight(@NotNull UnitType type) {
            return 1;
        }

        /**
         * Returns the distance between two neighbouring sites of a building type that a site search tries.
         *
         * @param type the building type
         * @return {@code 1}: no building is placed
         */
        @Override
        public int getSiteStep(@NotNull UnitType type) {
            return 1;
        }

        /**
         * Checks whether a unit keeps a building from being placed over it.
         *
         * @param unit the unit
         * @return {@code false}: no building is placed
         */
        @Override
        public boolean isPlacementBlocker(@NotNull Unit unit) {
            return false;
        }

        /**
         * Returns the grid whose cells a building's footprint covers and on which sites line up.
         *
         * @return {@code null}: no site takes a building
         */
        @Override
        public @Nullable GridTopology findSiteGrid() {
            return null;
        }


        /**
         * Checks whether a site takes a building that a builder places, as a viewer knows it: the terrain under its footprint and the units on
         * it that the viewer sees, the builder only when it stays where it stands.
         *
         * @param builder the unit that places the building, or {@code null} for a site without builder
         * @param type    the building type
         * @param x       the x coordinate of the site's center
         * @param y       the y coordinate of the site's center
         * @param viewer  the player whose view counts, or {@code null} for every unit
         * @return {@link ActionVerdict#NOT_BUILDABLE}: no site takes a building
         */
        @Override
        public @NotNull ActionVerdict checkSite(@Nullable Unit builder, @NotNull UnitType type, int x, int y, @Nullable Player viewer) {
            return ActionVerdict.NOT_BUILDABLE;
        }

        /**
         * Checks one cell of the site grid under the footprint of a building that a builder places, as a viewer knows it: the cell's terrain
         * and the units the viewer sees on the part of the footprint the cell covers, the builder only when it stays where it stands. The site
         * takes the building when it takes the footprint and every covered cell is placeable.
         *
         * @param builder the unit that places the building, or {@code null} for a site without builder
         * @param type    the building type
         * @param x       the x coordinate of the site's center
         * @param y       the y coordinate of the site's center
         * @param column  the column of the cell on the site grid ({@link #findSiteGrid})
         * @param row     the row of the cell on the site grid
         * @param viewer  the player whose view counts, or {@code null} for every unit
         * @return {@link ActionVerdict#NOT_BUILDABLE}: no site takes a building
         */
        @Override
        public @NotNull ActionVerdict checkCell(@Nullable Unit builder, @NotNull UnitType type, int x, int y, int column, int row,
                                                @Nullable Player viewer) {
            return ActionVerdict.NOT_BUILDABLE;
        }
    }

    private final @NotNull PlacementRules placementRules;

    /**
     * Creates a {@link NoConstruction} instance.
     */
    public NoConstruction() {
        this.placementRules = new NoSites();
    }

    /**
     * @return the rules of where buildings may stand, which take no site
     */
    @Override
    public @NotNull PlacementRules getPlacementRules() {
        return this.placementRules;
    }

    /**
     * Finds the building type of a worker's current construction order.
     *
     * @param worker the worker
     * @return {@code null}: no worker constructs
     */
    @Override
    public @Nullable UnitType findConstructionType(@NotNull Unit worker) {
        return null;
    }

    /**
     * Changes the building type of a worker's current construction order.
     * <p>
     * Does nothing: no worker constructs.
     *
     * @param worker the worker
     * @param type   the building type
     */
    @Override
    public void setConstructionType(@NotNull Unit worker, @NotNull UnitType type) {
    }

    /**
     * Returns the building a worker constructs.
     *
     * @param worker the worker
     * @return {@code null}: no worker constructs
     */
    @Override
    public @Nullable Unit findConstructedBuilding(@NotNull Unit worker) {
        return null;
    }

    /**
     * Returns the ticks a building under construction still needs.
     *
     * @param building the building
     * @return {@code 0}: no building is under construction here
     */
    @Override
    public int getConstructionRemainingTime(@NotNull Unit building) {
        return 0;
    }

    /**
     * Sets the ticks a building under construction still needs.
     * <p>
     * Does nothing: no building is under construction here.
     *
     * @param building the building
     * @param time     the remaining ticks, {@code 1} or more
     */
    @Override
    public void setConstructionRemainingTime(@NotNull Unit building, int time) {
    }

    /**
     * Returns the total ticks of the construction of a building.
     *
     * @param building the building
     * @return {@code 0}: no building is under construction here
     */
    @Override
    public int getConstructionTotalTime(@NotNull Unit building) {
        return 0;
    }

    /**
     * Returns what constructing a building type costs.
     *
     * @param type the building type
     * @return {@link ResourceCost#NONE}: nothing is constructed
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        return ResourceCost.NONE;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Checks whether a worker may construct a building type for its owner, wherever its site is, by the rules {@link #orderConstruction} applies.
     *
     * @param worker the worker
     * @param type   the building type
     * @return {@link ActionVerdict#UNSUPPORTED}: no worker constructs
     */
    @Override
    public @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks whether a worker may construct a building type at a site: {@link #checkConstruction(Unit, UnitType)}, then the site by the placement
     * rules with the worker as builder, as the placement of the building checks it ({@link #placeBuilding}).
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#UNSUPPORTED}: no worker constructs
     */
    @Override
    public @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks whether a worker is close enough to a building site to place the building.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @param reach  the largest distance in world units between the worker and the footprint
     * @return {@code false}: no worker places a building
     */
    @Override
    public boolean isNearSite(@NotNull Unit worker, @NotNull UnitType type, int x, int y, int reach) {
        return false;
    }

    /**
     * Orders a worker to construct a building at a site after checking it ({@link #checkConstruction(Unit, UnitType, int, int)}). The worker
     * goes there and places the building; the cost is spent at the placement. The build order is issued with the request and the building type
     * as target operand, in place of the worker's orders or queued after them. A preview request ({@link ActionRequest#isPreview()}) is only
     * checked and changes nothing.
     * <p>
     * The build order is the order the request asks for or, without one, the order the system chooses. The system gives the worker that order
     * or refuses it.
     *
     * @param request   the request of the order: the issuing player, the command that carries it and whether it is a preview
     * @param worker    the worker
     * @param type      the building type
     * @param x         the x coordinate of the site's center
     * @param y         the y coordinate of the site's center
     * @param orderType the order the request asks the worker to construct with, or {@code null} for the order the system chooses
     * @param queued    whether the order is appended after the worker's orders instead of replacing them
     * @return {@link ActionVerdict#UNSUPPORTED}: no worker constructs
     */
    @Override
    public @NotNull ActionVerdict orderConstruction(@NotNull ActionRequest request,
                                                    @NotNull Unit worker, @NotNull UnitType type, int x, int y,
                                                    @Nullable OrderType orderType, boolean queued) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Places a building under construction for a worker's owner at a site after checking it and spending its cost.
     *
     * @param worker the worker, the actor of the check
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@code null}: no building is placed
     */
    @Override
    public @Nullable Unit placeBuilding(@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return null;
    }

    /**
     * Makes a worker the builder of a building it placed.
     * <p>
     * Does nothing: no worker constructs.
     *
     * @param worker   the worker
     * @param building the building
     */
    @Override
    public void attachBuilder(@NotNull Unit worker, @NotNull Unit building) {
    }

    /**
     * Ends a worker's part in the building it constructs.
     * <p>
     * Does nothing: no worker constructs.
     *
     * @param worker the worker
     */
    @Override
    public void detachBuilder(@NotNull Unit worker) {
    }

    /**
     * Cancels the construction of a building under construction: the owner gets a share of its cost back and the building leaves the game.
     *
     * @param building the building
     * @return {@code false}: no building is under construction here
     */
    @Override
    public boolean cancelConstruction(@NotNull Unit building) {
        return false;
    }

    /**
     * Cancels the construction of a building for the request of an action
     * ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions#cancelConstruction}), which has checked that the request's player owns the
     * building. A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose construction rules
     * depend on the command that carries the request overrides this method.
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param building the building
     * @return {@link ActionVerdict#INVALID_TARGET}: no building is under construction here
     */
    @Override
    public @NotNull ActionVerdict cancelConstruction(@NotNull ActionRequest request, @NotNull Unit building) {
        return ActionVerdict.INVALID_TARGET;
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Does nothing.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}
