package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.List;

/**
 * Holds uncompressed pixels of a {@link PixelFormat}: unsigned bytes for {@link PixelFormat#INDEXED_8} and {@link PixelFormat#ALPHA_8}
 * ({@link TexelFormat#R8}), red, green, blue and alpha bytes for {@link PixelFormat#RGBA_8888} ({@link TexelFormat#RGBA8}). Rows are top
 * first, tightly packed.
 * <p>
 * The CPU readers {@link #getValue}, {@link #copyValues} and {@link #copyBytes} read level {@code 0} of resident pixels
 * ({@link ByteContent#findSegment}); {@link #readArgb} reads any level of any pixels.
 */
public final class PixelStorage implements LayerStorage {
    private static final int BYTE_MASK = 0xFF;

    private static final int ALPHA_SHIFT = 24;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;

    private static final int RED_OFFSET = 0;
    private static final int GREEN_OFFSET = 1;
    private static final int BLUE_OFFSET = 2;
    private static final int ALPHA_OFFSET = 3;

    private static final int OPAQUE = 0xFF000000;

    /**
     * Creates a {@link PixelStorage} instance of palette indices with one level.
     *
     * @param width   the width in pixels, at least {@code 1}
     * @param height  the height in pixels, at least {@code 1}
     * @param indices the palette index of each pixel, row-major, copied
     * @return the created {@link PixelStorage} instance
     * @throws IllegalArgumentException if the size is empty or the indices are not {@code width * height}
     */
    public static @NotNull PixelStorage ofIndexed(int width, int height, byte @NotNull [] indices) {
        return ofBytes(PixelFormat.INDEXED_8, width, height, indices);
    }

    /**
     * Creates a {@link PixelStorage} instance of alpha values with one level.
     *
     * @param width  the width in pixels, at least {@code 1}
     * @param height the height in pixels, at least {@code 1}
     * @param alphas the alpha value of each pixel, row-major, copied
     * @return the created {@link PixelStorage} instance
     * @throws IllegalArgumentException if the size is empty or the values are not {@code width * height}
     */
    public static @NotNull PixelStorage ofAlpha(int width, int height, byte @NotNull [] alphas) {
        return ofBytes(PixelFormat.ALPHA_8, width, height, alphas);
    }

    /**
     * Creates a {@link PixelStorage} instance of colours with one level.
     *
     * @param width  the width in pixels, at least {@code 1}
     * @param height the height in pixels, at least {@code 1}
     * @param colors the colour of each pixel, row-major, as {@code 0xAARRGGBB} with straight alpha, copied
     * @return the created {@link PixelStorage} instance
     * @throws IllegalArgumentException if the size is empty or the colours are not {@code width * height}
     */
    public static @NotNull PixelStorage ofRgba(int width, int height, int @NotNull [] colors) {
        checkPixelCount(width, height, colors.length);

        byte[] bytes = new byte[colors.length * TexelFormat.RGBA8.getUnitBytes()];

        for (int index = 0; index < colors.length; index++) {
            int color = colors[index];
            int offset = index * TexelFormat.RGBA8.getUnitBytes();

            bytes[offset + RED_OFFSET]   = (byte) (color >>> RED_SHIFT);
            bytes[offset + GREEN_OFFSET] = (byte) (color >>> GREEN_SHIFT);
            bytes[offset + BLUE_OFFSET]  = (byte) color;
            bytes[offset + ALPHA_OFFSET] = (byte) (color >>> ALPHA_SHIFT);
        }

        return new PixelStorage(PixelFormat.RGBA_8888, width, height, List.of(ByteContent.wrap(MemorySegment.ofArray(bytes))));
    }

    /**
     * Creates a {@link PixelStorage} instance over the bytes of its levels, without a copy.
     *
     * @param format the meaning of a pixel
     * @param width  the width of level {@code 0} in pixels, at least {@code 1}
     * @param height the height of level {@code 0} in pixels, at least {@code 1}
     * @param levels the bytes of each level from level {@code 0}, at least one, each {@link TexelFormat#getLevelSize} bytes
     * @return the created {@link PixelStorage} instance
     * @throws IllegalArgumentException if the size is empty, there is no level or a level has another size
     */
    public static @NotNull PixelStorage of(@NotNull PixelFormat format, int width, int height, @NotNull List<@NotNull ByteContent> levels) {
        return new PixelStorage(format, width, height, levels);
    }

    private static @NotNull PixelStorage ofBytes(@NotNull PixelFormat format, int width, int height, byte @NotNull [] values) {
        checkPixelCount(width, height, values.length);

        return new PixelStorage(format, width, height, List.of(ByteContent.copyOf(values)));
    }

    private static void checkPixelCount(int width, int height, int count) {
        if (width < 1 || height < 1 || (long) width * height != count) {
            throw Exceptions.newIllegalArgumentException("A {0}x{1} storage needs {2} pixels, not {3}.", width, height, (long) width * height, count);
        }
    }

