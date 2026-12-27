package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.resource.text.CoverageRendering;
import org.fogofwarlabs.sc4j.engine.resource.text.GlyphImage;
import org.fogofwarlabs.sc4j.engine.resource.text.OutlineFont;
import org.fogofwarlabs.sc4j.engine.resource.text.OutlineMetrics;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.SequencedMap;

/**
 * Draws text from a chain of outline fonts, the engine's {@link Font} of scalable fonts. Each character comes from the source that
 * {@link #selectSource} picks: by default the first source with a glyph for it, else the first source, which draws its missing glyph.
 * Control characters draw nothing and do not move the pen.
 * <p>
 * A font unit of this font is one canvas unit at the style's scale {@code 1}; each source turns its font units into these by its scale. The
 * first source gives the line: its ascender is the baseline below the line top, and its ascender less its descender plus its line gap is the
 * line height. A style's kerning applies between two neighbouring characters of the same source.
 * <p>
 * Glyphs are made when first drawn, by the source's rendering, at the framebuffer pixels they cover: the source's scale times the style's
 * scale times the canvas's {@link Canvas#getPixelScaleX}. Each glyph image becomes a texture of the drawing canvas's device, white with the
 * coverage as alpha, tinted by the pen colour. The font keeps the glyphs of one canvas pixel scale: a draw at another pixel scale first
 * releases the glyphs made so far, so text drawn alternately at two pixel scales is better drawn with one font each. A pixel snapped style
 * ({@link TextStyle#isPixelSnapped}) rounds the left and top edge of each glyph to the nearest whole framebuffer pixel; the pen keeps its exact
 * position.
 * <p>
 * The font does not close its outline fonts; {@link #close} releases the glyph textures.
 */
public class ChainFont implements Font, AutoCloseable {
    private static final int WHITE_RGB = 0x00FFFFFF;
    private static final int ALPHA_SHIFT = 24;

    private static final int HASH_MULTIPLIER = 31;

    /**
     * Holds one source of a chain: an outline font, its canvas units per font unit and the rendering of its glyphs.
     */
    public static final class Source {
        private final @NotNull OutlineFont font;
        private final float scale;
        private final @NotNull CoverageRendering rendering;

        /**
         * Creates a {@link Source} instance.
         *
         * @param font      the outline font, closed by the caller after the chain
         * @param scale     the canvas units per font unit at the style's scale {@code 1}, greater than {@code 0}
         * @param rendering the rendering of the glyphs
         * @throws IllegalArgumentException if the scale is not greater than {@code 0}
         */
        public Source(@NotNull OutlineFont font, float scale, @NotNull CoverageRendering rendering) {
            if (!(scale > 0)) {
                throw Exceptions.newIllegalArgumentException("The scale of a font source must be positive: {0}", scale);
            }

            this.font      = font;
            this.scale     = scale;
            this.rendering = rendering;
        }

        /**
         * @return the outline font
         */
        public @NotNull OutlineFont getFont() {
            return this.font;
        }

        /**
         * @return the canvas units per font unit at the style's scale {@code 1}
         */
        public float getScale() {
            return this.scale;
        }

        /**
         * @return the rendering of the glyphs
         */
        public @NotNull CoverageRendering getRendering() {
            return this.rendering;
        }
    }

    /**
     * Builds {@link ChainFont} instances.
     */
    public static class Builder {
        private final @NotNull List<@NotNull Source> sources;

        private @NotNull TextStyle defaultStyle;

        /**
         * Creates a {@link Builder} instance without sources, with the default style {@link TextStyle#DEFAULT}.
         */
        public Builder() {
            this.sources = new ArrayList<>();

            this.defaultStyle = TextStyle.DEFAULT;
        }

        /**
         * Adds a source at a size with plain coverage glyphs ({@link CoverageRendering#PLAIN}): its scale is the size over the font's units per em.
         *
         * @param font the outline font, closed by the caller after the chain
         * @param size the em size in canvas units at the style's scale {@code 1}, greater than {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the size is not greater than {@code 0}
         */
        public @NotNull Builder addSource(@NotNull OutlineFont font, float size) {
            return this.addSource(new Source(font, size / font.getMetrics().getUnitsPerEm(), CoverageRendering.PLAIN));
        }

        /**
         * Adds a source after the sources added so far.
         *
         * @param source the source
         * @return this instance for chaining
         */
        public @NotNull Builder addSource(@NotNull Source source) {
            this.sources.add(source);

            return this;
        }

        /**
         * Sets the style of the forms without one.
         *
         * @param style the default style
         * @return this instance for chaining
         */
        public @NotNull Builder setDefaultStyle(@NotNull TextStyle style) {
            this.defaultStyle = style;

            return this;
        }

        /**
         * Builds a {@link ChainFont} instance from the builder's values.
         *
         * @return the built {@link ChainFont} instance, closed by the caller
         * @throws IllegalStateException if no source was added
         */
        public @NotNull ChainFont build() {
            return new ChainFont(this);
        }
    }

