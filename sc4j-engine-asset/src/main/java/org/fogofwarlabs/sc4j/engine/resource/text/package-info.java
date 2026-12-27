/**
 * Defines the engine text model: {@link org.fogofwarlabs.sc4j.engine.resource.text.StringTable} (indexed strings of one
 * language), {@link org.fogofwarlabs.sc4j.engine.resource.text.FontFace} (a bitmap font of
 * {@link org.fogofwarlabs.sc4j.engine.resource.text.FontGlyph} pictures) and outline fonts: the
 * {@link org.fogofwarlabs.sc4j.engine.resource.text.OutlineFont} interface with its line
 * {@link org.fogofwarlabs.sc4j.engine.resource.text.OutlineMetrics}, the glyph
 * {@link org.fogofwarlabs.sc4j.engine.resource.text.GlyphImage} renderings
 * ({@link org.fogofwarlabs.sc4j.engine.resource.text.GlyphRendering}: coverage, distance field), the
 * {@link org.fogofwarlabs.sc4j.engine.resource.text.OutlineFontReader} of a platform and the JDK font
 * {@link org.fogofwarlabs.sc4j.engine.resource.text.AwtOutlineFont}. Text layout and drawing belong to the client framework.
 */
package org.fogofwarlabs.sc4j.engine.resource.text;
