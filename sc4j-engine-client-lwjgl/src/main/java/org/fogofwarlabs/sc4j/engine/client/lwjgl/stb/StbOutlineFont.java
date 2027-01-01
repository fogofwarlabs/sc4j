package org.fogofwarlabs.sc4j.engine.client.lwjgl.stb;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.resource.text.GlyphBounds;
import org.fogofwarlabs.sc4j.engine.resource.text.GlyphImage;
import org.fogofwarlabs.sc4j.engine.resource.text.OutlineFont;
import org.fogofwarlabs.sc4j.engine.resource.text.OutlineMetrics;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.stb.STBTTBitmap;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTTVertex;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/**
 * Reads an {@link OutlineFont} with {@code stb_truetype}: a TrueType file, or the first font of a collection file.
 * <p>
 * The line metrics are read from the file's tables ({@link OutlineMetrics#read}). Advances, bearings, the glyph header boxes and kerning
 * ({@code GPOS} pairs, else the {@code kern} table) are {@code stb_truetype}'s. Coverage is rasterized with a flatness of {@code 0.35} pixels
 * over the pixels the outline's points touch, which also holds contours below the glyph's header box. Distance fields are
 * {@code stbtt_GetGlyphSDF}'s over the header box.
 */
public class StbOutlineFont implements OutlineFont {
    /**
     * The flatness of the coverage rasterizer in pixels.
     */
    private static final float COVERAGE_FLATNESS = 0.35f;

    private static final int FIRST_FONT_INDEX = 0;
    private static final int MISSING_GLYPH = 0;
    private static final int MAXIMUM_VALUE = 0xFF;

    /**
     * Reads a TrueType font file, or the first font of a collection file.
     *
     * @param contents the complete font file
     * @return the read font, closed by the caller
     * @throws IOException if {@code stb_truetype} reads no font from the file or its line metrics are malformed
     */
    public static @NotNull StbOutlineFont read(byte @NotNull [] contents) throws IOException {
        return new StbOutlineFont(contents);
    }


    private final @NotNull OutlineMetrics metrics;

    private final @NotNull ByteBuffer data;
    private final @NotNull STBTTFontinfo fontInformation;

    /**
     * Creates a {@link StbOutlineFont} instance: copies the file into native memory and reads its first font.
     *
     * @param contents the complete font file
     * @throws IOException if {@code stb_truetype} reads no font from the file or its line metrics are malformed
     */
    protected StbOutlineFont(byte @NotNull [] contents) throws IOException {
        this.metrics = OutlineMetrics.read(contents);

        this.data            = MemoryUtil.memAlloc(contents.length);
        this.fontInformation = STBTTFontinfo.malloc();

        this.data.put(contents).flip();

        // A font that cannot be read frees the parser state and the file copy.
        try {
            int offset = STBTruetype.stbtt_GetFontOffsetForIndex(this.data, FIRST_FONT_INDEX);

            if (offset < 0 || !STBTruetype.stbtt_InitFont(this.fontInformation, this.data, offset)) {
                throw Exceptions.newIOException("stb_truetype reads no font from the file.");
            }
        } catch (IOException | RuntimeException exception) {
            this.free();

            throw exception;
        }
    }

    /**
     * @return the line metrics in font units
     */
    @Override
    public @NotNull OutlineMetrics getMetrics() {
        return this.metrics;
    }


    /**
     * Tests whether the font has a glyph of its own for a character.
     *
     * @param codePoint the Unicode code point
     * @return {@code true} if the font has a glyph for the character, {@code false} if it draws the missing glyph
     */
    @Override
    public boolean hasGlyph(int codePoint) {
        return STBTruetype.stbtt_FindGlyphIndex(this.fontInformation, codePoint) != MISSING_GLYPH;
    }

    /**
     * Returns how far the pen moves after a character.
     *
     * @param codePoint the Unicode code point
     * @return the advance in font units
     */
    @Override
    public int getAdvance(int codePoint) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer advance = stack.mallocInt(1);
            IntBuffer bearing = stack.mallocInt(1);

