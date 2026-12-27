package org.fogofwarlabs.sc4j.manifest.settings;

/**
 * Names how a window's presented frames wait for the display: the value of the engine setting {@link EngineSettings#VSYNC}, saved as the
 * constant's name in lower case.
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