    static void checkLevels(@NotNull TexelFormat format, int width, int height, @NotNull List<@NotNull ByteContent> levels) {
        if (width < 1 || height < 1) {
            throw Exceptions.newIllegalArgumentException("A storage must not be empty: {0}x{1}", width, height);
        }

        if (levels.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("A storage has at least one level.");
        }

        for (int level = 0; level < levels.size(); level++) {
            long expected = format.getLevelSize(width, height, level);

            if (levels.get(level).getByteSize() != expected) {
                throw Exceptions.newIllegalArgumentException("The level {0} has {1} bytes, its {2} texels {3}.",
                                                             level, levels.get(level).getByteSize(), format, expected);
            }
        }
    }

    static void checkRectangle(int levelWidth, int levelHeight, int x, int y, int width, int height, int destinationLength, int offset) {
        if (x < 0 || y < 0 || width < 0 || height < 0 || x + width > levelWidth || y + height > levelHeight) {
            throw Exceptions.newIndexOutOfBoundsException("The rectangle {0}, {1}, {2} by {3} is outside the {4}x{5} level.",
                                                          x, y, width, height, levelWidth, levelHeight);
        }

        if (offset < 0 || (long) offset + (long) width * height > destinationLength) {
            throw Exceptions.newIndexOutOfBoundsException("{0} pixels from {1} do not fit {2}.", (long) width * height, offset, destinationLength);
        }
    }


    private final @NotNull PixelFormat pixelFormat;

    private final int width;
    private final int height;

    private final @NotNull List<@NotNull ByteContent> levels;
    private final long byteSize;

    private PixelStorage(@NotNull PixelFormat pixelFormat, int width, int height, @NotNull List<@NotNull ByteContent> levels) {
        checkLevels(pixelFormat.getTexelFormat(), width, height, levels);

        long size = 0;

        for (ByteContent level : levels) {
            size += level.getByteSize();
        }

        this.pixelFormat = pixelFormat;

        this.width  = width;
        this.height = height;

        this.levels   = List.copyOf(levels);
        this.byteSize = size;
    }

    /**
     * @return what a pixel means
     */
    public @NotNull PixelFormat getPixelFormat() {
        return this.pixelFormat;
    }

    /**
     * @return how the texels are stored, {@link TexelFormat#R8} or {@link TexelFormat#RGBA8}
     */
    @Override
    public @NotNull TexelFormat getTexelFormat() {
        return this.pixelFormat.getTexelFormat();
    }

    /**
     * @return the width of level {@code 0} in pixels, at least {@code 1}
     */
    @Override
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height of level {@code 0} in pixels, at least {@code 1}
     */
    @Override
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the number of mip levels, at least {@code 1}
     */
    @Override
    public int getLevelCount() {
        return this.levels.size();
    }

    /**
     * Returns the bytes of one level.
     *
     * @param level the mip level
     * @return the bytes, {@link TexelFormat#getLevelSize} of them
     * @throws IndexOutOfBoundsException if the storage has no such level
     */
    @Override
    public @NotNull ByteContent getLevel(int level) {
        return this.levels.get(level);
    }

    /**
     * @return the number of bytes of all levels
     */
    @Override
    public long getByteSize() {
        return this.byteSize;
    }


    /**
     * Returns the value of one pixel of level {@code 0}.
     *
     * @param x the column of the pixel
     * @param y the row of the pixel
     * @return the unsigned byte value ({@code 0} up to {@code 255}) of an 8-bit pixel, or the packed {@code 0xAARRGGBB} colour of an RGBA pixel
     * @throws IndexOutOfBoundsException if the pixel is outside level {@code 0}
     * @throws IllegalStateException     if level {@code 0} is not resident
     */
    public int getValue(int x, int y) {
        if (x < 0 || y < 0 || x >= this.width || y >= this.height) {
            throw Exceptions.newIndexOutOfBoundsException("The pixel {0}, {1} is outside the {2}x{3} storage.", x, y, this.width, this.height);
        }

        return this.readValue(this.requireResident(), (long) y * this.width + x);
    }

    /**
     * Copies a rectangle of level {@code 0} as values, each as {@link #getValue} returns it.
     *
     * @param x           the left column of the rectangle
     * @param y           the top row of the rectangle
     * @param width       the width of the rectangle
     * @param height      the height of the rectangle
     * @param destination receives the values row-major, top row first, {@code width} per row
     * @param offset      the index of the first value in the destination
     * @throws IndexOutOfBoundsException if the rectangle is outside level {@code 0} or the destination has too little room
     * @throws IllegalStateException     if level {@code 0} is not resident
     */
    public void copyValues(int x, int y, int width, int height, int @NotNull [] destination, int offset) {
        checkRectangle(this.width, this.height, x, y, width, height, destination.length, offset);

        MemorySegment segment = this.requireResident();

        for (int row = 0; row < height; row++) {
            long source = (long) (y + row) * this.width + x;
            int target = offset + row * width;

            for (int column = 0; column < width; column++) {
                destination[target + column] = this.readValue(segment, source + column);
            }
        }
    }

