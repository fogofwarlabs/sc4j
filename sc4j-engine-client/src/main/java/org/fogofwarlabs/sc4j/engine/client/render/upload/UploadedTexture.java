package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.jetbrains.annotations.NotNull;

/**
 * Holds one committed texture, such as a font atlas ({@link FontAtlasPreparation}) or a picture ({@link PicturePreparation}). Closing closes
 * the texture.
 */
public final class UploadedTexture implements GpuResource {
    private final @NotNull Texture texture;

    /**
     * Creates a {@link UploadedTexture} instance that owns a texture.
     *
     * @param texture the texture
     */
    public UploadedTexture(@NotNull Texture texture) {
        this.texture = texture;
    }

    /**
     * @return the texture
     */
    public @NotNull Texture getTexture() {
        return this.texture;
    }

    /**
     * @return the bytes the device stores for the texture, in its stored format
     */
    @Override
    public long getDeviceBytes() {
        return this.texture.getLayout().getStoredSize();
    }


    /**
     * Disposes resources: closes the texture. Closing again does nothing.
     */
    @Override
    public void close() {
        this.texture.close();
    }
}
