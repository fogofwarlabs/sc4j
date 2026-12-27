package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the bytes of the GPU data a {@link GraphicsDevice} created and has not released ({@link GraphicsDevice#getMemory}), by kind: textures,
 * texture arrays, and texture and vertex buffers. Texture sizes are the stored sizes of their layouts over every level and layer
 * ({@link TextureLayout#getStoredSize()}); copies a driver keeps in system memory are not counted.
 */
public final class GraphicsMemory {
    private final long textureBytes;
    private final long arrayBytes;
    private final long bufferBytes;

    /**
     * Creates a {@link GraphicsMemory} instance.
     *
     * @param textureBytes the bytes of the textures
     * @param arrayBytes   the bytes of the texture arrays
     * @param bufferBytes  the bytes of the texture and vertex buffers
     */
    public GraphicsMemory(long textureBytes, long arrayBytes, long bufferBytes) {
        this.textureBytes = textureBytes;
        this.arrayBytes   = arrayBytes;
        this.bufferBytes  = bufferBytes;
    }

    /**
     * @return the bytes of the textures
     */
    public long getTextureBytes() {
        return this.textureBytes;
    }

    /**
     * @return the bytes of the texture arrays
     */
    public long getArrayBytes() {
        return this.arrayBytes;
    }

    /**
     * @return the bytes of the texture and vertex buffers
     */
    public long getBufferBytes() {
        return this.bufferBytes;
    }


    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the bytes of the textures, the arrays and the buffers.
     */
    @Override
    public @NotNull String toString() {
        return "textures " + this.textureBytes + ", arrays " + this.arrayBytes + ", buffers " + this.bufferBytes;
    }
}
