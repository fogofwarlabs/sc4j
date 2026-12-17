/**
 * Defines the production of units, research and buildings: the production queue ({@link org.fogofwarlabs.sc4j.engine.production.ProductionSystem}),
 * research ({@link org.fogofwarlabs.sc4j.engine.production.ResearchSystem}), construction by workers
 * ({@link org.fogofwarlabs.sc4j.engine.production.ConstructionSystem}) with its placement rules
 * ({@link org.fogofwarlabs.sc4j.engine.production.PlacementRules}) and rally points ({@link org.fogofwarlabs.sc4j.engine.production.RallyPoints}).
 * Holds the engine defaults, the implementations for a game without one of these parts, the shared requirement, cost and capacity rules
 * ({@link org.fogofwarlabs.sc4j.engine.production.ProductionRules}), the build order behavior and the production commands.
 */
package org.fogofwarlabs.sc4j.engine.production;