            STBTruetype.stbtt_GetCodepointHMetrics(this.fontInformation, codePoint, advance, bearing);

            return advance.get(0);
        }
    }

    /**
     * Returns the distance from the pen to the left edge of a character's glyph.
     *
     * @param codePoint the Unicode code point
     * @return the left side bearing in font units
     */
    @Override
    public int getLeftBearing(int codePoint) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer advance = stack.mallocInt(1);
            IntBuffer bearing = stack.mallocInt(1);

            STBTruetype.stbtt_GetCodepointHMetrics(this.fontInformation, codePoint, advance, bearing);

            return bearing.get(0);
        }
    }

    /**
     * Finds the bounding box of a character's glyph: the box of its glyph header.
     *
     * @param codePoint the Unicode code point
     * @return the bounds in font units, or {@code null} if the glyph has no outline
     */
    @Override
    public @Nullable GlyphBounds findBounds(int codePoint) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer left = stack.mallocInt(1);
            IntBuffer bottom = stack.mallocInt(1);
            IntBuffer right = stack.mallocInt(1);
            IntBuffer top = stack.mallocInt(1);

            if (!STBTruetype.stbtt_GetCodepointBox(this.fontInformation, codePoint, left, bottom, right, top)) {
                return null;
            }

            return new GlyphBounds(left.get(0), bottom.get(0), right.get(0), top.get(0));
        }
    }

    /**
     * Returns the kerning between two characters: the font units added to the advance of the left one when the right one follows it.
     *
     * @param leftCodePoint  the Unicode code point of the left character
     * @param rightCodePoint the Unicode code point of the right character
     * @return the kerning in font units, {@code 0} without any
     */
    @Override
    public int getKerning(int leftCodePoint, int rightCodePoint) {
        return STBTruetype.stbtt_GetCodepointKernAdvance(this.fontInformation, leftCodePoint, rightCodePoint);
    }


    /**
     * Rasterizes the coverage of a character's glyph: each byte is the covered share of its pixel, {@code 0} to {@code 255}. The image spans the
     * pixels the outline's points touch.
     *
     * @param codePoint the Unicode code point
     * @param scale     the pixels per font unit, greater than {@code 0}
     * @return the coverage image, {@link GlyphImage#EMPTY} if the glyph has no outline
     * @throws IllegalArgumentException if a side of the image would be longer than {@link #MAXIMUM_IMAGE_EXTENT} pixels
     */
    @Override
    public @NotNull GlyphImage renderCoverage(int codePoint, float scale) {
        int glyph = STBTruetype.stbtt_FindGlyphIndex(this.fontInformation, codePoint);
        STBTTVertex.Buffer shape = STBTruetype.stbtt_GetGlyphShape(this.fontInformation, glyph);

        if (shape == null) {
            return GlyphImage.EMPTY;
        }

        try {
            int minimumX = Integer.MAX_VALUE;
            int minimumY = Integer.MAX_VALUE;
            int maximumX = Integer.MIN_VALUE;
            int maximumY = Integer.MIN_VALUE;

            for (int index = 0; index < shape.remaining(); index++) {
                STBTTVertex vertex = shape.get(index);
                boolean curve = vertex.type() >= STBTruetype.STBTT_vcurve;

                minimumX = Math.min(minimumX, Math.min(vertex.x(), curve ? vertex.cx() : vertex.x()));
                maximumX = Math.max(maximumX, Math.max(vertex.x(), curve ? vertex.cx() : vertex.x()));
                minimumY = Math.min(minimumY, Math.min(vertex.y(), curve ? vertex.cy() : vertex.y()));
                maximumY = Math.max(maximumY, Math.max(vertex.y(), curve ? vertex.cy() : vertex.y()));
            }

            if (minimumX > maximumX) {
                return GlyphImage.EMPTY;
            }

            OutlineFont.checkImageSize((double) (maximumX - minimumX) * scale, (double) (maximumY - minimumY) * scale);

            int left = (int) Math.floor(minimumX * scale);
            int top = (int) Math.floor(-maximumY * scale);
            int width = Math.max(1, (int) Math.ceil(maximumX * scale) - left);
            int height = Math.max(1, (int) Math.ceil(-minimumY * scale) - top);
            ByteBuffer pixels = MemoryUtil.memCalloc(width * height);

            try (STBTTBitmap target = STBTTBitmap.malloc()) {
                target.set(width, height, width, pixels);
                STBTruetype.stbtt_Rasterize(target, COVERAGE_FLATNESS, shape, scale, scale, 0, 0, left, top, true);

                byte[] texels = new byte[width * height];

                pixels.get(0, texels);

                return new GlyphImage(width, height, left, top, texels);
            } finally {
                MemoryUtil.memFree(pixels);
            }
        } finally {
            // The unchecked call also frees the shape of a glyph without vertices.
            STBTruetype.nstbtt_FreeShape(this.fontInformation.address(), shape.address());
        }
    }

    /**
     * Makes the signed distance field of a character's glyph with {@code stbtt_GetGlyphSDF}: each byte is {@code edgeValue} plus the distance
     * from its pixel centre to the outline times {@code distanceScale}, positive inside, clamped to {@code 0} to {@code 255}. The image spans the
     * glyph's header box widened by the padding on each side.
     *
     * @param codePoint     the Unicode code point
     * @param scale         the pixels per font unit, greater than {@code 0}
     * @param padding       the pixels added on each side of the glyph's bounds
     * @param edgeValue     the value on the outline, {@code 0} to {@code 255}
     * @param distanceScale the value added per pixel of distance
     * @return the distance field image, {@link GlyphImage#EMPTY} if the glyph has no outline
     * @throws IllegalArgumentException if a side of the image would be longer than {@link #MAXIMUM_IMAGE_EXTENT} pixels
     */
    @Override
    public @NotNull GlyphImage renderDistanceField(int codePoint, float scale, int padding, int edgeValue, float distanceScale) {
        GlyphBounds bounds = this.findBounds(codePoint);

        if (bounds == null) {
            return GlyphImage.EMPTY;
        }

        OutlineFont.checkImageSize(((double) bounds.getRight() - bounds.getLeft()) * scale + 2.0 * padding,
                                   ((double) bounds.getTop() - bounds.getBottom()) * scale + 2.0 * padding);

        int glyph = STBTruetype.stbtt_FindGlyphIndex(this.fontInformation, codePoint);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer width = stack.mallocInt(1);
            IntBuffer height = stack.mallocInt(1);
            IntBuffer offsetX = stack.mallocInt(1);
            IntBuffer offsetY = stack.mallocInt(1);
            ByteBuffer field = STBTruetype.stbtt_GetGlyphSDF(this.fontInformation,
                                                             scale,
                                                             glyph,
                                                             padding,
                                                             (byte) Math.clamp(edgeValue, 0, MAXIMUM_VALUE),
                                                             distanceScale,
                                                             width,
                                                             height,
                                                             offsetX,
                                                             offsetY);

            if (field == null) {
                return GlyphImage.EMPTY;
            }

            try {
                byte[] texels = new byte[width.get(0) * height.get(0)];

                field.get(0, texels);

                return new GlyphImage(width.get(0), height.get(0), offsetX.get(0), offsetY.get(0), texels);
            } finally {
                STBTruetype.stbtt_FreeSDF(field);
            }
        }
    }


    /**
     * Disposes resources.
     * <p>
     * Frees the parser state and the native copy of the file.
     */
    @Override
    public void close() {
        this.free();
    }

    private void free() {
        IgnoreException.execute(
                this.fontInformation::free,
                () -> MemoryUtil.memFree(this.data)
        );
    }
}
