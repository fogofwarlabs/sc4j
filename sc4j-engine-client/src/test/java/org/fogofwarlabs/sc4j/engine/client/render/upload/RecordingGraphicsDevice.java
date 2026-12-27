package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Wraps a software device for the upload tests: it records the textures and arrays it creates with the texels written to them and their
 * threads, can offer a shared context, gives fences the test signals, and can report fewer array layers.
 */
public final class RecordingGraphicsDevice implements GraphicsDevice {
    /**
     * A fence the test signals.
     */
    static final class ManualFence implements GpuFence {
        private volatile boolean signaled;

        @Override
        public boolean isSignaled() {
            return this.signaled;
        }

        void signal() {
            this.signaled = true;
        }

        @Override
        public void close() {
            // Nothing to free.
        }
    }

    /**
     * A shared context whose device is the recording device.
     */
    final class Context implements SharedGraphicsContext {
        private volatile boolean closed;

        @Override
        public @NotNull GraphicsDevice getDevice() {
            return RecordingGraphicsDevice.this;
        }

        @Override
        public void attach() {
            // The software device needs no context.
        }

        @Override
        public void detach() {
            // The software device needs no context.
        }

        boolean isClosed() {
            return this.closed;
        }

        @Override
        public void close() {
            this.closed = true;
        }
    }

    /**
     * A texture that records the texels of its level writes and the thread that wrote them.
     */
    static final class RecordingTexture implements Texture {
        private final @NotNull Texture delegate;
        private final @NotNull Map<@NotNull Integer, byte @NotNull []> levels;
        private volatile @Nullable String writeThread;
        private volatile boolean closed;

        private RecordingTexture(@NotNull Texture delegate) {
            this.delegate = delegate;
            this.levels   = new ConcurrentHashMap<>();
        }

        byte @Nullable [] findLevel(int level) {
            return this.levels.get(level);
        }

        @Nullable String findWriteThread() {
            return this.writeThread;
        }

        boolean isClosed() {
            return this.closed;
        }

        @Override
        public int getWidth() {
            return this.delegate.getWidth();
        }

        @Override
        public int getHeight() {
            return this.delegate.getHeight();
        }

        @Override
        public @NotNull TexelFormat getFormat() {
            return this.delegate.getFormat();
        }

        @Override
        public @NotNull TextureLayout getLayout() {
            return this.delegate.getLayout();
        }

        @Override
        public @NotNull TextureSampling getSampling() {
            return this.delegate.getSampling();
        }

        @Override
        public void setSampling(@NotNull TextureSampling sampling) {
            this.delegate.setSampling(sampling);
        }

        @Override
        public void writeLevel(int level, int x, int y, int width, int height, @NotNull MemorySegment texels) {
            this.levels.put(level, texels.toArray(ValueLayout.JAVA_BYTE));
            this.writeThread = Thread.currentThread().getName();
            this.delegate.writeLevel(level, x, y, width, height, texels);
        }

        @Override
        public void writeArgbRows(int top, int bottom, int @NotNull [] argb) {
            this.delegate.writeArgbRows(top, bottom, argb);
        }

        @Override
        public void close() {
            this.closed = true;
            this.delegate.close();
        }
    }

    /**
     * A texture array that records the texels written to its layers.
     */
    static final class RecordingArray implements TextureArray {
        private final @NotNull TextureArray delegate;
        private final @NotNull Map<@NotNull Integer, byte @NotNull []> layers;
        private volatile boolean closed;

        private RecordingArray(@NotNull TextureArray delegate) {
            this.delegate = delegate;
            this.layers   = new ConcurrentHashMap<>();
        }

        byte @Nullable [] findLayer(int layer) {
            return this.layers.get(layer);
        }

        boolean isClosed() {
            return this.closed;
        }

        @Override
        public int getWidth() {
            return this.delegate.getWidth();
        }

        @Override
        public int getHeight() {
            return this.delegate.getHeight();
        }

        @Override
        public int getLayerCount() {
            return this.delegate.getLayerCount();
        }

        @Override
        public @NotNull TexelFormat getFormat() {
            return this.delegate.getFormat();
        }

        @Override
        public @NotNull TextureLayout getLayout() {
            return this.delegate.getLayout();
        }

        @Override
        public @NotNull TextureSampling getSampling() {
            return this.delegate.getSampling();
        }

        @Override
        public void setSampling(@NotNull TextureSampling sampling) {
            this.delegate.setSampling(sampling);
        }

        @Override
        public void writeLayerLevel(int layer, int level, @NotNull MemorySegment texels) {
            if (level == 0) {
                this.layers.put(layer, texels.toArray(ValueLayout.JAVA_BYTE));
            }

            this.delegate.writeLayerLevel(layer, level, texels);
        }

