package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelDecoder;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.util.List;

/**
 * Holds block-compressed texels ({@link TexelFormat#isCompressed}) and their mip levels as a graphics device stores them. A renderer
 * uploads the blocks without decoding them where the device stores the format; {@link #readArgb} decodes them on the CPU
 * ({@link TexelDecoder}).
 */
public final class BlockStorage implements LayerStorage {
    /**
     * Creates a {@link BlockStorage} instance over the blocks of its levels, without a copy.
     *
     * @param format the block compression, a compressed format
     * @param width  the width of level {@code 0} in texels, at least {@code 1}
     * @param height the height of level {@code 0} in texels, at least {@code 1}
     * @param levels the blocks of each level from level {@code 0}, at least one, each {@link TexelFormat#getLevelSize} bytes
     * @return the created {@link BlockStorage} instance
     * @throws IllegalArgumentException if the format is not compressed, the size is empty, there is no level or a level has another size
     */
    public static @NotNull BlockStorage of(@NotNull TexelFormat format, int width, int height, @NotNull List<@NotNull ByteContent> levels) {
        return new BlockStorage(format, width, height, levels);
    }


    private final @NotNull TexelFormat format;

    private final int width;
    private final int height;

    private final @NotNull List<@NotNull ByteContent> levels;
    private final long byteSize;

    private BlockStorage(@NotNull TexelFormat format, int width, int height, @NotNull List<@NotNull ByteContent> levels) {
        if (!format.isCompressed()) {
            throw Exceptions.newIllegalArgumentException("A block storage has a block format, not {0}.", format);
        }

        PixelStorage.checkLevels(format, width, height, levels);

        long size = 0;

        for (ByteContent level : levels) {
            size += level.getByteSize();
        }

        this.format = format;

        this.width  = width;
        this.height = height;

        this.levels   = List.copyOf(levels);
        this.byteSize = size;
    }

    /**
     * @return the block compression
     */
    @Override
    public @NotNull TexelFormat getTexelFormat() {
        return this.format;
    }

    /**
     * @return the width of level {@code 0} in texels, at least {@code 1}
     */
    @Override
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height of level {@code 0} in texels, at least {@code 1}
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
     * Returns the blocks of one level.
     *
     * @param level the mip level
     * @return the blocks, {@link TexelFormat#getLevelSize} bytes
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
     * Reads a rectangle of a level as packed {@code 0xAARRGGBB} pixels with straight alpha, decoding the blocks
     * ({@link TexelDecoder#decodeArgb}). A one- or two-channel texel reads as an opaque pixel with its values in red and green and the other
     * colour channels {@code 0}.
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
        int levelHeight = TexelFormat.getLevelExtent(this.height, level);

        PixelStorage.checkRectangle(levelWidth, levelHeight, x, y, width, height, destination.length, offset);

        MemorySegment segment = content.findSegment();

        if (segment != null) {
            TexelDecoder.decodeArgb(this.format, levelWidth, levelHeight, segment, x, y, width, height, destination, offset);

            return;
        }

        try (ContentReadContext context = ContentReadContext.open()) {
            MemorySegment read = context.getArena().allocate(content.getByteSize());

            content.readInto(context, read);
            TexelDecoder.decodeArgb(this.format, levelWidth, levelHeight, read, x, y, width, height, destination, offset);
        }
    }
}
