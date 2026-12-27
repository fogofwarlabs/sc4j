/**
 * World view of a client as an ordered list of {@link org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer}s drawn through the camera's view
 * transform ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.WorldView}), and the engine default layers: terrain
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.TerrainLayer}, {@link org.fogofwarlabs.sc4j.engine.client.world.layer.TilesetLayer}), units
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.UnitLayer}, {@link org.fogofwarlabs.sc4j.engine.client.world.layer.UnitSpriteLayer}),
 * projectiles ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.ProjectileLayer},
 * {@link org.fogofwarlabs.sc4j.engine.client.world.layer.ProjectileSpriteLayer}), selection
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.SelectionLayer}), rally points
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.RallyLayer}), placement footprint
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.PlacementLayer}) and fog
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.FogLayer}).
 * Every layer reads the game through a {@link org.fogofwarlabs.sc4j.engine.client.view.GameView}.
 */
package org.fogofwarlabs.sc4j.engine.client.world.layer;
