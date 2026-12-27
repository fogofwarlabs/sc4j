package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the texels of one layer of a sprite sheet: uncompressed pixels ({@link PixelStorage}) or compressed blocks ({@link BlockStorage}),
 * each mip level as {@link ByteContent}. Level {@code 0} is the full picture; level {@code n} has the size of level {@code 0} halved
 * {@code n} times, at least one texel ({@link TexelFormat#getLevelExtent}). A storage never changes. The engine declares every kind of
 * storage, so a graphics device handles every kind.
 */
public sealed interface LayerStorage permits PixelStorage, BlockStorage {
    /**
     * @return how the texels are stored
     */
    @NotNull TexelFormat getTexelFormat();

    /**
     * @return the width of level {@code 0} in texels, at least {@code 1}
     */
    int getWidth();

    /**
     * @return the height of level {@code 0} in texels, at least {@code 1}
     */
    int getHeight();

    /**
     * @return the number of mip levels, at least {@code 1}
     */
    int getLevelCount();

    /**
     * Returns the bytes of one level.
     *
     * @param level the mip level
     * @return the bytes, {@link TexelFormat#getLevelSize} of them
     * @throws IndexOutOfBoundsException if the storage has no such level
     */
    @NotNull ByteContent getLevel(int level);

    /**
     * @return the number of bytes of all levels
     */
    long getByteSize();


    /**
     * Reads a rectangle of a level as packed {@code 0xAARRGGBB} pixels with straight alpha, decoding compressed texels. A one-channel texel
     * reads as an opaque pixel with its value in red and the other colour channels {@code 0}.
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
    void readArgb(int level, int x, int y, int width, int height, int @NotNull [] destination, int offset) throws IOException;
}
