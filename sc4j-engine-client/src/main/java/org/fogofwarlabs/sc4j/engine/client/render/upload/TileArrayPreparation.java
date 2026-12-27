package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TileGraphics;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.util.ArrayList;
import java.util.List;

/**
 * Prepares the tiles of a tileset as layers of texture arrays ({@link TileTextures}), one tile per layer in the format of the tile storage:
 * palette indices as {@link TexelFormat#R8}, colours as {@link TexelFormat#RGBA8}. A tileset with more tiles than the device's arrays hold
 * ({@link org.fogofwarlabs.sc4j.engine.client.render.GraphicsCapabilities#getMaximumArrayLayers}) spans several arrays. Level {@code 0} is
 * uploaded.
 */
public final class TileArrayPreparation implements GpuPreparation<TileTextures> {
    /**
     * Holds the staged tiles of every array.
     */
    private static final class Prepared implements GpuPrepared<TileTextures> {
        private final @NotNull TextureSampling sampling;
        private final @NotNull List<@NotNull TextureLayout> layouts;
        private final @NotNull List<@NotNull MemorySegment @NotNull []> layers;

        private final int layersPerArray;
        private final int tileCount;
        private final long stagedBytes;

        private Prepared(@NotNull TextureSampling sampling,
                         @NotNull List<@NotNull TextureLayout> layouts, @NotNull List<@NotNull MemorySegment @NotNull []> layers,
                         int layersPerArray, int tileCount, long stagedBytes) {
            this.sampling = sampling;
            this.layouts  = layouts;
            this.layers   = layers;

            this.layersPerArray = layersPerArray;
            this.tileCount      = tileCount;
            this.stagedBytes    = stagedBytes;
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

            for (TextureLayout layout : this.layouts) {
                bytes += layout.getStoredSize();
            }

            return bytes;
        }


        /**
         * Creates and writes the GPU objects of the resource: the arrays and their layers. A failure closes the arrays already made.
         *
         * @param device the device to create the objects on
         * @return the committed resource, owned by the caller
         * @throws IllegalStateException if the device fails
         */
        @Override
        public @NotNull TileTextures commit(@NotNull GraphicsDevice device) {
            List<TextureArray> arrays = new ArrayList<>(this.layouts.size());

            try {
                for (int index = 0; index < this.layouts.size(); index++) {
                    TextureArray array = device.createTextureArray(this.layouts.get(index), this.sampling);
                    MemorySegment[] data = this.layers.get(index);

                    arrays.add(array);

                    for (int layer = 0; layer < data.length; layer++) {
                        array.writeLayerLevel(layer, 0, data[layer]);
                    }
                }
            } catch (RuntimeException exception) {
                for (TextureArray array : arrays) {
                    IgnoreException.execute(
                            array::close
                    );
                }

                throw exception;
            }

            return new TileTextures(arrays, this.layersPerArray, this.tileCount);
        }


        /**
         * Disposes resources: the staged tiles live in the context's arena, which the upload service closes.
         */
        @Override
        public void close() {
            // Nothing of its own to free.
        }
    }


    private final @NotNull TileGraphics graphics;
    private final @NotNull TextureSampling sampling;

    /**
     * Creates a {@link TileArrayPreparation} instance.
     *
     * @param graphics the tile graphics
     * @param sampling the sampling of the arrays
     */
    public TileArrayPreparation(@NotNull TileGraphics graphics, @NotNull TextureSampling sampling) {
        this.graphics = graphics;
        this.sampling = sampling;
    }

    /**
     * Returns the bytes of the tile strip.
     *
     * @return the bytes of level {@code 0} of the tile strip
     */
    @Override
    public long getEstimatedBytes() {
        return this.graphics.getPixels().getLevel(0).getByteSize();
    }


    /**
     * Prepares the data on a background thread: reads the tile strip once, splits it into arrays of at most the device's layers and converts
     * the tiles where the device stores another format. It makes no GPU calls.
     *
     * @param context the context of the preparation: its reads, staging memory and the device's layouts
     * @return the prepared upload
     * @throws IOException if the tile strip cannot be read or the device holds no texture array layers
     */
    @Override
    public @NotNull GpuPrepared<TileTextures> prepare(@NotNull PrepareContext context) throws IOException {
        PixelStorage pixels = this.graphics.getPixels();
        TexelFormat format = pixels.getTexelFormat();
        int tileWidth = this.graphics.getTileWidth();
        int tileHeight = this.graphics.getTileHeight();
        int tileCount = this.graphics.getTileCount();
        int layersPerArray = Math.min(tileCount, context.getCapabilities().getMaximumArrayLayers());
        long tileBytes = format.getDataSize(tileWidth, tileHeight);

        if (tileCount > 0 && layersPerArray < 1) {
            throw Exceptions.newIOException("The device holds no texture array layers.");
        }

        ByteContent content = pixels.getLevel(0);
        MemorySegment strip = PrepareUtils.readLevel(context, content);
        long stagedBytes = PrepareUtils.getStagedSize(content);

        List<TextureLayout> layouts = new ArrayList<>();
        List<MemorySegment[]> layers = new ArrayList<>();

        for (int first = 0; first < tileCount; first += layersPerArray) {
            int layerCount = Math.min(layersPerArray, tileCount - first);
            TextureLayout layout = context.createLayout(TextureSpec.of(tileWidth, tileHeight, format).withLayers(layerCount));
            MemorySegment[] data = new MemorySegment[layerCount];

            for (int layer = 0; layer < layerCount; layer++) {
                data[layer] = layout.convert(0, strip.asSlice((first + layer) * tileBytes, tileBytes), context.getArena());
                stagedBytes += layout.isConverted() ? data[layer].byteSize() : 0;
            }

            layouts.add(layout);
            layers.add(data);
        }

        return new Prepared(this.sampling, layouts, layers, layersPerArray, tileCount, stagedBytes);
    }
}
