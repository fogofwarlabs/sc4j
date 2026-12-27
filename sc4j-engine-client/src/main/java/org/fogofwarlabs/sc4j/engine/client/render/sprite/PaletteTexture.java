package org.fogofwarlabs.sc4j.engine.client.render.sprite;

import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.residency.GpuSource;
import org.fogofwarlabs.sc4j.engine.client.render.upload.GpuPreparation;
import org.fogofwarlabs.sc4j.engine.client.render.upload.GpuPrepared;
import org.fogofwarlabs.sc4j.engine.client.render.upload.GpuResource;
import org.fogofwarlabs.sc4j.engine.client.render.upload.PrepareContext;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Palette;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * Holds the colours of a {@link Palette} as a texture of one row of {@value Palette#MAXIMUM_SIZE} {@link TexelFormat#RGBA8} texels, sampled
 * nearest, that a canvas draws an indexed colour layer through ({@link SpriteDraw#setPalette}); the entries past the palette's size are
 * transparent. A drawer tracks the palette's source in a residency pool and acquires it ({@link #source}).
 */
public final class PaletteTexture implements GpuResource {
    private static final int RGBA_BYTES = 4;
    private static final int GREEN_OFFSET = 1;
    private static final int BLUE_OFFSET = 2;
    private static final int ALPHA_OFFSET = 3;

    private static final int ALPHA_SHIFT = 24;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;

    /**
     * Makes the preparations of one palette; sources of the same palette instance are equal, so a pool tracks one entry per palette.
     */
    private static final class Source implements GpuSource<PaletteTexture> {
        private final @NotNull Palette palette;

        private Source(@NotNull Palette palette) {
            this.palette = palette;
        }

        /**
         * Creates a {@link GpuPreparation} instance of the resource.
         *
         * @return the created {@link GpuPreparation} instance
         */
        @Override
        public @NotNull GpuPreparation<PaletteTexture> createPreparation() {
            return new Preparation(this.palette);
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof Source source && source.palette == this.palette;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this.palette);
        }
    }

    /**
     * Stages the colours of a palette as RGBA bytes.
     */
    private static final class Preparation implements GpuPreparation<PaletteTexture> {
        private final @NotNull Palette palette;

        private Preparation(@NotNull Palette palette) {
            this.palette = palette;
        }

        /**
         * Returns the bytes the preparation expects to stage, which the upload service admits against its staged byte limit.
         *
         * @return the bytes of one row of the palette's texels
         */
        @Override
        public long getEstimatedBytes() {
            return TexelFormat.RGBA8.getDataSize(Palette.MAXIMUM_SIZE, 1);
        }

        /**
         * Prepares the data on a background thread: stages the colours as RGBA texels, converted where the device stores another format.
         *
         * @param context the context of the preparation: its reads, staging memory and the device's layouts
         * @return the prepared upload
         */
        @Override
        public @NotNull GpuPrepared<PaletteTexture> prepare(@NotNull PrepareContext context) {
            TextureLayout layout = context.createLayout(TextureSpec.of(Palette.MAXIMUM_SIZE, 1, TexelFormat.RGBA8));
            MemorySegment requested = context.allocateStaging((long) Palette.MAXIMUM_SIZE * RGBA_BYTES);

            for (int index = 0; index < this.palette.getSize(); index++) {
                int color = this.palette.getColor(index);
                long offset = (long) index * RGBA_BYTES;

                requested.set(ValueLayout.JAVA_BYTE, offset, (byte) (color >>> RED_SHIFT));
                requested.set(ValueLayout.JAVA_BYTE, offset + GREEN_OFFSET, (byte) (color >>> GREEN_SHIFT));
                requested.set(ValueLayout.JAVA_BYTE, offset + BLUE_OFFSET, (byte) color);
                requested.set(ValueLayout.JAVA_BYTE, offset + ALPHA_OFFSET, (byte) (color >>> ALPHA_SHIFT));
            }

            MemorySegment texels = layout.convert(0, requested, context.getArena());

            return new Prepared(this.palette, layout, texels, requested.byteSize() + (layout.isConverted() ? texels.byteSize() : 0));
        }
    }

    /**
     * Holds the staged texels of a palette until they are committed.
     */
    private static final class Prepared implements GpuPrepared<PaletteTexture> {
        private final @NotNull Palette palette;
        private final @NotNull TextureLayout layout;
        private final @NotNull MemorySegment texels;
        private final long stagedBytes;

        private Prepared(@NotNull Palette palette, @NotNull TextureLayout layout, @NotNull MemorySegment texels, long stagedBytes) {
            this.palette     = palette;
            this.layout      = layout;
            this.texels      = texels;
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
         * @return the bytes in the device's stored format
         */
        @Override
        public long getDeviceBytes() {
            return this.layout.getStoredSize();
        }

        /**
         * Creates and writes the GPU objects of the resource: the texture and its row. A failure closes the texture.
         *
         * @param device the device to create the objects on
         * @return the committed resource, owned by the caller
         * @throws IllegalStateException if the device fails
         */
        @Override
        public @NotNull PaletteTexture commit(@NotNull GraphicsDevice device) {
            Texture texture = device.createTexture(this.layout, TextureSampling.NEAREST);

            try {
                texture.writeLevel(0, 0, 0, Palette.MAXIMUM_SIZE, 1, this.texels);
            } catch (RuntimeException exception) {
                texture.close();

                throw exception;
            }

            return new PaletteTexture(this.palette, texture);
        }

        /**
         * Disposes resources: the staged texels live in the context's arena, which the upload service closes.
         */
        @Override
        public void close() {
            // Nothing of its own to free.
        }
    }

    /**
     * Creates a {@link GpuSource} instance of a palette's texture. Sources of the same palette instance are equal, so tracking the palette again
     * in a pool gives the same entry ({@link org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool#track}).
     *
     * @param palette the palette
     * @return the created {@link GpuSource} instance
     */
    public static @NotNull GpuSource<PaletteTexture> source(@NotNull Palette palette) {
        return new Source(palette);
    }


    private final @NotNull Palette palette;
    private final @NotNull Texture texture;

    private PaletteTexture(@NotNull Palette palette, @NotNull Texture texture) {
        this.palette = palette;
        this.texture = texture;
    }

    /**
     * @return the palette of the texture
     */
    public @NotNull Palette getPalette() {
        return this.palette;
    }

    /**
     * @return the texture of one row of {@value Palette#MAXIMUM_SIZE} colours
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
