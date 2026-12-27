/**
 * Builds sprite sheets on the CPU: {@link org.fogofwarlabs.sc4j.engine.resource.graphics.build.AtlasPacker} packs rectangles
 * ({@link org.fogofwarlabs.sc4j.engine.resource.graphics.build.AtlasRequest}) into one atlas
 * ({@link org.fogofwarlabs.sc4j.engine.resource.graphics.build.AtlasPlan}), and
 * {@link org.fogofwarlabs.sc4j.engine.resource.graphics.build.SpriteSheetBuilder} makes a sheet of whole frames of pixels, cut, shared and
 * packed. The engine has no encoder; a mod replaces built layers with its own blocks.
 */
package org.fogofwarlabs.sc4j.engine.resource.graphics.build;
