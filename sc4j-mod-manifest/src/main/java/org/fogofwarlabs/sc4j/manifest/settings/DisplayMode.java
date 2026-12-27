package org.fogofwarlabs.sc4j.manifest.settings;

/**
 * Names how a client's window occupies the screen: the value of the engine setting {@link EngineSettings#WINDOW_MODE}, saved as the constant's
 * name in lower case.
 */
public enum DisplayMode {
    /**
     * A decorated window of its own size.
     */
    WINDOWED,
    /**
     * An undecorated window that covers the primary monitor at the desktop's video mode.
     */
    BORDERLESS,
    /**
     * The primary monitor taken over at its current video mode and refresh rate.
     */
    FULLSCREEN
}
