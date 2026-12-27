/**
 * Defines the engine graphics model. A {@link org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet} holds the frames of an animated
 * picture: its geometry ({@link org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout}, a frame box with an anchor and the
 * {@link org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame}s in an atlas, with per-frame values of
 * {@link org.fogofwarlabs.sc4j.engine.resource.graphics.FrameProperty}s) and its layers
 * ({@link org.fogofwarlabs.sc4j.engine.resource.graphics.SheetLayer}). A layer is a role and its texels: a
 * {@link org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole} of a {@link org.fogofwarlabs.sc4j.engine.resource.graphics.RoleKind}
 * names what it holds, and a {@link org.fogofwarlabs.sc4j.engine.resource.graphics.LayerStorage} holds its texels, uncompressed
 * ({@link org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage}: palette indices, 8-bit values or RGBA colours) or block-compressed
 * ({@link org.fogofwarlabs.sc4j.engine.resource.graphics.BlockStorage}). The engine declares the standard roles
 * ({@link org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles}) and a game declares more; readers ask for roles together as a
 * {@link org.fogofwarlabs.sc4j.engine.resource.graphics.RoleSet}. A {@link org.fogofwarlabs.sc4j.engine.resource.graphics.Swizzle} maps the
 * stored {@link org.fogofwarlabs.sc4j.engine.resource.graphics.Channel channels} of a layer to the channels its role reads, and
 * {@link org.fogofwarlabs.sc4j.engine.resource.graphics.TeamColorComposer} composes frames in a team colour on the CPU.
 * <p>
 * A {@link org.fogofwarlabs.sc4j.engine.resource.graphics.Picture} is a still picture of the interface, a sheet of one frame with nine-slice
 * borders. {@link org.fogofwarlabs.sc4j.engine.resource.graphics.Palette} holds the colours of palette indices,
 * {@link org.fogofwarlabs.sc4j.engine.resource.graphics.TileGraphics} the tiles of a tileset of one size and
 * {@link org.fogofwarlabs.sc4j.engine.resource.graphics.TileShape}, and a
 * {@link org.fogofwarlabs.sc4j.engine.resource.graphics.TilesetLegend} gives the tile pictures of each tile code of the engine map format.
 * Every object is immutable after loading.
 */
package org.fogofwarlabs.sc4j.engine.resource.graphics;
