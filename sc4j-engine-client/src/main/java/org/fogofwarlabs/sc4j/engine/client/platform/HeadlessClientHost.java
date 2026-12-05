package org.fogofwarlabs.sc4j.engine.client.platform;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.host.WindowSettings;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs a client without a screen: the {@link ClientHost} of the {@link HeadlessPlatform}. Its windows are {@link HeadlessHostWindow}s; events
 * arrive only through {@link HeadlessHostWindow#post}, so polling and waiting return at once.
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
     * Creates a hidden headless window of the settings' size with its software graphics device.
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
     * Polls the pending window events: a headless host has none.
     */
    @Override
    public void pollEvents() {
    }

    /**
     * Waits for a window event or the timeout: a headless host returns at once.
     *
     * @param timeoutSeconds the longest wait in seconds
     */
    @Override
    public void waitEvents(double timeoutSeconds) {
    }


    /**
     * Disposes resources: closes the windows in reverse creation order. A failing step is logged and the later steps still run. Closing again
     * does nothing.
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
