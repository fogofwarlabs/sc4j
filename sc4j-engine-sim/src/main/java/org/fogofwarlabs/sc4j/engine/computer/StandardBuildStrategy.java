package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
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
import org.fogofwarlabs.sc4j.engine.production.Transformation;
import org.fogofwarlabs.sc4j.engine.production.TransformationSystem;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Builds the buildings of a computer player by simple rules: the engine default {@link BuildStrategy}. With a base, it builds the capacity
 * provider if the free capacity of a kind it provides is below the margin ({@link ComputerSettings#getCapacityMargin()}), the provided capacity
 * is below its limit ({@link EconomySystem#getCapacityLimit}) and none is being built, then one building of each production type the player
 * has none of, in content order, until the player has the target number of production buildings
 * ({@link ComputerSettings#getProductionBuildingTarget()}). Without a base it does nothing.
 * <p>
 * A building is ordered from the player's units on the map in pool order that construct its type ({@link PlayerActions#getConstructionOffers}),
 * are not building and may build it ({@link PlayerActions#checkConstruction}), at the free sites around the base for that builder
 * ({@link #findBuildSite(ComputerContext, UnitType, Unit, Unit, MutablePoint)}) in search order: a refused order tries the next site, then the
 * next builder. Without a builder, the first of the player's units on the map in pool order, other than the base, whose type lists a
 * transformation into the building type ({@link PlayerActions#getTransformationOffers}) and that may start it transforms in place
 * ({@link PlayerActions#transform}).
 */
public class StandardBuildStrategy implements BuildStrategy {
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
        Unit base = context.findBase();

        if (base == null) {
            return;
        }

        this.buildCapacityProvider(context, base);
        this.buildProduction(context, base);
    }

    /**
     * Finds a free site for a building around a base, without builder
     * ({@link #findBuildSite(ComputerContext, UnitType, Unit, Unit, MutablePoint)}).
     *
     * @param context what the computer player knows and acts through
     * @param type    the building type
     * @param base    the base
     * @param site    receives the site
     * @return {@code true} if a site was found and written, {@code false} otherwise
     */
    public boolean findBuildSite(@NotNull ComputerContext context, @NotNull UnitType type, @NotNull Unit base, @NotNull MutablePoint site) {
        return this.findBuildSite(context, type, base, null, site);
    }

    /**
     * Finds a free site for a building that a builder places around a base. The search walks the rings of the map's topology around the base
     * ({@link GridTopology#getRingColumn}) from ring {@value #FIRST_BUILD_RING} up to the build radius, one map cell apart; a game without a map
     * walks a square lattice of the site step ({@link PlacementRules#getSiteStep}). A site is free if the placement rules take the building there
     * with the builder ({@link PlacementRules#checkSite(Unit, UnitType, int, int, Player)}), it keeps the building spacing from every other
     * building and the resource clearance from every resource container, and lies farther from the container nearest to the base than the base
     * itself.
     *
     * @param context what the computer player knows and acts through
     * @param type    the building type
     * @param base    the base
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param site    receives the site
     * @return {@code true} if a site was found and written, {@code false} otherwise
     */
    public boolean findBuildSite(@NotNull ComputerContext context, @NotNull UnitType type, @NotNull Unit base, @Nullable Unit builder,
                                 @NotNull MutablePoint site) {
        return this.findSite(context, type, base, builder, 0, site) >= 0;
    }

    private static boolean isGoodSite(@NotNull ComputerContext context, @NotNull PlacementRules rules, @NotNull UnitType type, @NotNull Unit base,
                                      @Nullable Unit builder, @Nullable Unit container, int x, int y) {
        if (!rules.checkSite(builder, type, x, y, null).isAllowed()) {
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

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            UnitType unitType = unit.findType();

            if (unitType == null || !unit.isInWorld()) {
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

    private static boolean isTransformationOffered(@NotNull List<@NotNull Transformation> offers, @NotNull UnitType type) {
        for (int index = 0; index < offers.size(); index++) {
            if (offers.get(index).getTarget() == type) {
                return true;
            }
        }

        return false;
    }

    private static boolean isPlanned(@NotNull ComputerContext context, @NotNull UnitType type) {
        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        TransformationSystem transformations = context.getGame().findSystem(TransformationSystem.KEY);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (unit.findOwner() != context.getPlayer() || !unit.isInWorld()) {
                continue;
            }

            if (unit.findType() == type && unit.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION ||
                context.getConstruction().findConstructionType(unit) == type) {
                return true;
            }

            Transformation transformation = transformations != null ? transformations.findRunningTransformation(unit) : null;

            if (transformation != null && transformation.getTarget() == type) {
                return true;
            }
        }

        return false;
    }

    private void buildCapacityProvider(@NotNull ComputerContext context, @NotNull Unit base) {
        UnitType provider = context.findCapacityProviderType();
        Player player = context.getPlayer();

        if (provider == null || isPlanned(context, provider)) {
            return;
        }

        for (CapacityKind kind : context.getCapacityKinds()) {
            int provided = context.getEconomy().getCapacityProvided(player, kind, context.findFaction());
            int free = provided - context.getEconomy().getCapacityUsed(player, kind, context.findFaction());

            if (context.getUnitTypes().get(UnitProperties.CAPACITY_PROVIDED, provider, kind) > 0 &&
                provided < context.getEconomy().getCapacityLimit(player, kind, context.findFaction()) &&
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
     * Orders a building from the player's units on the map in pool order that construct its type, are not building and may build it, at the free
     * sites around the base for that builder in search order. A refused order tries the next site, then the next builder; a builder that finds
     * no free site passes to the next builder. Without a builder, a unit transforms into the building ({@link #transform}).
     *
     * @return {@code true} if a unit got the order or started the transformation, {@code false} otherwise
     */
    private boolean build(@NotNull ComputerContext context, @NotNull UnitType type, @NotNull Unit base) {
        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        PlayerActions actions = context.getActions();
        Player player = context.getPlayer();
        MutablePoint buildSite = this.site;

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (unit.findOwner() != player || !unit.isInWorld() || !actions.getConstructionOffers(unit).contains(type) ||
                context.getConstruction().findConstructionType(unit) != null ||
                !actions.checkConstruction(context.getRequest(), unit, type).isAllowed()) {
                continue;
            }

            int candidate = this.findSite(context, type, base, unit, 0, buildSite);

            while (candidate >= 0) {
                if (actions.build(context.getRequest(), unit, type, buildSite.getX(), buildSite.getY()).isAllowed()) {
                    context.addCount(type);

                    return true;
                }

                candidate = this.findSite(context, type, base, unit, candidate + 1, buildSite);
            }
        }

        return this.transform(context, type, base);
    }

    /**
     * Transforms in place the first of the player's units on the map in pool order, other than the base, whose type lists a transformation into
     * a building type and that may start it.
     *
     * @return {@code true} if a unit started the transformation, {@code false} otherwise
     */
    private boolean transform(@NotNull ComputerContext context, @NotNull UnitType type, @NotNull Unit base) {
        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        PlayerActions actions = context.getActions();
        Player player = context.getPlayer();

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (unit.findOwner() != player || unit == base || !unit.isInWorld() ||
                !isTransformationOffered(actions.getTransformationOffers(unit), type)) {
                continue;
            }

            if (actions.transform(context.getRequest(), unit, type).isAllowed()) {
                context.addCount(type);

                return true;
            }
        }

        return false;
    }

    /**
     * Walks the sites of {@link #findBuildSite(ComputerContext, UnitType, Unit, Unit, MutablePoint)} in search order from a candidate number
     * on and writes the first free one.
     *
     * @param first the number of the first candidate site to check, counted in search order from {@code 0}
     * @return the number of the written site, or {@code -1} if no free site was found
     */
    private int findSite(@NotNull ComputerContext context, @NotNull UnitType type, @NotNull Unit base, @Nullable Unit builder, int first,
                         @NotNull MutablePoint site) {
        PlacementRules rules = context.getConstruction().getPlacementRules();
        MapModel map = context.getGame().findMap();
        GridTopology lattice = map != null ? map.getTopology() : PLAIN_LATTICE;
        int stepX = map != null ? lattice.getCellWidth() : rules.getSiteStep(type);
        int stepY = map != null ? lattice.getCellHeight() : rules.getSiteStep(type);
        ComputerSettings settings = context.getSettings();
        Unit container = context.getHarvest().findResourceContainer(null, base.getPositionX(), base.getPositionY(),
                                                                    settings.getResourceSearchRange(), UnitFilter.ANY);
        int candidate = 0;

        for (int ring = FIRST_BUILD_RING; ring <= settings.getBuildRadius(); ring++) {
            for (int cell = 0; cell < lattice.getRingCellCount(ring); cell++, candidate++) {
                if (candidate < first) {
                    continue;
                }

                int column = lattice.getRingColumn(0, 0, ring, cell);
                int row = lattice.getRingRow(0, 0, ring, cell);
                int x = base.getPositionX() + (lattice.getCenterX(column, row) - lattice.getCenterX(0, 0)) * stepX / lattice.getCellWidth();
                int y = base.getPositionY() + (lattice.getCenterY(column, row) - lattice.getCenterY(0, 0)) * stepY / lattice.getCellHeight();

                if (isGoodSite(context, rules, type, base, builder, container, x, y)) {
                    site.set(x, y);

                    return candidate;
                }
            }
        }

        return -1;
    }
}
