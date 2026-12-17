package org.fogofwarlabs.sc4j.base.work;

/**
 * Binds thread-affine state to a dedicated thread: the work service attaches it on the new thread before the thread's body runs and detaches it
 * after the body ended, also after a failure ({@link ThreadSpec#withBinding}).
 */
public interface ThreadBinding {
    /**
     * Makes the bound state usable on the calling thread.
     */
    void attach();

    /**
     * Releases the bound state from the calling thread.
     */
    void detach();
}
