package org.fogofwarlabs.sc4j.engine.client.host;

/**
 * Names how a window's presented frames wait for the display ({@link HostWindow#setVsync}).
 */
public enum VsyncMode {
    /**
     * Frames are presented at once, tearing when they arrive mid-refresh.
     */
    OFF,
    /**
     * Every frame waits for the display's vertical blank.
     */
    ON,
    /**
     * Frames wait for the vertical blank unless they are late, then they tear instead of waiting; {@link #ON} where the platform cannot.
     */
    ADAPTIVE
}
