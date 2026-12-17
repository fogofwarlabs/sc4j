/**
 * Holds the read-only client view of a running game: {@link org.fogofwarlabs.sc4j.engine.client.view.GameView} with its engine default
 * {@link org.fogofwarlabs.sc4j.engine.client.view.StandardGameView}, {@link org.fogofwarlabs.sc4j.engine.client.view.PlayerView},
 * {@link org.fogofwarlabs.sc4j.engine.client.view.UnitView} and the unit facets ({@link org.fogofwarlabs.sc4j.engine.client.view.ViewFacet},
 * {@link org.fogofwarlabs.sc4j.engine.client.view.UnitFacets}), which a mod replaces or extends through a
 * {@link org.fogofwarlabs.sc4j.engine.client.view.UnitFacetFactory}. {@link org.fogofwarlabs.sc4j.engine.client.view.ContentNames} gives the shown
 * names of content. The client changes the game only through commands.
 */
package org.fogofwarlabs.sc4j.engine.client.view;
