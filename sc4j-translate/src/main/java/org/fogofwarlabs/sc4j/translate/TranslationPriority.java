package org.fogofwarlabs.sc4j.translate;

/**
 * Lists the priorities of translation requests; a translator answers {@link #INTERACTIVE} requests before {@link #BACKGROUND} ones.
 */
public enum TranslationPriority {
    /**
     * A message a player is reading now.
     */
    INTERACTIVE,
    /**
     * Background work, such as texts translated ahead of their display.
     */
    BACKGROUND
}
