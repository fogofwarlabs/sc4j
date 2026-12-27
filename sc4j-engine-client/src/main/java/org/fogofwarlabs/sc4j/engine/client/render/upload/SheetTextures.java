package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.render.SampledTexture;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureArray;
import org.fogofwarlabs.sc4j.engine.client.render.TextureBuffer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.RoleSet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Holds the textures of a sprite sheet's layers by role, with the sheet's geometry ({@link SpriteLayout}), as a {@link SheetPreparation}
 * committed them or a residency pool holds them. Every texture samples a frame by the same atlas rectangle, scaled to its own resolution.
 * Closing closes the textures.
 */
public final class SheetTextures implements GpuResource {
    private static long getStoredSize(@NotNull SampledTexture texture) {
        if (texture instanceof Texture plain) {
            return plain.getLayout().getStoredSize();
        }

        if (texture instanceof TextureArray array) {
            return array.getLayout().getStoredSize();
        }

        if (texture instanceof TextureBuffer buffer) {
            return buffer.getFormat().getDataSize(buffer.getTexelCount(), 1);
        }

        return 0;
    }


    private final @NotNull SpriteLayout layout;
    private final @NotNull Map<@NotNull LayerRole, @NotNull SampledTexture> textures;

    private final @NotNull RoleSet roles;
    private final long deviceBytes;

    /**
     * Creates a {@link SheetTextures} instance that owns textures.
     *
     * @param layout   the geometry of the sheet
     * @param textures the textures by role, copied in their order
     */
    public SheetTextures(@NotNull SpriteLayout layout, @NotNull Map<@NotNull LayerRole, ? extends @NotNull SampledTexture> textures) {
        Map<LayerRole, SampledTexture> copied = new LinkedHashMap<>(textures);
        long bytes = 0;

        for (SampledTexture texture : copied.values()) {
            bytes += getStoredSize(texture);
        }

        this.layout   = layout;
        this.textures = Collections.unmodifiableMap(copied);

        this.roles       = RoleSet.of(copied.keySet().toArray(new LayerRole[0]));
        this.deviceBytes = bytes;
    }

    /**
     * @return the geometry of the sheet
     */
    public @NotNull SpriteLayout getLayout() {
        return this.layout;
    }

    /**
     * @return the roles that have a texture, in order
     */
    public @NotNull RoleSet getRoles() {
        return this.roles;
    }

    /**
     * @return the textures by role, unmodifiable
     */
    public @NotNull Map<@NotNull LayerRole, @NotNull SampledTexture> getTextures() {
        return this.textures;
    }

    /**
     * @return the bytes the device stores for the textures, in their stored formats
     */
    @Override
    public long getDeviceBytes() {
        return this.deviceBytes;
    }


    /**
     * Finds the texture of a role.
     *
     * @param role the role
     * @return the texture, or {@code null} if the role has none
     */
    public @Nullable SampledTexture findTexture(@NotNull LayerRole role) {
        return this.textures.get(role);
    }

    /**
     * Returns the texture of a role.
     *
     * @param role the role
     * @return the texture
     * @throws IllegalArgumentException if the role has no texture
     */
    public @NotNull SampledTexture getTexture(@NotNull LayerRole role) {
        SampledTexture texture = this.textures.get(role);

        if (texture == null) {
            throw Exceptions.newIllegalArgumentException("The sheet has no texture of the role {0}.", role);
        }

        return texture;
    }


    /**
     * Disposes resources: closes the textures. Closing again does nothing.
     */
    @Override
    public void close() {
        for (SampledTexture texture : this.textures.values()) {
            IgnoreException.execute(
                    texture::close
            );
        }
    }
}