        @Override
        public void close() {
            this.closed = true;
            this.delegate.close();
        }
    }


    private static final int SIZE = 4;

    private final @NotNull ImageGraphicsDevice delegate;
    private final @NotNull GraphicsCapabilities capabilities;
    private final boolean sharedContextOffered;

    private final @NotNull List<@NotNull Context> contexts;
    private final @NotNull List<@NotNull ManualFence> fences;
    private final @NotNull List<@NotNull RecordingTexture> textures;
    private final @NotNull List<@NotNull RecordingArray> arrays;

    /**
     * Creates a {@link RecordingGraphicsDevice} instance.
     *
     * @param sharedContextOffered {@code true} to offer a shared context, {@code false} to offer none
     * @param maximumArrayLayers   the layers of an array the device reports
     */
    public RecordingGraphicsDevice(boolean sharedContextOffered, int maximumArrayLayers) {
        this.delegate = new ImageGraphicsDevice(SIZE, SIZE);

        GraphicsCapabilities base = this.delegate.getCapabilities();

        this.capabilities = new GraphicsCapabilities(base.getDescription(),
                                                     base.getMaximumTextureSize(), maximumArrayLayers,
                                                     base.getMaximumViewportWidth(), base.getMaximumViewportHeight(), base.getMaximumColorTargets(),
                                                     base.getVideoMemory(),
                                                     EnumSet.of(TexelFormat.RGBA8, TexelFormat.R8, TexelFormat.RG8), base.getShaderLanguages(),
                                                     base.canRunShaders());

        this.sharedContextOffered = sharedContextOffered;

        this.contexts = new CopyOnWriteArrayList<>();
        this.fences   = new CopyOnWriteArrayList<>();
        this.textures = new CopyOnWriteArrayList<>();
        this.arrays   = new CopyOnWriteArrayList<>();
    }

    @NotNull List<@NotNull Context> getContexts() {
        return this.contexts;
    }

    @NotNull List<@NotNull ManualFence> getFences() {
        return this.fences;
    }

    @NotNull List<@NotNull RecordingTexture> getTextures() {
        return this.textures;
    }

    @NotNull List<@NotNull RecordingArray> getArrays() {
        return this.arrays;
    }

    @Override
    public @NotNull GraphicsCapabilities getCapabilities() {
        return this.capabilities;
    }

    @Override
    public @NotNull RenderTarget getWindowTarget() {
        return this.delegate.getWindowTarget();
    }

    @Override
    public @NotNull GraphicsMemory getMemory() {
        return this.delegate.getMemory();
    }

    @Override
    public @NotNull DeviceCanvas createCanvas() {
        return this.delegate.createCanvas();
    }

    @Override
    public @NotNull Texture createTexture(@NotNull TextureLayout layout, @NotNull TextureSampling sampling) {
        RecordingTexture texture = new RecordingTexture(this.delegate.createTexture(layout, sampling));

        this.textures.add(texture);

        return texture;
    }

    @Override
    public @NotNull TextureArray createTextureArray(@NotNull TextureLayout layout, @NotNull TextureSampling sampling) {
        RecordingArray array = new RecordingArray(this.delegate.createTextureArray(layout, sampling));

        this.arrays.add(array);

        return array;
    }

    @Override
    public @NotNull TextureBuffer createTextureBuffer(@NotNull TexelFormat format) {
        return this.delegate.createTextureBuffer(format);
    }

    @Override
    public @NotNull RenderTarget createRenderTarget() {
        return this.delegate.createRenderTarget();
    }

    @Override
    public @NotNull ShaderProgram createShaderProgram(@NotNull String name, @NotNull ShaderSource source) {
        return this.delegate.createShaderProgram(name, source);
    }

    @Override
    public @NotNull VertexBuffer createVertexBuffer(@NotNull VertexLayout layout, @NotNull VertexBufferUsage usage) {
        return this.delegate.createVertexBuffer(layout, usage);
    }

    @Override
    public @NotNull GpuTimestamps createTimestamps(int count) {
        return this.delegate.createTimestamps(count);
    }

    @Override
    public @Nullable SharedGraphicsContext createSharedContext() {
        if (!this.sharedContextOffered) {
            return null;
        }

        Context context = new Context();

        this.contexts.add(context);

        return context;
    }

    @Override
    public @NotNull RenderPass beginPass(@NotNull RenderTarget target) {
        return this.delegate.beginPass(target);
    }

    @Override
    public void flush() {
        this.delegate.flush();
    }

    @Override
    public @NotNull GpuFence insertFence() {
        ManualFence fence = new ManualFence();

        this.fences.add(fence);

        return fence;
    }
}
