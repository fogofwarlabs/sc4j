package org.fogofwarlabs.sc4j.engine.client.host;

import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests that frame timing writes CSV rows with GPU phase times read frames later and flushes at the last phase.
 */
final class FrameTimingTest {
    private static final @NotNull List<String> PHASES = List.of("update", "draw", "swap");
    /**
     * The GPU nanoseconds between two written timestamps.
     */
    private static final long GPU_STEP = 2000;
    private static final int GPU_STEP_MICROSECONDS = 2;
    private static final int FRAMES = FrameTiming.GPU_FRAMES + 1;
    /**
     * The CSV columns before the CPU phase columns.
     */
    private static final int LEADING_COLUMNS = 3;
    /**
     * The CSV columns between the CPU and the GPU phase columns.
     */
    private static final int MIDDLE_COLUMNS = 4;

    /**
     * Writes timestamps that advance by {@link #GPU_STEP} per write and are available at once.
     */
    private static final class CountingTimestamps implements GpuTimestamps {
        private final long @NotNull [] values;

        private long clock;
        private boolean closed;

        private CountingTimestamps(int count) {
            this.values = new long[count];

            this.clock  = 0;
            this.closed = false;
        }

        /**
         * @return the number of timestamp slots
         */
        @Override
        public int getCount() {
            return this.values.length;
        }

        /**
         * Records a timestamp in a slot after the commands submitted so far.
         *
         * @param index the slot, from {@code 0} below {@link #getCount()}
         */
        @Override
        public void write(int index) {
                                 this.clock += GPU_STEP;
            this.values[index] = this.clock;
        }

        /**
         * Checks whether the timestamp of a slot is ready to read without waiting.
         *
         * @param index the slot, from {@code 0} below {@link #getCount()}
         * @return {@code true} always
         */
        @Override
        public boolean isAvailable(int index) {
            return true;
        }

        /**
         * Reads the timestamp of a slot; waits for it when it is not available yet.
         *
         * @param index the slot, from {@code 0} below {@link #getCount()}
         * @return the GPU time in nanoseconds
         */
        @Override
        public long read(int index) {
            return this.values[index];
        }

        /**
         * Disposes resources: deletes the timestamp slots. Closing again does nothing.
         */
        @Override
        public void close() {
            this.closed = true;
        }
    }

    /**
     * Creates counting timestamps, counts flushes and passes everything else to a software device.
     */
    private static final class CountingDevice implements GraphicsDevice {
        private static final int SIZE = 1;

        private final @NotNull ImageGraphicsDevice software;

        private @Nullable CountingTimestamps timestamps;
        private int flushes;

        private CountingDevice() {
            this.software = new ImageGraphicsDevice(SIZE, SIZE);

            this.timestamps = null;
            this.flushes    = 0;
        }

        /**
         * @return the limits of the device
         */
        @Override
        public @NotNull GraphicsCapabilities getCapabilities() {
            return this.software.getCapabilities();
        }

        /**
         * @return the target of the window, sized like the window's framebuffer
         */
        @Override
        public @NotNull RenderTarget getWindowTarget() {
            return this.software.getWindowTarget();
        }


        /**
         * Creates a {@link DeviceCanvas} instance that draws the device's textures into its targets.
         *
         * @return the created {@link DeviceCanvas} instance, closed by the caller
         * @throws IllegalStateException if the canvas's shaders cannot be created
         */
        @Override
        public @NotNull DeviceCanvas createCanvas() {
            return this.software.createCanvas();
        }

        /**
         * Creates a {@link Texture} instance with undefined texels.
         *
         * @param width    the width in texels
         * @param height   the height in texels
         * @param format   the texel format
         * @param sampling the sampling
         * @return the created {@link Texture} instance, closed by the caller
         * @throws IllegalArgumentException if a dimension is not positive or above the device's limit, or the device does not take the format
         * @throws IllegalStateException    if the device fails
         */
        @Override
        public @NotNull Texture createTexture(int width, int height, @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
            return this.software.createTexture(width, height, format, sampling);
        }

        /**
         * Creates a {@link TextureArray} instance with undefined texels.
         *
         * @param width      the width of a layer in texels
         * @param height     the height of a layer in texels
         * @param layerCount the number of layers
         * @param format     the texel format
         * @param sampling   the sampling
         * @return the created {@link TextureArray} instance, closed by the caller
         * @throws IllegalArgumentException if a dimension or the layer count is not positive, or the device does not take the format
         * @throws IllegalStateException    if the device fails
         */
        @Override
        public @NotNull TextureArray createTextureArray(int width, int height, int layerCount,
                                                        @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
            return this.software.createTextureArray(width, height, layerCount, format, sampling);
        }

        /**
         * Creates an empty {@link TextureBuffer} instance.
         *
         * @param format the uncompressed texel format
         * @return the created {@link TextureBuffer} instance, closed by the caller
         * @throws IllegalArgumentException if the format is compressed
         * @throws IllegalStateException    if the device fails
         */
        @Override
        public @NotNull TextureBuffer createTextureBuffer(@NotNull TextureFormat format) {
            return this.software.createTextureBuffer(format);
        }

