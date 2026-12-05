/**
 * Holds what client code may see of a running game, read through the interfaces of the game's systems and its spatial index: the read-only
 * {@link org.fogofwarlabs.sc4j.engine.client.view.GameView} (game time, players with their {@link org.fogofwarlabs.sc4j.engine.client.view.PlayerView}
 * and relations, map, placement rules, units, dying units, visibility, resources and capacities) with its engine default
 * {@link org.fogofwarlabs.sc4j.engine.client.view.StandardGameView}, and the read-only {@link org.fogofwarlabs.sc4j.engine.client.view.UnitView} of
 * one unit (its core, the heading as the simulation's {@link org.fogofwarlabs.sc4j.engine.movement.Direction}) with the facets of the game's systems
 * ({@link org.fogofwarlabs.sc4j.engine.client.view.ViewFacet}, {@link org.fogofwarlabs.sc4j.engine.client.view.UnitFacets}: combat, production,
 * research, construction, rally point, resources), which a game replaces or extends by a
 * {@link org.fogofwarlabs.sc4j.engine.client.view.UnitFacetFactory}. {@link org.fogofwarlabs.sc4j.engine.client.view.ContentNames} gives the shown
 * names of content. Units and players cross the view as the game's own objects; the client changes the game only through commands.
 */
package org.fogofwarlabs.sc4j.engine.client.view;
