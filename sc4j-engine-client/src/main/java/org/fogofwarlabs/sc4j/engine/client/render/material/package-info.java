/**
 * Says how a sprite sheet's layers are drawn: a {@link org.fogofwarlabs.sc4j.engine.client.render.material.SpriteMaterial} names the layer
 * roles it samples ({@link org.fogofwarlabs.sc4j.engine.client.render.material.MaterialSlot}) and the passes it draws
 * ({@link org.fogofwarlabs.sc4j.engine.client.render.material.MaterialPass}), each in a
 * {@link org.fogofwarlabs.sc4j.engine.client.render.material.DrawStage}. The engine's canvases draw the
 * {@link org.fogofwarlabs.sc4j.engine.client.render.material.StandardPass}es; the
 * {@link org.fogofwarlabs.sc4j.engine.client.render.material.StandardMaterials} combine them, and a
 * {@link org.fogofwarlabs.sc4j.engine.client.render.material.MaterialSelector} picks a material for a sheet.
 */
package org.fogofwarlabs.sc4j.engine.client.render.material;
