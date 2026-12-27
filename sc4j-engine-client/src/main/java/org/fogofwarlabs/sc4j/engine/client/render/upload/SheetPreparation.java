package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Prepares the textures of the layers of a sprite sheet that a set of roles names ({@link SheetTextures}): each layer's levels, up to the
 * options' limit, are read, converted where the device stores another format, and committed as one texture per role. A role the sheet has no
 * layer of is skipped. Resident level bytes are uploaded without a copy.
 */
public final class SheetPreparation implements GpuPreparation<SheetTextures> {
    /**
     * Holds the staged levels of the prepared layers.
     */
    private static final class Prepared implements GpuPrepared<SheetTextures> {
        private final @NotNull SpriteLayout layout;
        private final @NotNull TextureSampling sampling;

        private final @NotNull List<@NotNull LayerRole> roles;
        private final @NotNull List<@NotNull TextureLayout> layouts;
        private final @NotNull List<@NotNull MemorySegment @NotNull []> levels;

        private final long stagedBytes;

        private Prepared(@NotNull SpriteLayout layout, @NotNull TextureSampling sampling,
                         @NotNull List<@NotNull LayerRole> roles, @NotNull List<@NotNull TextureLayout> layouts,
                         @NotNull List<@NotNull MemorySegment @NotNull []> levels,
                         long stagedBytes) {
            this.layout   = layout;
            this.sampling = sampling;

            this.roles   = roles;
            this.layouts = layouts;
            this.levels  = levels;

            this.stagedBytes = stagedBytes;
        }

        /**
         * @return the bytes of native memory the prepared data holds until it is closed
         */
        @Override
        public long getStagedBytes() {
            return this.stagedBytes;
        }

        /**
         * Returns the bytes the committed resource will hold on the device.
         *
         * @return the bytes in the device's stored formats
         */
        @Override
        public long getDeviceBytes() {
            long bytes = 0;

            for (TextureLayout textureLayout : this.layouts) {
                bytes += textureLayout.getStoredSize();
            }

            return bytes;
        }


        /**
         * Creates and writes the GPU objects of the resource: one texture per prepared layer with its levels. A failure closes the textures
         * already made.
         *
         * @param device the device to create the objects on
         * @return the committed resource, owned by the caller
         * @throws IllegalStateException if the device fails
         */
        @Override
        public @NotNull SheetTextures commit(@NotNull GraphicsDevice device) {
            Map<LayerRole, Texture> textures = new LinkedHashMap<>();

            try {
                for (int index = 0; index < this.roles.size(); index++) {
                    TextureLayout textureLayout = this.layouts.get(index);
                    TextureSpec spec = textureLayout.getSpec();
                    MemorySegment[] data = this.levels.get(index);
                    Texture texture = device.createTexture(textureLayout, this.sampling);

                    textures.put(this.roles.get(index), texture);

                    for (int level = 0; level < data.length; level++) {
                        texture.writeLevel(level, 0, 0, spec.getLevelWidth(level), spec.getLevelHeight(level), data[level]);
                    }
                }
            } catch (RuntimeException exception) {
                for (Texture texture : textures.values()) {
                    IgnoreException.execute(
                            texture::close
                    );
                }

                throw exception;
            }

            return new SheetTextures(this.layout, textures);
        }


        /**
         * Disposes resources: the staged levels live in the context's arena, which the upload service closes.
         */
        @Override
        public void close() {
            // Nothing of its own to free.
        }
    }


    private final @NotNull SpriteSheet sheet;
    private final @NotNull RoleSet roles;
    private final @NotNull SheetTextureOptions options;

    /**
     * Creates a {@link SheetPreparation} instance.
     *
     * @param sheet   the sprite sheet
     * @param roles   the roles whose layers become textures; roles without a layer are skipped
     * @param options the sampling and level limit of the textures
     */
    public SheetPreparation(@NotNull SpriteSheet sheet, @NotNull RoleSet roles, @NotNull SheetTextureOptions options) {
        this.sheet   = sheet;
        this.roles   = roles;
        this.options = options;
    }

    /**
     * @return the sprite sheet
     */
    public @NotNull SpriteSheet getSheet() {
        return this.sheet;
    }

    /**
     * @return the roles whose layers become textures
     */
    public @NotNull RoleSet getRoles() {
        return this.roles;
    }

    /**
     * @return the sampling and level limit of the textures
     */
    public @NotNull SheetTextureOptions getOptions() {
        return this.options;
    }

    /**
     * Returns the bytes of the uploaded levels of the named layers as the data gives them, before a conversion.
     *
     * @return the bytes of the uploaded levels
     */
    @Override
    public long getEstimatedBytes() {
        long bytes = 0;

        for (LayerRole role : this.roles.getRoles()) {
            SheetLayer layer = this.sheet.findLayer(role);

            if (layer == null) {
                continue;
            }

            LayerStorage storage = layer.getStorage();
            int levelCount = this.options.getLevelCount(storage);

            for (int level = 0; level < levelCount; level++) {
                bytes += storage.getLevel(level).getByteSize();
            }
        }

        return bytes;
    }


    /**
     * Prepares the data on a background thread: reads the uploaded levels of the named layers and converts them where the device stores
     * another format. It makes no GPU calls.
     *
     * @param context the context of the preparation: its reads, staging memory and the device's layouts
     * @return the prepared upload
     * @throws IOException if a level cannot be read
     */
    @Override
    public @NotNull GpuPrepared<SheetTextures> prepare(@NotNull PrepareContext context) throws IOException {
        List<LayerRole> preparedRoles = new ArrayList<>();
        List<TextureLayout> layouts = new ArrayList<>();
        List<MemorySegment[]> levels = new ArrayList<>();
        long stagedBytes = 0;

        for (LayerRole role : this.roles.getRoles()) {
            SheetLayer layer = this.sheet.findLayer(role);

            if (layer == null) {
                continue;
            }

            TextureLayout layout = context.createLayout(this.options.createSpec(layer));
            MemorySegment[] data = new MemorySegment[layout.getSpec().getLevelCount()];

            for (int level = 0; level < data.length; level++) {
                ByteContent content = layer.getStorage().getLevel(level);
                MemorySegment requested = PrepareUtils.readLevel(context, content);

                data[level] = layout.convert(level, requested, context.getArena());
                stagedBytes += PrepareUtils.getStagedSize(content) + (layout.isConverted() ? data[level].byteSize() : 0);
            }

            preparedRoles.add(role);
            layouts.add(layout);
            levels.add(data);
        }

        return new Prepared(this.sheet.getLayout(), this.options.getSampling(), preparedRoles, layouts, levels, stagedBytes);
    }
}
