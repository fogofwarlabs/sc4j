package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Builds the buildings of a computer player by simple rules: the engine default {@link BuildStrategy}. With a base, it builds the capacity
 * provider if the free capacity of a kind it provides is below the margin ({@link ComputerSettings#getCapacityMargin()}) and none is being
 * built, then one building of each production type the player has none of, in content order, until the player has the target number of
 * production buildings ({@link ComputerSettings#getProductionBuildingTarget()}). Without a base it does nothing.
 * <p>
 * A building is ordered from the player's first worker in pool order that is not building and may build it
 * ({@link PlayerActions#checkConstruction}), at the first free site around the base ({@link #findBuildSite}).
 */
public final class StandardBuildStrategy implements BuildStrategy {
    /**
     * The distance in rings from the base at which the building search starts.
     */
    private static final int FIRST_BUILD_RING = 2;
    /**
     * The divisor that gives the half of a size.
     */
    private static final int HALF = 2;
    /**
     * The lattice the build site search walks in a game without a map, scaled to the site step of the placement rules.
     */
    private static final @NotNull GridTopology PLAIN_LATTICE = new SquareGridTopology(1, 1, 1);

    private final @NotNull MutablePoint site;

    /**
     * Creates a {@link StandardBuildStrategy} instance; it keeps no state between decisions.
     */
    public StandardBuildStrategy() {
        this.site = new MutablePoint();
    }


    /**
     * Makes this strategy's part of one decision of the computer player.
     * <p>
     * Builds the capacity provider and the production buildings.
     *
     * @param context what the computer player knows and acts through, refreshed for this decision
     */
    @Override
    public void decide(@NotNull ComputerContext context) {
        Unit base = context.getBase();

        if (base == null) {
            return;
        }

        this.buildCapacityProvider(context, base);
        this.buildProduction(context, base);
    }

    /**
     * Finds a free site for a building around a base. The search walks the rings of the map's topology around the base
     * ({@link GridTopology#getRingColumn}) from ring {@value #FIRST_BUILD_RING} up to the build radius, one map cell apart; a game without a map
     * walks a square lattice of the site step ({@link PlacementRules#getSiteStep}). A site is free if the placement rules take the building there
     * ({@link PlacementRules#checkSite}), it keeps the building spacing from every other building and the resource clearance from every resource
     * container, and lies farther from the container nearest to the base than the base itself.
     *
     * @param context what the computer player knows and acts through
     * @param type    the building type
     * @param base    the base
     * @param site    receives the site
     * @return {@code true} if a site was found and written, {@code false} otherwise
     */
    public boolean findBuildSite(@NotNull ComputerContext context, @NotNull UnitType type, @NotNull Unit base, @NotNull MutablePoint site) {
        PlacementRules rules = context.getConstruction().getPlacementRules();
        MapModel map = context.getGame().findMap();
        GridTopology lattice = map != null ? map.getTopology() : PLAIN_LATTICE;
        int stepX = map != null ? lattice.getCellWidth() : rules.getSiteStep(type);
        int stepY = map != null ? lattice.getCellHeight() : rules.getSiteStep(type);
        ComputerSettings settings = context.getSettings();
        Unit container = context.getHarvest().findResourceContainer(null, base.getPositionX(), base.getPositionY(),
                                                                    settings.getResourceSearchRange());

        for (int ring = FIRST_BUILD_RING; ring <= settings.getBuildRadius(); ring++) {
            for (int cell = 0; cell < lattice.getRingCellCount(ring); cell++) {
                int column = lattice.getRingColumn(0, 0, ring, cell);
                int row = lattice.getRingRow(0, 0, ring, cell);
                int x = base.getPositionX() + (lattice.getCenterX(column, row) - lattice.getCenterX(0, 0)) * stepX / lattice.getCellWidth();
                int y = base.getPositionY() + (lattice.getCenterY(column, row) - lattice.getCenterY(0, 0)) * stepY / lattice.getCellHeight();

                if (isGoodSite(context, rules, type, base, container, x, y)) {
                    site.set(x, y);

                    return true;
                }
            }
        }

        return false;
    }

    private static boolean isGoodSite(@NotNull ComputerContext context, @NotNull PlacementRules rules, @NotNull UnitType type, @NotNull Unit base,
                                      @Nullable Unit container, int x, int y) {
        if (!rules.checkSite(type, x, y).isPlaceable()) {
            return false;
        }

        if (container != null && IntegerMathUtils.getSquaredDistance(x, y, container.getPositionX(), container.getPositionY()) <=
                                 IntegerMathUtils.getSquaredDistance(base.getPositionX(), base.getPositionY(),
                                                                     container.getPositionX(), container.getPositionY())) {
            return false;
        }

        Game game = context.getGame();
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        TypeTable<UnitType> table = context.getUnitTypes();
        ComputerSettings settings = context.getSettings();
        long clearance = settings.getResourceClearance();

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            UnitType unitType = unit.getType();

            if (unitType == null) {
                continue;
            }

            if (table.has(UnitProperties.TAGS, unitType, UnitTag.RESOURCE_CONTAINER) &&
                IntegerMathUtils.getSquaredDistance(x, y, unit.getPositionX(), unit.getPositionY()) <= clearance * clearance) {
                return false;
            }

            if (table.has(UnitProperties.TAGS, unitType, UnitTag.STRUCTURE) &&
                Math.abs(x - unit.getPositionX()) < (rules.getFootprintWidth(type) + rules.getFootprintWidth(unitType)) / HALF +
                                                    settings.getBuildingSpacing() &&
                Math.abs(y - unit.getPositionY()) < (rules.getFootprintHeight(type) + rules.getFootprintHeight(unitType)) / HALF +
                                                    settings.getBuildingSpacing()) {
                return false;
            }
        }

        return true;
    }

    private static boolean isPlanned(@NotNull ComputerContext context, @NotNull UnitType type) {
        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() != context.getPlayer()) {
                continue;
            }

            if (unit.getType() == type && unit.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION ||
                context.getConstruction().getConstructionType(unit) == type) {
                return true;
            }
        }

        return false;
    }

    private void buildCapacityProvider(@NotNull ComputerContext context, @NotNull Unit base) {
        UnitType provider = context.getCapacityProviderType();
        Player player = context.getPlayer();

        if (provider == null || isPlanned(context, provider)) {
            return;
        }

        for (CapacityKind kind : context.getCapacityKinds()) {
            int free = context.getEconomy().getCapacityProvided(player, kind, context.getFaction()) -
                       context.getEconomy().getCapacityUsed(player, kind, context.getFaction());

            if (context.getUnitTypes().get(UnitProperties.CAPACITY_PROVIDED, provider, kind) > 0 &&
                free < context.getSettings().getCapacityMargin()) {
                this.build(context, provider, base);

                return;
            }
        }
    }

    private void buildProduction(@NotNull ComputerContext context, @NotNull Unit base) {
        int built = 0;

        for (UnitType type : context.getProductionTypes()) {
            built += context.getCount(type);
        }

        for (UnitType type : context.getProductionTypes()) {
            if (built >= context.getSettings().getProductionBuildingTarget()) {
                return;
            }

            if (context.getCount(type) == 0 && this.build(context, type, base)) {
                built++;
            }
        }
    }

    /**
     * Orders a building from the player's first worker in pool order that is not building and may build it, at the first free site around the
     * base.
     *
     * @return {@code true} if a worker got the order, {@code false} otherwise
     */
    private boolean build(@NotNull ComputerContext context, @NotNull UnitType type, @NotNull Unit base) {
        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        Player player = context.getPlayer();
        MutablePoint buildSite = this.site;

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() != player || unit.getType() != context.getWorkerType() ||
                context.getConstruction().getConstructionType(unit) != null ||
                !context.getActions().checkConstruction(context.getRequest(), unit, type).isAllowed()) {
                continue;
            }

            if (!this.findBuildSite(context, type, base, buildSite) ||
                !context.getActions().build(context.getRequest(), unit, type, buildSite.getX(), buildSite.getY()).isAllowed()) {
                return false;
            }

            context.addCount(type);

            return true;
        }

        return false;
    }
}
