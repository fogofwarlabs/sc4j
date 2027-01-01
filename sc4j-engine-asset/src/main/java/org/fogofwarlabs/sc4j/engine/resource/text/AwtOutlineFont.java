package org.fogofwarlabs.sc4j.engine.resource.text;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.*;
import java.awt.font.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.FlatteningPathIterator;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads an {@link OutlineFont} with the JDK alone ({@link Font}): a font file, or any JDK font such as the logical font
 * {@code Dialog}, which falls back to the system's fonts for characters its first font lacks.
 * <p>
 * Advances, bearings and bounds come from the font at its units per em. Kerning is the JDK layout's with kerning on ({@code kern} feature
 * or table). Coverage is the JDK's antialiased fill of the outline; distance fields are measured from the outline flattened to
 * {@code 0.05} pixels. A JDK font without a file has {@value #JDK_FONT_UNITS_PER_EM} units per em and line metrics of
 * the JDK's.
 */
public class AwtOutlineFont implements OutlineFont {
    /**
     * The units per em of a JDK font read without its file.
     */
    public static final int JDK_FONT_UNITS_PER_EM = 2048;

    /**
     * The largest distance in pixels between a flattened outline and its curves in a distance field.
     */
    private static final double DISTANCE_FIELD_FLATNESS = 0.05;
    private static final double PIXEL_CENTER = 0.5;
    /**
     * The values of a flattened segment (start x, start y, end x, end y) and of a path iterator's segment.
     */
    private static final int SEGMENT_SIZE = 4;
    private static final int PATH_COORDINATE_COUNT = 6;

    private static final int MAXIMUM_VALUE = 0xFF;
    private static final int ALPHA_SHIFT = 24;

    private static final int CODE_POINT_SHIFT = 32;
    private static final long CODE_POINT_MASK = 0xFFFFFFFFL;

    private static final @NotNull FontRenderContext RENDER_CONTEXT = new FontRenderContext(null, true, true);

    /**
     * Reads a TrueType or OpenType font file, or the first font of a collection file.
     *
     * @param contents the complete font file
     * @return the read font, closed by the caller
     * @throws IOException if the JDK reads no font from the file or its line metrics are malformed
     */
    public static @NotNull AwtOutlineFont read(byte @NotNull [] contents) throws IOException {
        OutlineMetrics metrics = OutlineMetrics.read(contents);
        Font[] fonts;

        try {
            fonts = Font.createFonts(new ByteArrayInputStream(contents));
        } catch (FontFormatException exception) {
            throw Exceptions.newIOException(exception, "The JDK reads no font from the file.");
        }

        return new AwtOutlineFont(fonts[0], metrics);
    }

    private static @NotNull OutlineMetrics createMetrics(@NotNull Font font) {
        LineMetrics line = font.deriveFont((float) JDK_FONT_UNITS_PER_EM).getLineMetrics("", RENDER_CONTEXT);
        int ascender = Math.round(line.getAscent());
        int descender = Math.round(line.getDescent());

        return new OutlineMetrics(JDK_FONT_UNITS_PER_EM, ascender, -descender, Math.round(line.getLeading()), ascender, descender);
    }

    private static long createPairKey(int leftCodePoint, int rightCodePoint) {
        return (long) leftCodePoint << CODE_POINT_SHIFT | rightCodePoint & CODE_POINT_MASK;
    }

    /**
     * Flattens an outline into line segments, each closed contour back to its start.
     *
     * @param outline the outline in pixels
     * @return the segments, four values each: start x, start y, end x, end y
     */
    private static double @NotNull [] flatten(@NotNull Shape outline) {
        List<double[]> segments = new ArrayList<>();
        double[] coordinates = new double[PATH_COORDINATE_COUNT];
        double startX = 0;
        double startY = 0;
        double lastX = 0;
        double lastY = 0;

        PathIterator iterator = new FlatteningPathIterator(outline.getPathIterator(null), DISTANCE_FIELD_FLATNESS);

        while (!iterator.isDone()) {
            int type = iterator.currentSegment(coordinates);

            if (type == PathIterator.SEG_MOVETO) {
                startX = coordinates[0];
                startY = coordinates[1];
                lastX  = startX;
                lastY  = startY;
            } else if (type == PathIterator.SEG_LINETO) {
                segments.add(new double[]{lastX, lastY, coordinates[0], coordinates[1]});

                lastX = coordinates[0];
                lastY = coordinates[1];
            } else if (type == PathIterator.SEG_CLOSE) {
                segments.add(new double[]{lastX, lastY, startX, startY});

                lastX = startX;
                lastY = startY;
            }

            iterator.next();
        }

        double[] flattened = new double[segments.size() * SEGMENT_SIZE];

        for (int index = 0; index < segments.size(); index++) {
            System.arraycopy(segments.get(index), 0, flattened, index * SEGMENT_SIZE, SEGMENT_SIZE);
        }

        return flattened;
    }

    private static double findSquaredDistance(double @NotNull [] segments, double pointX, double pointY) {
        double nearest = Double.MAX_VALUE;

        for (int index = 0; index < segments.length; index += SEGMENT_SIZE) {
            double startX = segments[index];
            double startY = segments[index + 1];
            double deltaX = segments[index + 2] - startX;
            double deltaY = segments[index + 3] - startY;
            double lengthSquared = deltaX * deltaX + deltaY * deltaY;
            double along = lengthSquared == 0 ? 0 : Math.clamp(((pointX - startX) * deltaX + (pointY - startY) * deltaY) / lengthSquared, 0, 1);
            double offsetX = startX + along * deltaX - pointX;
            double offsetY = startY + along * deltaY - pointY;

            nearest = Math.min(nearest, offsetX * offsetX + offsetY * offsetY);
        }

        return nearest;
    }


    private final @NotNull OutlineMetrics metrics;

    /**
     * The font at one point per font unit, and the same with kerning on.
     */
    private final @NotNull Font unitFont;
    private final @NotNull Font kernedFont;

    /**
     * The glyph of each character read so far, and the kerning of each pair, by {@link #createPairKey}.
     */
    private final @NotNull Map<@NotNull Integer, @NotNull GlyphVector> glyphs;
    private final @NotNull Map<@NotNull Long, @NotNull Integer> kernings;

    /**
     * Creates an {@link AwtOutlineFont} instance of a JDK font without its file, with {@value #JDK_FONT_UNITS_PER_EM} units per em and the
     * JDK's line metrics: ascent, descent and leading.
     *
     * @param font the JDK font, of any size
     */
    public AwtOutlineFont(@NotNull Font font) {
        this(font, createMetrics(font));
    }

    /**
     * Creates an {@link AwtOutlineFont} instance.
     *
     * @param font    the JDK font, of any size
     * @param metrics the line metrics in font units
     */
    public AwtOutlineFont(@NotNull Font font, @NotNull OutlineMetrics metrics) {
        this.metrics = metrics;

        this.unitFont   = font.deriveFont((float) metrics.getUnitsPerEm());
        this.kernedFont = this.unitFont.deriveFont(Map.of(TextAttribute.KERNING, TextAttribute.KERNING_ON));

        this.glyphs   = new HashMap<>();
        this.kernings = new HashMap<>();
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
        return this.unitFont.canDisplay(codePoint);
    }

    /**
     * Returns how far the pen moves after a character.
     *
     * @param codePoint the Unicode code point
     * @return the advance in font units
     */
    @Override
    public int getAdvance(int codePoint) {
        return Math.round(this.getGlyphMetrics(codePoint).getAdvanceX());
    }

    /**
     * Returns the distance from the pen to the left edge of a character's glyph.
     *
     * @param codePoint the Unicode code point
     * @return the left side bearing in font units
     */
    @Override
    public int getLeftBearing(int codePoint) {
        return Math.round(this.getGlyphMetrics(codePoint).getLSB());
    }

    /**
     * Finds the bounding box of a character's glyph: the bounds of its outline.
     *
     * @param codePoint the Unicode code point
     * @return the bounds in font units, or {@code null} if the glyph has no outline
     */
    @Override
    public @Nullable GlyphBounds findBounds(int codePoint) {
        Rectangle2D bounds = this.getOutline(codePoint).getBounds2D();

        if (bounds.isEmpty()) {
            return null;
        }

        return new GlyphBounds((int) Math.round(bounds.getMinX()), (int) Math.round(-bounds.getMaxY()),
                               (int) Math.round(bounds.getMaxX()), (int) Math.round(-bounds.getMinY()));
    }

    /**
     * Returns the kerning between two characters: the font units added to the advance of the left one when the right one follows it, as the
     * JDK layout places the pair with kerning on and off.
     *
     * @param leftCodePoint  the Unicode code point of the left character
     * @param rightCodePoint the Unicode code point of the right character
     * @return the kerning in font units, {@code 0} without any or when the pair lays out as other than two glyphs
     */
    @Override
    public synchronized int getKerning(int leftCodePoint, int rightCodePoint) {
        long key = createPairKey(leftCodePoint, rightCodePoint);
        Integer known = this.kernings.get(key);

        if (known != null) {
            return known;
        }

        char[] pair = new StringBuilder().appendCodePoint(leftCodePoint).appendCodePoint(rightCodePoint).toString().toCharArray();
        GlyphVector kerned = this.kernedFont.layoutGlyphVector(RENDER_CONTEXT, pair, 0, pair.length, Font.LAYOUT_LEFT_TO_RIGHT);
        GlyphVector plain = this.unitFont.layoutGlyphVector(RENDER_CONTEXT, pair, 0, pair.length, Font.LAYOUT_LEFT_TO_RIGHT);
        int kerning = 0;

        if (kerned.getNumGlyphs() == 2 && plain.getNumGlyphs() == 2) {
            kerning = (int) Math.round(kerned.getGlyphPosition(1).getX() - plain.getGlyphPosition(1).getX());
        }

        this.kernings.put(key, kerning);

        return kerning;
    }


    /**
     * Rasterizes the coverage of a character's glyph: the JDK's antialiased fill of its outline. The image spans the pixels the outline's
     * bounds touch.
     *
     * @param codePoint the Unicode code point
     * @param scale     the pixels per font unit, greater than {@code 0}
     * @return the coverage image, {@link GlyphImage#EMPTY} if the glyph has no outline
     * @throws IllegalArgumentException if a side of the image would be longer than {@link #MAXIMUM_IMAGE_EXTENT} pixels
     */
    @Override
    public @NotNull GlyphImage renderCoverage(int codePoint, float scale) {
        Shape outline = AffineTransform.getScaleInstance(scale, scale).createTransformedShape(this.getOutline(codePoint));
        Rectangle2D bounds = outline.getBounds2D();

        if (bounds.isEmpty()) {
            return GlyphImage.EMPTY;
        }

        OutlineFont.checkImageSize(bounds.getWidth(), bounds.getHeight());

        int left = (int) Math.floor(bounds.getMinX());
        int top = (int) Math.floor(bounds.getMinY());
        int width = Math.max(1, (int) Math.ceil(bounds.getMaxX()) - left);
        int height = Math.max(1, (int) Math.ceil(bounds.getMaxY()) - top);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();

        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            graphics.setColor(Color.WHITE);
            graphics.translate(-left, -top);
            graphics.fill(outline);
        } finally {
            graphics.dispose();
        }

        int[] colors = image.getRGB(0, 0, width, height, null, 0, width);
        byte[] texels = new byte[colors.length];

        for (int index = 0; index < colors.length; index++) {
            texels[index] = (byte) (colors[index] >>> ALPHA_SHIFT);
        }

        return new GlyphImage(width, height, left, top, texels);
    }

    /**
     * Makes the signed distance field of a character's glyph: each byte is {@code edgeValue} plus the distance from its pixel centre to the
     * outline times {@code distanceScale}, positive inside, clamped to {@code 0} to {@code 255}. The image spans the pixels the outline's bounds
     * touch, widened by the padding on each side.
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
        Shape outline = AffineTransform.getScaleInstance(scale, scale).createTransformedShape(this.getOutline(codePoint));
        Rectangle2D bounds = outline.getBounds2D();

        if (bounds.isEmpty()) {
            return GlyphImage.EMPTY;
        }

        OutlineFont.checkImageSize(bounds.getWidth() + 2.0 * padding, bounds.getHeight() + 2.0 * padding);

        int left = (int) Math.floor(bounds.getMinX()) - padding;
        int top = (int) Math.floor(bounds.getMinY()) - padding;
        int width = (int) Math.ceil(bounds.getMaxX()) + padding - left;
        int height = (int) Math.ceil(bounds.getMaxY()) + padding - top;
        double[] segments = flatten(outline);
        byte[] texels = new byte[width * height];

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double pointX = left + x + PIXEL_CENTER;
                double pointY = top + y + PIXEL_CENTER;
                double distance = Math.sqrt(findSquaredDistance(segments, pointX, pointY));
                double value = edgeValue + (outline.contains(pointX, pointY) ? distance : -distance) * distanceScale;

                texels[y * width + x] = (byte) Math.clamp(Math.round(value), 0, MAXIMUM_VALUE);
            }
        }

        return new GlyphImage(width, height, left, top, texels);
    }

    private @NotNull GlyphMetrics getGlyphMetrics(int codePoint) {
        return this.getGlyph(codePoint).getGlyphMetrics(0);
    }

    private @NotNull Shape getOutline(int codePoint) {
        return this.getGlyph(codePoint).getGlyphOutline(0);
    }

    private synchronized @NotNull GlyphVector getGlyph(int codePoint) {
        GlyphVector glyph = this.glyphs.get(codePoint);

        if (glyph == null) {
            glyph = this.unitFont.createGlyphVector(RENDER_CONTEXT, Character.toChars(codePoint));
            this.glyphs.put(codePoint, glyph);
        }

        return glyph;
    }


    /**
     * Disposes resources.
     * <p>
     * Releases the glyphs read so far; the JDK owns the font.
     */
    @Override
    public synchronized void close() {
        this.glyphs.clear();
        this.kernings.clear();
    }
}