        /**
         * Creates a {@link RenderTarget} instance without color targets.
         *
         * @return the created {@link RenderTarget} instance, closed by the caller
         * @throws IllegalStateException if the device fails
         */
        @Override
        public @NotNull RenderTarget createRenderTarget() {
            return this.software.createRenderTarget();
        }

        /**
         * Creates a {@link ShaderProgram} instance: compiles a vertex and a fragment stage and links them. A failing step leaves no GPU object
         * behind.
         *
         * @param name   the program name that the failure messages start with
         * @param source the sources of the stages, in a language of {@link GraphicsCapabilities#getShaderLanguages}
         * @return the created {@link ShaderProgram} instance, closed by the caller
         * @throws IllegalArgumentException if the device does not compile the language of the sources
         * @throws IllegalStateException    if a stage does not compile or the program does not link
         */
        @Override
        public @NotNull ShaderProgram createShaderProgram(@NotNull String name, @NotNull ShaderSource source) {
            return this.software.createShaderProgram(name, source);
        }

        /**
         * Creates a {@link VertexBuffer} instance without storage.
         *
         * @param layout the layout of the vertices
         * @param usage  how often the vertices change
         * @return the created {@link VertexBuffer} instance, closed by the caller
         * @throws IllegalStateException if the device fails
         */
        @Override
        public @NotNull VertexBuffer createVertexBuffer(@NotNull VertexLayout layout, @NotNull VertexBufferUsage usage) {
            return this.software.createVertexBuffer(layout, usage);
        }

        /**
         * Creates a {@link GpuTimestamps} instance.
         *
         * @param count the number of timestamp slots
         * @return the created {@link GpuTimestamps} instance, closed by the caller
         */
        @Override
        public @NotNull GpuTimestamps createTimestamps(int count) {
            this.timestamps = new CountingTimestamps(count);

            return this.timestamps;
        }

        /**
         * Creates a {@link SharedGraphicsContext} instance for a loader thread.
         *
         * @return the created {@link SharedGraphicsContext} instance, closed by the caller, or {@code null} if the device has none to share
         */
        @Override
        public @Nullable SharedGraphicsContext createSharedContext() {
            return null;
        }


        /**
         * Begins a pass of a renderer's own drawing into a target.
         *
         * @param target the target of this device
         * @return the pass, valid until its {@link RenderPass#end}
         * @throws IllegalArgumentException if the target belongs to another device
         * @throws IllegalStateException    if a pass or a canvas drawing runs
         */
        @Override
        public @NotNull RenderPass beginPass(@NotNull RenderTarget target) {
            return this.software.beginPass(target);
        }

        /**
         * Submits the commands issued so far to the GPU without waiting for them.
         */
        @Override
        public void flush() {
            this.flushes++;
        }
    }

    @Test
    void frames_write_csv_rows_with_gpu_phase_times_from_earlier_frames(@TempDir @NotNull Path directory) throws IOException {
        Path file = directory.resolve("timing.csv");
        CountingDevice device = new CountingDevice();

        try (FrameTiming timing = FrameTiming.open(file, PHASES, device)) {
            for (int frame = 0; frame < FRAMES; frame++) {
                timing.beginFrame();

                for (int phase = 0; phase < PHASES.size(); phase++) {
                    timing.mark(phase);
                }

                timing.endFrame(frame);
            }
        }

        List<String> lines = Files.readAllLines(file, StandardCharsets.US_ASCII);
        String[] header = lines.getFirst().split(",");
        String[] first = lines.get(1).split(",");
        String[] last = lines.getLast().split(",");
        int gpuTotal = LEADING_COLUMNS + PHASES.size() + MIDDLE_COLUMNS - 1;

        Assertions.assertEquals(FRAMES + 1, lines.size());
        Assertions.assertEquals("update", header[LEADING_COLUMNS]);
        Assertions.assertEquals("gpu_swap", header[header.length - 1]);
        Assertions.assertEquals("-1", first[gpuTotal], "No GPU result of an earlier frame yet.");
        Assertions.assertEquals(String.valueOf(PHASES.size() * GPU_STEP_MICROSECONDS), last[gpuTotal]);
        Assertions.assertEquals(String.valueOf(GPU_STEP_MICROSECONDS), last[gpuTotal + 1]);
        Assertions.assertEquals(FRAMES, device.flushes, "The last phase flushes once a frame.");

        CountingTimestamps timestamps = device.timestamps;

        Assertions.assertNotNull(timestamps);
        Assertions.assertTrue(timestamps.closed);
    }

    @Test
    void open_should_reject_an_empty_phase_list(@TempDir @NotNull Path directory) {
        Path file = directory.resolve("timing.csv");

        Assertions.assertThrows(IllegalArgumentException.class, () -> FrameTiming.open(file, List.of(), new CountingDevice()));
    }
}
