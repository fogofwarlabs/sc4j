package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Represents a queued request to the script machine. The thread that runs it and the timeout of the session each claim the task before they
 * answer it; exactly one claim succeeds.
 */
final class InspectorScriptTask implements InspectorTask {
    private final @NotNull ScriptInspectorRequest request;
    private final long createdNanos;

    private final @NotNull AtomicBoolean claimed;

    /**
     * Creates an {@link InspectorScriptTask} instance that is not claimed.
     *
     * @param request      the request
     * @param createdNanos the time the request arrived, from {@link System#nanoTime()}
     */
    InspectorScriptTask(@NotNull ScriptInspectorRequest request, long createdNanos) {
        this.request      = request;
        this.createdNanos = createdNanos;

        this.claimed = new AtomicBoolean(false);
    }

    /**
     * @return the request
     */
    @NotNull ScriptInspectorRequest getRequest() {
        return this.request;
    }

    /**
     * @return the time the request arrived, from {@link System#nanoTime()}
     */
    long getCreatedNanos() {
        return this.createdNanos;
    }

    /**
     * @return {@code true} if the task was claimed, {@code false} otherwise
     */
    boolean isClaimed() {
        return this.claimed.get();
    }

    /**
     * @return {@code true} if the task runs in the script machine, {@code false} otherwise
     */
    @Override
    public boolean isScriptTask() {
        return true;
    }


    /**
     * Claims the task for its answer.
     *
     * @return {@code true} if the caller claimed it, {@code false} otherwise
     */
    boolean claim() {
        return this.claimed.compareAndSet(false, true);
    }

    /**
     * Runs the task.
     *
     * @param target the attached target, or {@code null} if a task of an added domain runs while none is attached
     */
    @Override
    public void run(@Nullable InspectedTarget target) {
        if (target != null && this.claim()) {
            this.request.getSession().getEvaluator().run(this.request, target);
        }
    }
}
