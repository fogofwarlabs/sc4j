package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.display.DetailUtils;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.upload.FontAtlasPreparation;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelFormat;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.FontGlyph;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Draws a {@link FontFace} of the resource model, the engine's default {@link Font}.
 * <p>
 * Each face is uploaded as one {@link TexelFormat#R8} atlas texture of coverage bytes ({@link FontAtlasPreparation}), sampled as white with the
 * coverage as alpha, and each glyph draws its atlas rectangle tinted by the pen colour. {@link PixelFormat#ALPHA_8} pixels give the coverage;
 * {@link PixelFormat#INDEXED_8} pixels other than {@code 0} are fully covered. The kerning is a number of font units added to the advance of
 * every glyph with pixels while the style's kerning is on.
 * <p>
 * Detail faces are the same font at a whole multiple of its line height. Measuring uses the font's own face. Drawing uses the font's own face
 * while the canvas's {@link Canvas#getPixelScaleX} times the style's scale is at most {@code 1}. Above that, it uses the smallest detail face
 * whose multiple reaches that product, else the largest one, at the font's size. A glyph the detail face lacks draws from the font's own face.
 * <p>
 * A pixel snapped style ({@link TextStyle#isPixelSnapped}) rounds the left and top edge of each glyph to the nearest whole framebuffer pixel
 * ({@link Canvas#getPixelScaleX}, {@link Canvas#getPixelScaleY}), so each atlas texel of a glyph drawn at one framebuffer pixel per font unit
 * covers exactly one pixel. The pen keeps its exact position.
 */
public final class BitmapFont implements Font, AutoCloseable {
    /**
     * The kerning of a font that adds nothing between glyphs.
     */
    public static final int NO_KERNING = 0;

    /**
     * Creates a {@link BitmapFont} instance without kerning from a font of a resource provider and uploads the glyph images to the device.
     * <p>
     * The detail faces are the provider's fonts {@code <key>-2x} up to {@code <key>-4x} ({@link DetailUtils#createKey}) that exist.
     *
     * @param device   the device of the canvases that draw the text, current
     * @param provider the resource provider
     * @param key      the key of the font
     * @param colors   the colour codes of the default style, or {@link TextColorHook#NONE}
     * @return the created {@link BitmapFont} instance, closed by the caller
     * @throws IOException              if the font or a detail face cannot be read
     * @throws IllegalArgumentException if a detail face is not a whole multiple of the font
     */
    public static @NotNull BitmapFont load(@NotNull GraphicsDevice device, @NotNull ResourceProvider provider, @NotNull ResourceKey key,
                                           @NotNull TextColorHook colors) throws IOException {
        FontFace face = provider.load(ResourceTypes.FONT, key);
        List<FontFace> details = new ArrayList<>();

        for (int multiple = DetailUtils.MINIMUM_MULTIPLE; multiple <= DetailUtils.MAXIMUM_MULTIPLE; multiple++) {
            try {
                details.add(provider.load(ResourceTypes.FONT, DetailUtils.createKey(key, multiple)));
            } catch (ResourceNotFoundException exception) {
                // The provider has no detail face of this multiple.
            }
        }

        return new BitmapFont(device, face, details, NO_KERNING, new TextStyle.Builder().setColors(colors).build());
    }

    /**
     * Uploads the glyph image of a face as its coverage atlas ({@link FontAtlasPreparation#upload}).
     *
     * @param device the device
     * @param face   the face
     * @return the created {@link Texture} instance, closed by the caller
     * @throws UncheckedIOException if the glyph image cannot be read
     */
    private static @NotNull Texture createAtlas(@NotNull GraphicsDevice device, @NotNull FontFace face) {
        try {
            return FontAtlasPreparation.upload(device, face, TextureSampling.PICTURE).getTexture();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    private static boolean hasPixels(@NotNull FontGlyph glyph) {
        return glyph.getWidth() > 0 && glyph.getHeight() > 0;
    }


    private final @NotNull FontFace face;
    private final @NotNull FontFace @NotNull [] detailFaces;
    private final int @NotNull [] detailMultiples;

    private final int kerning;
    private final @NotNull TextStyle defaultStyle;

    private final @NotNull Texture atlas;
    private final @NotNull Texture @NotNull [] detailAtlases;

    /**
     * Creates a {@link BitmapFont} instance without kerning whose default style has the given colour codes, and uploads the
     * glyph image to the device.
     *
     * @param device the device of the canvases that draw the text, current
     * @param face   the font of the resource model
     * @param colors the colour codes of the default style, or {@link TextColorHook#NONE}
     * @throws UncheckedIOException if the glyph image cannot be read
     */
    public BitmapFont(@NotNull GraphicsDevice device, @NotNull FontFace face, @NotNull TextColorHook colors) {
        this(device, face, NO_KERNING, new TextStyle.Builder().setColors(colors).build());
    }

    /**
     * Creates a {@link BitmapFont} instance and uploads the glyph image to the device.
     *
     * @param device       the device of the canvases that draw the text, current
     * @param face         the font of the resource model
     * @param kerning      the font units added to the advance of every glyph with pixels when a style's kerning is on, or {@link #NO_KERNING}
     * @param defaultStyle the style of the forms without one
     * @throws UncheckedIOException if the glyph image cannot be read
     */
    public BitmapFont(@NotNull GraphicsDevice device, @NotNull FontFace face, int kerning, @NotNull TextStyle defaultStyle) {
        this(device, face, List.of(), kerning, defaultStyle);
    }

    /**
     * Creates a {@link BitmapFont} instance with detail faces and uploads the glyph images to the device.
     *
     * @param device       the device of the canvases that draw the text, current
     * @param face         the font of the resource model
     * @param details      the detail faces, each with a line height of a whole multiple of the font's
     * @param kerning      the font units added to the advance of every glyph with pixels when a style's kerning is on, or {@link #NO_KERNING}
     * @param defaultStyle the style of the forms without one
     * @throws IllegalArgumentException if a detail face is not a whole multiple of the font of at least {@code 2}
     * @throws UncheckedIOException     if a glyph image cannot be read
     */
    public BitmapFont(@NotNull GraphicsDevice device, @NotNull FontFace face, @NotNull List<@NotNull FontFace> details, int kerning,
                      @NotNull TextStyle defaultStyle) {
        List<FontFace> sorted = new ArrayList<>(details);
        int[] multiples = new int[sorted.size()];

        sorted.sort(Comparator.comparingInt(FontFace::getLineHeight));

        for (int index = 0; index < multiples.length; index++) {
            int lineHeight = sorted.get(index).getLineHeight();

            if (lineHeight % face.getLineHeight() != 0 || lineHeight / face.getLineHeight() < DetailUtils.MINIMUM_MULTIPLE) {
                throw Exceptions.newIllegalArgumentException("A detail face of line height {0} is no whole multiple of the line height {1}.",
                                                             lineHeight, face.getLineHeight());
            }

            multiples[index] = lineHeight / face.getLineHeight();
        }

        this.face            = face;
        this.detailFaces     = sorted.toArray(new FontFace[0]);
        this.detailMultiples = multiples;

        this.kerning      = kerning;
        this.defaultStyle = defaultStyle;

        this.atlas         = createAtlas(device, face);
        this.detailAtlases = new Texture[this.detailFaces.length];

        for (int index = 0; index < this.detailFaces.length; index++) {
            this.detailAtlases[index] = createAtlas(device, this.detailFaces[index]);
        }
    }

    /**
     * @return the font of the resource model
     */
    public @NotNull FontFace getFace() {
        return this.face;
    }

    /**
     * @return the multiples of the detail faces, smallest first, a copy
     */
    public int @NotNull [] getDetailMultiples() {
        return this.detailMultiples.clone();
    }

    /**
     * @return the font units added to the advance of every glyph with pixels when a style's kerning is on
     */
    public int getKerning() {
        return this.kerning;
    }

    /**
     * @return the distance between the tops of two lines in font units (times the style's scale on the canvas)
     */
    @Override
    public int getLineHeight() {
        return this.face.getLineHeight();
    }

    /**
     * @return the style of the forms without one: the font's own colour codes and kerning at one canvas unit per font unit
     */
    @Override
    public @NotNull TextStyle getDefaultStyle() {
        return this.defaultStyle;
    }


    /**
     * Returns the multiple of the face a line is drawn from on a canvas in a style.
     *
     * @param canvas the canvas, between its {@link Canvas#begin} and {@link Canvas#end}
     * @param style  the style
     * @return {@code 1} for the font's own face, or the multiple of the picked detail face
     */
    public int findDrawnMultiple(@NotNull Canvas canvas, @NotNull TextStyle style) {
        int index = DetailUtils.findDetail(this.detailMultiples, canvas.getPixelScaleX() * style.getScale());

        return index < 0 ? 1 : this.detailMultiples[index];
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
        int kerning = style.isKerning() ? this.kerning : NO_KERNING;
        int advance = 0;

        for (int index = 0; index < text.length(); ) {
            int codePoint = Character.codePointAt(text, index);

            index += Character.charCount(codePoint);

            if (colors.isColorCode(codePoint)) {
                continue;
            }

            FontGlyph glyph = this.face.findGlyph(codePoint);

            if (glyph != null) {
                advance += glyph.getAdvance() + (hasPixels(glyph) ? kerning : NO_KERNING);
            }
        }

        return advance * style.getScale();
    }

    /**
     * Draws a line in a style. The pen starts at {@code x} and moves by each advance times the style's scale, in canvas units.
     *
     * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}, of the device that holds the glyph image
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
        int kerning = style.isKerning() ? this.kerning : NO_KERNING;
        float scale = style.getScale();
        boolean pixelSnapped = style.isPixelSnapped();
        int detail = DetailUtils.findDetail(this.detailMultiples, canvas.getPixelScaleX() * scale);
        FontFace detailFace = detail < 0 ? null : this.detailFaces[detail];
        float pen = x;
        int penColor = color;
        int previousColor = color;

        for (int index = 0; index < text.length(); ) {
            int codePoint = Character.codePointAt(text, index);

            index += Character.charCount(codePoint);

            if (colors.isColorCode(codePoint)) {
                int nextColor = colors.getColor(codePoint, color, penColor, previousColor);

                previousColor = penColor;
                penColor      = nextColor;

                continue;
            }

            FontGlyph glyph = this.face.findGlyph(codePoint);

            if (glyph == null) {
                continue;
            }

            if (hasPixels(glyph)) {
                FontGlyph detailGlyph = detailFace == null ? null : detailFace.findGlyph(codePoint);

                // A detail face without the glyph draws it from the font's own face.
                if (detailFace != null && detailGlyph != null && hasPixels(detailGlyph)) {
                    this.drawGlyph(canvas, this.detailAtlases[detail], detailFace, detailGlyph, pen, y, scale / this.detailMultiples[detail],
                                   pixelSnapped, penColor);
                } else {
                    this.drawGlyph(canvas, this.atlas, this.face, glyph, pen, y, scale, pixelSnapped, penColor);
                }

                pen += (glyph.getAdvance() + kerning) * scale;
            } else {
                pen += glyph.getAdvance() * scale;
            }
        }

        return pen;
    }

    private void drawGlyph(@NotNull Canvas canvas, @NotNull Texture atlas, @NotNull FontFace drawnFace, @NotNull FontGlyph glyph, float pen, float y,
                           float scale, boolean pixelSnapped, int color) {
        float imageWidth = drawnFace.getImageWidth();
        float imageHeight = drawnFace.getImageHeight();
        float left = pen + glyph.getOffsetX() * scale;
        float top = y + glyph.getOffsetY() * scale;

        if (pixelSnapped) {
            float pixelScaleX = canvas.getPixelScaleX();
            float pixelScaleY = canvas.getPixelScaleY();

            // Rounds in framebuffer pixels so the glyph's atlas texels start on whole pixels at any pixel scale.
            left = Math.round(left * pixelScaleX) / pixelScaleX;
            top  = Math.round(top * pixelScaleY) / pixelScaleY;
        }

        canvas.drawTexture(atlas,
                           left, top, glyph.getWidth() * scale, glyph.getHeight() * scale,
                           glyph.getImageX() / imageWidth, glyph.getImageY() / imageHeight,
                           (glyph.getImageX() + glyph.getWidth()) / imageWidth, (glyph.getImageY() + glyph.getHeight()) / imageHeight,
                           color);
    }


    /**
     * Disposes resources.
     * <p>
     * Releases the detail atlases from the last to the first, then the font's atlas.
     */
    @Override
    public void close() {
        for (int index = this.detailAtlases.length - 1; index >= 0; index--) {
            IgnoreException.execute(
                    this.detailAtlases[index]::close
            );
        }

        this.atlas.close();
    }
}
