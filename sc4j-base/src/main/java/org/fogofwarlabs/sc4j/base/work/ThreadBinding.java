package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;

/**
 * Binds thread-affine state to a dedicated thread: the work service attaches it on the new thread before the thread's body runs and detaches it
 * after the body ended, also after a failure ({@link ThreadSpec#withBinding}).
 */
public interface ThreadBinding {
    /**
     * Makes the bound state usable on the calling thread.
     */
    @OpenToMods("Binds the graphics of the game.")
    void attach();

    /**
     * Releases the bound state from the calling thread.
     */
    @OpenToMods("Binds the graphics of the game.")
    void detach();
}
