/**
 * Loads GPU resources in two steps: a {@link org.fogofwarlabs.sc4j.engine.client.render.upload.GpuPreparation} reads, decodes and stages the
 * data on background threads, and its {@link org.fogofwarlabs.sc4j.engine.client.render.upload.GpuPrepared} commits the GPU objects on a
 * commit thread or the render thread ({@link org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService}). The engine's standard
 * preparations upload sprite sheets ({@link org.fogofwarlabs.sc4j.engine.client.render.upload.SheetPreparation}), tilesets
 * ({@link org.fogofwarlabs.sc4j.engine.client.render.upload.TileArrayPreparation}), font atlases
 * ({@link org.fogofwarlabs.sc4j.engine.client.render.upload.FontAtlasPreparation}) and pictures
 * ({@link org.fogofwarlabs.sc4j.engine.client.render.upload.PicturePreparation}); a mod adds its own preparations the same way.
 */
package org.fogofwarlabs.sc4j.engine.client.render.upload;