    /**
     * Copies a rectangle of level {@code 0} of an 8-bit storage as raw bytes.
     *
     * @param x           the left column of the rectangle
     * @param y           the top row of the rectangle
     * @param width       the width of the rectangle
     * @param height      the height of the rectangle
     * @param destination receives the bytes row-major, top row first, {@code width} per row
     * @param offset      the index of the first byte in the destination
     * @throws IndexOutOfBoundsException if the rectangle is outside level {@code 0} or the destination has too little room
     * @throws IllegalStateException     if the storage holds colours or level {@code 0} is not resident
     */
    public void copyBytes(int x, int y, int width, int height, byte @NotNull [] destination, int offset) {
        if (!this.pixelFormat.isByteStored()) {
            throw Exceptions.newIllegalStateException("The storage holds colours, not bytes.");
        }

        checkRectangle(this.width, this.height, x, y, width, height, destination.length, offset);

        MemorySegment segment = this.requireResident();

        for (int row = 0; row < height; row++) {
            MemorySegment.copy(segment, ValueLayout.JAVA_BYTE, (long) (y + row) * this.width + x, destination, offset + row * width, width);
        }
    }

    /**
     * Reads a rectangle of a level as packed {@code 0xAARRGGBB} pixels with straight alpha. An 8-bit pixel reads as an opaque pixel with its
     * value in red and the other colour channels {@code 0}.
     *
     * @param level       the mip level
     * @param x           the left texel of the rectangle
     * @param y           the top texel of the rectangle
     * @param width       the width of the rectangle in texels
     * @param height      the height of the rectangle in texels
     * @param destination receives the rectangle's pixels row-major, top row first, {@code width} per row
     * @param offset      the index of the first pixel in the destination
     * @throws IndexOutOfBoundsException if the storage has no such level, the rectangle is not inside the level or the destination has too little room
     * @throws IOException               if the level's bytes cannot be read
     */
    @Override
    public void readArgb(int level, int x, int y, int width, int height, int @NotNull [] destination, int offset) throws IOException {
        ByteContent content = this.levels.get(level);
        int levelWidth = TexelFormat.getLevelExtent(this.width, level);

        checkRectangle(levelWidth, TexelFormat.getLevelExtent(this.height, level), x, y, width, height, destination.length, offset);

        MemorySegment segment = content.findSegment();

        if (segment != null) {
            this.readArgb(segment, levelWidth, x, y, width, height, destination, offset);

            return;
        }

        try (ContentReadContext context = ContentReadContext.open()) {
            MemorySegment read = context.getArena().allocate(content.getByteSize());

            content.readInto(context, read);
            this.readArgb(read, levelWidth, x, y, width, height, destination, offset);
        }
    }

    private void readArgb(@NotNull MemorySegment segment, int levelWidth,
                          int x, int y, int width, int height,
                          int @NotNull [] destination, int offset) {
        for (int row = 0; row < height; row++) {
            long source = (long) (y + row) * levelWidth + x;
            int target = offset + row * width;

            for (int column = 0; column < width; column++) {
                int value = this.readValue(segment, source + column);

                destination[target + column] = this.pixelFormat.isByteStored() ? OPAQUE | value << RED_SHIFT : value;
            }
        }
    }

    private int readValue(@NotNull MemorySegment segment, long pixel) {
        if (this.pixelFormat.isByteStored()) {
            return segment.get(ValueLayout.JAVA_BYTE, pixel) & BYTE_MASK;
        }

        long offset = pixel * TexelFormat.RGBA8.getUnitBytes();

        return (segment.get(ValueLayout.JAVA_BYTE, offset + ALPHA_OFFSET) & BYTE_MASK) << ALPHA_SHIFT |
               (segment.get(ValueLayout.JAVA_BYTE, offset + RED_OFFSET) & BYTE_MASK) << RED_SHIFT |
               (segment.get(ValueLayout.JAVA_BYTE, offset + GREEN_OFFSET) & BYTE_MASK) << GREEN_SHIFT |
               segment.get(ValueLayout.JAVA_BYTE, offset + BLUE_OFFSET) & BYTE_MASK;
    }

    private @NotNull MemorySegment requireResident() {
        MemorySegment segment = this.levels.getFirst().findSegment();

        if (segment == null) {
            throw Exceptions.newIllegalStateException("The pixels are not resident; read them with readArgb or through their level content.");
        }

        return segment;
    }
}
