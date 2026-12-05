/**
 * Defines what producers and workers make: the production system (the queue of training, building and morphing,
 * {@link org.fogofwarlabs.sc4j.engine.production.ProductionSystem}), the research system (techs and upgrade levels,
 * {@link org.fogofwarlabs.sc4j.engine.production.ResearchSystem}), the construction system (buildings placed by workers, their construction and
 * its cancel, {@link org.fogofwarlabs.sc4j.engine.production.ConstructionSystem}) with its placement rules
 * ({@link org.fogofwarlabs.sc4j.engine.production.PlacementRules}), and the rally points of producers
 * ({@link org.fogofwarlabs.sc4j.engine.production.RallyPoints}); their engine defaults and the null objects a game without them gets; the
 * production rules the standard systems share for requirements, costs and capacity
 * ({@link org.fogofwarlabs.sc4j.engine.production.ProductionRules}); the worker's build behavior; and the engine commands that train, construct,
 * research, upgrade, cancel and set rally points.
 */
package org.fogofwarlabs.sc4j.engine.production;
