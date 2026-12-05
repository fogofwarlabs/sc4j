/**
 * Holds the world view of a client as an ordered list of {@link org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer}s drawn through the
 * camera's view transform ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.WorldView}), and the engine default layers: terrain
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.TerrainLayer} with {@link org.fogofwarlabs.sc4j.engine.client.world.layer.TerrainColors},
 * {@link org.fogofwarlabs.sc4j.engine.client.world.layer.TilesetLayer}), units and dying units
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.UnitLayer}, {@link org.fogofwarlabs.sc4j.engine.client.world.layer.UnitSpriteLayer}),
 * projectiles ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.ProjectileSpriteLayer}), selection with its
 * {@link org.fogofwarlabs.sc4j.engine.client.world.layer.StatusBar}s ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.SelectionLayer}),
 * rally points ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.RallyLayer}), the placement footprint by the game's placement rules, cell
 * by cell of the site grid's topology ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.PlacementLayer}) and fog
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.FogLayer}). The selection, rally and placement layers take their colours from the
 * theme's {@link org.fogofwarlabs.sc4j.engine.client.world.layer.WorldStyles}. Every layer reads the game through a
 * {@link org.fogofwarlabs.sc4j.engine.client.view.GameView}.
 */
package org.fogofwarlabs.sc4j.engine.client.world.layer;
