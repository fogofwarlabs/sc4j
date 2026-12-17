package org.fogofwarlabs.sc4j.engine.client.platform;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.host.WindowSettings;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs a client without a screen on {@link HeadlessHostWindow}s; events arrive only through {@link HeadlessHostWindow#post}.
 */
public final class HeadlessClientHost implements ClientHost {
    private static final double NANOSECONDS_PER_SECOND = 1.0e9;

    private final long startNanoseconds;

    private final @NotNull List<HeadlessHostWindow> windows;

    private boolean closed;

    /**
     * Creates a {@link HeadlessClientHost} instance whose time starts now.
     */
    HeadlessClientHost() {
        this.startNanoseconds = System.nanoTime();

        this.windows = new ArrayList<>();

        this.closed = false;
    }

    /**
     * @return the seconds since the host was created
     */
    @Override
    public double getTime() {
        return (System.nanoTime() - this.startNanoseconds) / NANOSECONDS_PER_SECOND;
    }


    /**
     * Creates a hidden window with its software graphics device.
     *
     * @param settings the window settings
     * @return the created {@link HeadlessHostWindow} instance, closed by the host
     */
    @Override
    public @NotNull HeadlessHostWindow createWindow(@NotNull WindowSettings settings) {
        HeadlessHostWindow window = new HeadlessHostWindow(settings);

        this.windows.add(window);

        return window;
    }

    /**
     * Polls the pending window events and runs their callbacks on the calling thread.
     * <p>
     * A headless host has none.
     */
    @Override
    public void pollEvents() {
    }

    /**
     * Waits for a window event or the timeout, then polls the pending events.
     * <p>
     * A headless host returns at once.
     *
     * @param timeoutSeconds the longest wait in seconds
     */
    @Override
    public void waitEvents(double timeoutSeconds) {
    }


    /**
     * Disposes resources.
     * <p>
     * Closes the windows in reverse creation order. A failing step is logged and the later steps still run; closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        for (int index = this.windows.size() - 1; index >= 0; index--) {
            IgnoreException.execute(
                    this.windows.get(index)::close
            );
        }
    }
}
