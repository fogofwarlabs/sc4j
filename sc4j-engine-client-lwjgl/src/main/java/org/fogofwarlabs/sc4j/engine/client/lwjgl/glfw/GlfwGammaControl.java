package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.platform.GammaControl;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGammaRamp;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ShortBuffer;
import java.util.Arrays;

/**
 * Sets the gamma ramp of the monitor of a fullscreen {@link GlfwHostWindow} through GLFW. The ramp is resampled to the monitor's number of
 * values per channel; a monitor whose ramp cannot be read is left as it is.
 */
public final class GlfwGammaControl implements GammaControl {
    /**
     * The index of the blue channel in a gamma ramp.
     */
    private static final int BLUE_CHANNEL_INDEX = 2;
    /**
     * The fewest values per channel of a monitor's gamma ramp that a ramp is resampled to.
     */
    private static final int MINIMUM_GAMMA_RAMP_SIZE = 2;

    /**
     * Reads the gamma ramp of a monitor, at the monitor's own number of values per channel.
     *
     * @param monitor the monitor
     * @return the red, then green, then blue values, or {@code null} if fewer than {@link #MINIMUM_GAMMA_RAMP_SIZE} per channel can be read
     */
    private static short @Nullable [] readGammaRamp(long monitor) {
        GLFWGammaRamp original = GLFW.glfwGetGammaRamp(monitor);

        if (original == null || original.size() < MINIMUM_GAMMA_RAMP_SIZE) {
            return null;
        }

        int size = original.size();
        short[] ramp = new short[size * RAMP_CHANNEL_COUNT];

        original.red().get(0, ramp, 0, size);
        original.green().get(0, ramp, size, size);
        original.blue().get(0, ramp, size * BLUE_CHANNEL_INDEX, size);

        return ramp;
    }

    /**
     * Writes the gamma ramp of a monitor.
     *
     * @param monitor the monitor
     * @param ramp    the red, then green, then blue values, of the monitor's number of values per channel
     */
    private static void writeGammaRamp(long monitor, short @NotNull [] ramp) {
        int size = ramp.length / RAMP_CHANNEL_COUNT;
        ShortBuffer values = MemoryUtil.memAllocShort(ramp.length).put(0, ramp);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            GLFWGammaRamp gammaRamp = GLFWGammaRamp.malloc(stack).red(values.slice(0, size)).green(values.slice(size, size))
                                                   .blue(values.slice(size * BLUE_CHANNEL_INDEX, size)).size(size);

            GLFW.glfwSetGammaRamp(monitor, gammaRamp);
        } finally {
            MemoryUtil.memFree(values);
        }
    }

    /**
     * Resamples a ramp of {@link #RAMP_SIZE} values per channel to another number of values per channel, interpolating linearly.
     *
     * @param ramp the red, then green, then blue values
     * @param size the number of values per channel of the result, at least {@link #MINIMUM_GAMMA_RAMP_SIZE}
     * @return the ramp itself when the size is {@link #RAMP_SIZE}, a resampled ramp otherwise
     */
    private static short @NotNull [] resampleGammaRamp(short @NotNull [] ramp, int size) {
        if (size == RAMP_SIZE) {
            return ramp;
        }

        short[] resampled = new short[size * RAMP_CHANNEL_COUNT];
        int lastIndex = size - 1;

        for (int channel = 0; channel < RAMP_CHANNEL_COUNT; channel++) {
            int sourceOffset = channel * RAMP_SIZE;
            int destinationOffset = channel * size;

            for (int index = 0; index < size; index++) {
                int position = index * (RAMP_SIZE - 1);
                int sourceIndex = position / lastIndex;
                int fraction = position % lastIndex;
                int start = Short.toUnsignedInt(ramp[sourceOffset + sourceIndex]);
                int end = fraction == 0 ? start : Short.toUnsignedInt(ramp[sourceOffset + sourceIndex + 1]);

                resampled[destinationOffset + index] = (short) (start + (long) (end - start) * fraction / lastIndex);
            }
        }

        return resampled;
    }


    private final @NotNull GlfwHostWindow window;

    private short @Nullable [] requestedGammaRamp;

    private long gammaMonitor;
    private short @Nullable [] appliedGammaRamp;
    private short @Nullable [] originalGammaRamp;

    /**
     * Creates a {@link GlfwGammaControl} instance that has changed no monitor.
     *
     * @param window the window
     */
    GlfwGammaControl(@NotNull GlfwHostWindow window) {
        this.window = window;

        this.requestedGammaRamp = null;

        this.gammaMonitor      = MemoryUtil.NULL;
        this.appliedGammaRamp  = null;
        this.originalGammaRamp = null;
    }

    /**
     * Applies a gamma ramp to the monitor of the fullscreen window while the window is focused; otherwise, or for a {@code null} ramp, gives
     * the monitor its original ramp back. A monitor is written only when the target monitor or the ramp changes; closing the window restores
     * the original ramp. The ramp follows the later changes of the window's focus.
     *
     * @param ramp the {@link #RAMP_SIZE} red, then green, then blue values (unsigned 16-bit), or {@code null} for the original ramp
     * @throws IllegalArgumentException if the ramp does not hold {@link #RAMP_CHANNEL_COUNT} times {@link #RAMP_SIZE} values
     */
    @Override
    public void apply(short @Nullable [] ramp) {
        if (ramp != null && ramp.length != RAMP_SIZE * RAMP_CHANNEL_COUNT) {
            throw Exceptions.newIllegalArgumentException("A gamma ramp holds {0} values, not {1}.", RAMP_SIZE * RAMP_CHANNEL_COUNT, ramp.length);
        }

        if (!Arrays.equals(ramp, this.requestedGammaRamp)) {
            this.requestedGammaRamp = ramp == null ? null : ramp.clone();
        }

        this.applyRequested(this.window.isFocused());
    }

    /**
     * Applies the requested ramp to the monitor of the fullscreen window, or gives the monitor its original ramp back without the focus.
     *
     * @param focused {@code true} if the window has the focus, {@code false} otherwise
     */
    void applyRequested(boolean focused) {
        short[] ramp = this.requestedGammaRamp;
        long monitor = GLFW.glfwGetWindowMonitor(this.window.getHandle());
        long target = ramp != null && monitor != MemoryUtil.NULL && focused ? monitor : MemoryUtil.NULL;

        if (target == this.gammaMonitor && (target == MemoryUtil.NULL || Arrays.equals(ramp, this.appliedGammaRamp))) {
            return;
        }

        if (this.gammaMonitor != MemoryUtil.NULL && target != this.gammaMonitor && this.originalGammaRamp != null) {
            writeGammaRamp(this.gammaMonitor, this.originalGammaRamp);
        }

        if (target != MemoryUtil.NULL) {
            if (target != this.gammaMonitor) {
                this.originalGammaRamp = readGammaRamp(target);
            }

            short[] original = this.originalGammaRamp;

            // A monitor takes a ramp of its own number of values per channel; one whose ramp cannot be read takes none.
            if (original != null) {
                writeGammaRamp(target, resampleGammaRamp(ramp, original.length / RAMP_CHANNEL_COUNT));
            }
        }

        this.gammaMonitor     = target;
        this.appliedGammaRamp = ramp;
    }

    /**
     * Restores the original ramp of the monitor whose gamma ramp was set.
     */
    void restore() {
        if (this.gammaMonitor != MemoryUtil.NULL && this.originalGammaRamp != null) {
            writeGammaRamp(this.gammaMonitor, this.originalGammaRamp);
        }

        this.gammaMonitor     = MemoryUtil.NULL;
        this.appliedGammaRamp = null;
    }
}
