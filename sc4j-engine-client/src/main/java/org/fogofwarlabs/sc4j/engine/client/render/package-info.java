/**
 * Defines the render API of the engine client, in engine objects only: the {@link org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice} of a
 * window with its limits ({@link org.fogofwarlabs.sc4j.engine.client.render.GraphicsCapabilities}); the 2D
 * {@link org.fogofwarlabs.sc4j.engine.client.render.Canvas} of interface drawing; textures
 * ({@link org.fogofwarlabs.sc4j.engine.client.render.Texture}, {@link org.fogofwarlabs.sc4j.engine.client.render.TextureArray},
 * {@link org.fogofwarlabs.sc4j.engine.client.render.TextureBuffer}) with their formats and sampling; the render primitives of a renderer's own
 * drawing: {@link org.fogofwarlabs.sc4j.engine.client.render.RenderTarget}s, {@link org.fogofwarlabs.sc4j.engine.client.render.ShaderProgram}s
 * with typed uniforms, {@link org.fogofwarlabs.sc4j.engine.client.render.VertexBuffer}s and the
 * {@link org.fogofwarlabs.sc4j.engine.client.render.RenderPass} with blend modes and color masks; loader uploads through a
 * {@link org.fogofwarlabs.sc4j.engine.client.render.SharedGraphicsContext}; GPU timestamps; and the world view
 * ({@link org.fogofwarlabs.sc4j.engine.client.world.layer.WorldView}) as ordered {@link org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer}s
 * over a {@link org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform}. The software device is in
 * {@link org.fogofwarlabs.sc4j.engine.client.render.image}; the OpenGL device is in the module {@code sc4j-engine-client-lwjgl}.
 */
package org.fogofwarlabs.sc4j.engine.client.render;
