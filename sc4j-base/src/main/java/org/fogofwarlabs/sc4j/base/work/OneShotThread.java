package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;

/**
 * Runs a body once on a dedicated platform daemon thread of a scope ({@link WorkScope#startThread}).
 */
final class OneShotThread extends DedicatedThread {
    private final @NotNull Runnable body;

    /**
     * Creates a {@link OneShotThread} instance with its unstarted thread.
     *
     * @param scope the scope of the thread
     * @param spec  the spec of the thread
     * @param body  the body
     */
    OneShotThread(@NotNull WorkScope scope, @NotNull ThreadSpec spec, @NotNull Runnable body) {
        super(scope, spec);

        this.body = body;
    }

    /**
     * Runs the work on the thread, between the attach and the detach of the bound state.
     */
    @Override
    void runWork() {
        this.body.run();
    }
}
