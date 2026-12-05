package org.fogofwarlabs.sc4j.engine.client.view;

import org.jetbrains.annotations.NotNull;

/**
 * Names the engine facets of the unit views. A {@link StandardGameView} gives each of them by default through the interfaces of the game's
 * systems: combat ({@link org.fogofwarlabs.sc4j.engine.combat.CombatSystem}), production
 * ({@link org.fogofwarlabs.sc4j.engine.production.ProductionSystem}), research ({@link org.fogofwarlabs.sc4j.engine.production.ResearchSystem}),
 * construction ({@link org.fogofwarlabs.sc4j.engine.production.ConstructionSystem}), rally points
 * ({@link org.fogofwarlabs.sc4j.engine.production.RallyPoints}) and resources ({@link org.fogofwarlabs.sc4j.engine.economy.HarvestSystem}); a game
 * replaces the factory of a facet or adds its own facets ({@link StandardGameView.Builder#setFacet}).
 */
public final class UnitFacets {
    /**
     * The combat facet: hit points, damage layers, armour, weapon damage, kills and attacking.
     */
    public static final @NotNull ViewFacet<CombatView> COMBAT = ViewFacet.of("combat", CombatView.class);
    /**
     * The production facet: the production queue.
     */
    public static final @NotNull ViewFacet<ProductionView> PRODUCTION = ViewFacet.of("production", ProductionView.class);
    /**
     * The research facet: the tech or upgrade in research.
     */
    public static final @NotNull ViewFacet<ResearchView> RESEARCH = ViewFacet.of("research", ResearchView.class);
    /**
     * The construction facet: the progress of a building under construction.
     */
    public static final @NotNull ViewFacet<ConstructionView> CONSTRUCTION = ViewFacet.of("construction", ConstructionView.class);
    /**
     * The rally point facet: where a producer sends the units it makes.
     */
    public static final @NotNull ViewFacet<RallyPointView> RALLY_POINT = ViewFacet.of("rally-point", RallyPointView.class);
    /**
     * The resource facet: the resources a container holds or a worker carries.
     */
    public static final @NotNull ViewFacet<ResourceView> RESOURCES = ViewFacet.of("resources", ResourceView.class);

    /**
     * Adds the engine default factory of every engine facet to a game view builder.
     *
     * @param builder the builder
     */
    static void addStandardFacets(@NotNull StandardGameView.Builder builder) {
        builder.setFacet(COMBAT, StandardCombatView::create);
        builder.setFacet(PRODUCTION, StandardProductionView::create);
        builder.setFacet(RESEARCH, StandardResearchView::create);
        builder.setFacet(CONSTRUCTION, StandardConstructionView::create);
        builder.setFacet(RALLY_POINT, StandardRallyPointView::create);
        builder.setFacet(RESOURCES, StandardResourceView::create);
    }

    private UnitFacets() {
    }
}
