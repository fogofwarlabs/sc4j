package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

/**
 * Names what an uncompressed pixel of a {@link PixelStorage} means and how it is stored ({@link #getTexelFormat}).
 */
public enum PixelFormat {
    /**
     * One unsigned byte per pixel: an index into a {@link Palette} that the content chooses when it draws.
     */
    INDEXED_8(true, TexelFormat.R8),
    /**
     * One unsigned byte per pixel: an alpha or intensity value, {@code 0} (none) up to {@code 255} (full).
     */
    ALPHA_8(true, TexelFormat.R8),
    /**
     * Four bytes per pixel, red, green, blue and alpha in that memory order, with straight (not premultiplied) alpha; read as a packed
     * {@code 0xAARRGGBB} colour.
     */
    RGBA_8888(false, TexelFormat.RGBA8);

    private final boolean byteStored;
    private final @NotNull TexelFormat texelFormat;

    PixelFormat(boolean byteStored, @NotNull TexelFormat texelFormat) {
        this.byteStored  = byteStored;
        this.texelFormat = texelFormat;
    }

    /**
     * @return {@code true} if a pixel is one unsigned byte, {@code false} if it is a packed colour
     */
    public boolean isByteStored() {
        return this.byteStored;
    }

    /**
     * @return how a pixel is stored: {@link TexelFormat#R8} for one byte, {@link TexelFormat#RGBA8} for a colour
     */
    public @NotNull TexelFormat getTexelFormat() {
        return this.texelFormat;
    }
}