    /**
     * Holds the key of a made glyph: its source, character and render scale. A draw looks glyphs up with one reused key.
     */
    private static final class GlyphKey {
        private @NotNull Source source;
        private int codePoint;
        private float renderScale;

        private GlyphKey(@NotNull Source source, int codePoint, float renderScale) {
            this.source      = source;
            this.codePoint   = codePoint;
            this.renderScale = renderScale;
        }

        private void set(@NotNull Source source, int codePoint, float renderScale) {
            this.source      = source;
            this.codePoint   = codePoint;
            this.renderScale = renderScale;
        }

        @Override
        public boolean equals(@Nullable Object object) {
            return object instanceof GlyphKey key &&
                   this.source == key.source &&
                   this.codePoint == key.codePoint &&
                   Float.floatToIntBits(this.renderScale) == Float.floatToIntBits(key.renderScale);
        }

        @Override
        public int hashCode() {
            int hash = System.identityHashCode(this.source) * HASH_MULTIPLIER + this.codePoint;

            return hash * HASH_MULTIPLIER + Float.floatToIntBits(this.renderScale);
        }
    }

    /**
     * Holds a made glyph: its texture, none for a glyph without an image, and its offset from the pen on the baseline and size in framebuffer
     * pixels.
     */
    private static final class Glyph {
        private final @Nullable Texture texture;

        private final int offsetX;
        private final int offsetY;
        private final int width;
        private final int height;

        private Glyph(@Nullable Texture texture, int offsetX, int offsetY, int width, int height) {
            this.texture = texture;

            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.width   = width;
            this.height  = height;
        }
    }

    private static boolean isControl(int codePoint) {
        return Character.getType(codePoint) == Character.CONTROL;
    }


    private final @NotNull List<@NotNull Source> sources;
    private final @NotNull TextStyle defaultStyle;

    private final float baseline;
    private final int lineHeight;

    /**
     * The made glyphs in creation order, and the key a draw looks them up with.
     */
    private final @NotNull SequencedMap<@NotNull GlyphKey, @NotNull Glyph> glyphs;
    private final @NotNull GlyphKey lookupKey;

    /**
     * The canvas pixel scale the made glyphs are drawn at, {@code NaN} before the first draw.
     */
    private float glyphPixelScale;

    /**
     * Creates a {@link ChainFont} instance from a builder's values; a subclass passes its builder.
     *
     * @param builder the builder
     * @throws IllegalStateException if the builder has no source
     */
    protected ChainFont(@NotNull Builder builder) {
        if (builder.sources.isEmpty()) {
            throw Exceptions.newIllegalStateException("A chain font needs a source.");
        }

        Source first = builder.sources.getFirst();
        OutlineMetrics metrics = first.font.getMetrics();

        this.sources      = List.copyOf(builder.sources);
        this.defaultStyle = builder.defaultStyle;

        this.baseline   = metrics.getAscender() * first.scale;
        this.lineHeight = Math.round((metrics.getAscender() - metrics.getDescender() + metrics.getLineGap()) * first.scale);

        this.glyphs    = new LinkedHashMap<>();
        this.lookupKey = new GlyphKey(first, 0, 0);

        this.glyphPixelScale = Float.NaN;
    }

    /**
     * @return the sources in chain order
     */
    public @NotNull List<@NotNull Source> getSources() {
        return this.sources;
    }

    /**
     * @return the baseline below the line top in font units (times the style's scale on the canvas): the first source's ascender
     */
    public float getBaseline() {
        return this.baseline;
    }

    /**
     * @return the distance between the tops of two lines in font units (times the style's scale on the canvas)
     */
    @Override
    public int getLineHeight() {
        return this.lineHeight;
    }

    /**
     * @return the style of the forms without one
     */
    @Override
    public @NotNull TextStyle getDefaultStyle() {
        return this.defaultStyle;
    }


    /**
     * Picks the source a character is drawn from. A subclass overrides it for another order, for example a source per script.
     *
     * @param codePoint the Unicode code point, not a control character
     * @return the first source with a glyph for the character, else the first source; one of {@link #getSources}
     */
    protected @NotNull Source selectSource(int codePoint) {
        for (Source source : this.sources) {
            if (source.font.hasGlyph(codePoint)) {
                return source;
            }
        }

        return this.sources.getFirst();
    }

