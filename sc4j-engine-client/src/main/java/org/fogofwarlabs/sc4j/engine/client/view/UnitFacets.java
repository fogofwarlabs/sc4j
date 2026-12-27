package org.fogofwarlabs.sc4j.engine.client.view;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the engine facets of the unit views. A {@link StandardGameView} gives each of them by default through the game's systems; a mod replaces
 * a factory or adds its own facets with {@link StandardGameView.Builder#setFacet}.
 * <p>
 * The default factories are public, so a mod's factory can reuse or wrap them: {@link StandardCombatView#create},
 * {@link StandardProductionView#create}, {@link StandardResearchView#create}, {@link StandardConstructionView#create},
 * {@link StandardRallyPointView#create}, {@link StandardResourceView#create} and {@link StandardCargoView#create}.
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
     * The rally point facet: the rally point of a producer.
     */
    public static final @NotNull ViewFacet<RallyPointView> RALLY_POINT = ViewFacet.of("rally-point", RallyPointView.class);
    /**
     * The resource facet: the resources a container holds or a worker carries.
     */
    public static final @NotNull ViewFacet<ResourceView> RESOURCES = ViewFacet.of("resources", ResourceView.class);
    /**
     * The cargo facet: the passengers a unit carries.
     */
    public static final @NotNull ViewFacet<CargoView> CARGO = ViewFacet.of("cargo", CargoView.class);

    /**
     * Adds the engine default factory of every engine facet to a builder.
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
        builder.setFacet(CARGO, StandardCargoView::create);
    }

    private UnitFacets() {
    }
}