    /**
     * Measures how far the pen moves over a line in a style.
     *
     * @param text  the line, without line breaks
     * @param style the style: its colour codes do not advance, its kerning and scale apply
     * @return the advance of the line in canvas units
     */
    @Override
    public float measure(@NotNull CharSequence text, @NotNull TextStyle style) {
        TextColorHook colors = style.getColors();
        boolean kerning = style.isKerning();
        float advance = 0;
        Source previousSource = null;
        int previous = 0;

        for (int index = 0; index < text.length(); ) {
            int codePoint = Character.codePointAt(text, index);

            index += Character.charCount(codePoint);

            if (colors.isColorCode(codePoint) || isControl(codePoint)) {
                continue;
            }

            Source source = this.selectSource(codePoint);

            if (kerning && source == previousSource) {
                advance += source.font.getKerning(previous, codePoint) * source.scale;
            }

            advance += source.font.getAdvance(codePoint) * source.scale;

            previousSource = source;
            previous       = codePoint;
        }

        return advance * style.getScale();
    }

    /**
     * Draws a line in a style. The pen starts at {@code x} and moves by each advance times the style's scale, in canvas units.
     *
     * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}; every canvas this font draws on is of one device
     * @param text   the line, without line breaks
     * @param x      the left edge of the pen in canvas units
     * @param y      the line top in canvas units
     * @param color  the packed {@code 0xRRGGBBAA} colour the line starts in
     * @param style  the style of the line
     * @return the pen position after the line
     */
    @Override
    public float draw(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, int color, @NotNull TextStyle style) {
        TextColorHook colors = style.getColors();
        boolean kerning = style.isKerning();
        float scale = style.getScale();
        boolean pixelSnapped = style.isPixelSnapped();
        float pixelScaleX = canvas.getPixelScaleX();
        float pixelScaleY = canvas.getPixelScaleY();
        float baselineY = y + this.baseline * scale;
        float pen = x;
        int penColor = color;
        int previousColor = color;
        Source previousSource = null;
        int previous = 0;

        if (Float.compare(pixelScaleX, this.glyphPixelScale) != 0) {
            this.releaseGlyphs();

            this.glyphPixelScale = pixelScaleX;
        }

        for (int index = 0; index < text.length(); ) {
            int codePoint = Character.codePointAt(text, index);

            index += Character.charCount(codePoint);

            if (colors.isColorCode(codePoint)) {
                int nextColor = colors.getColor(codePoint, color, penColor, previousColor);

                previousColor = penColor;
                penColor      = nextColor;

                continue;
            }

            if (isControl(codePoint)) {
                continue;
            }

            Source source = this.selectSource(codePoint);

            if (kerning && source == previousSource) {
                pen += source.font.getKerning(previous, codePoint) * source.scale * scale;
            }

            Glyph glyph = this.findOrCreateGlyph(canvas, source, codePoint, source.scale * scale * pixelScaleX);
            Texture texture = glyph.texture;

            if (texture != null) {
                float left = pen + glyph.offsetX / pixelScaleX;
                float top = baselineY + glyph.offsetY / pixelScaleX;

                if (pixelSnapped) {
                    left = Math.round(left * pixelScaleX) / pixelScaleX;
                    top  = Math.round(top * pixelScaleY) / pixelScaleY;
                }

                canvas.drawTexture(texture, left, top, glyph.width / pixelScaleX, glyph.height / pixelScaleX, penColor);
            }

            pen += source.font.getAdvance(codePoint) * source.scale * scale;

            previousSource = source;
            previous       = codePoint;
        }

        return pen;
    }

    private @NotNull Glyph findOrCreateGlyph(@NotNull Canvas canvas, @NotNull Source source, int codePoint, float renderScale) {
        this.lookupKey.set(source, codePoint, renderScale);

        Glyph known = this.glyphs.get(this.lookupKey);

        if (known != null) {
            return known;
        }

        GlyphImage image = source.rendering.render(source.font, codePoint, renderScale);
        Texture texture = null;

        if (!image.isEmpty()) {
            int[] colors = new int[image.getWidth() * image.getHeight()];

            for (int row = 0; row < image.getHeight(); row++) {
                for (int column = 0; column < image.getWidth(); column++) {
                    colors[row * image.getWidth() + column] = image.getTexel(column, row) << ALPHA_SHIFT | WHITE_RGB;
                }
            }

            texture = canvas.uploadTexture(image.getWidth(), image.getHeight(), colors, TextureSampling.PICTURE);
        }

        Glyph glyph = new Glyph(texture, image.getOffsetX(), image.getOffsetY(), image.getWidth(), image.getHeight());

        this.glyphs.put(new GlyphKey(source, codePoint, renderScale), glyph);

        return glyph;
    }


    /**
     * Releases the textures of the made glyphs from the last made to the first and forgets the glyphs.
     */
    private void releaseGlyphs() {
        for (Glyph glyph : this.glyphs.reversed().values()) {
            Texture texture = glyph.texture;

            if (texture != null) {
                IgnoreException.execute(
                        texture::close
                );
            }
        }

        this.glyphs.clear();
    }

    /**
     * Disposes resources.
     * <p>
     * Releases the glyph textures from the last made to the first.
     */
    @Override
    public void close() {
        this.releaseGlyphs();
    }
}
