package org.fogofwarlabs.sc4j.engine.hook;

/**
 * Defines how the system that calls a hook point combines its hooks. With no hook, the system runs its default behavior.
 */
public enum HookComposition {
    /**
     * Runs every hook in registration order; the system reads no result. Used for notifications.
     */
    EVERY_IN_ORDER,
    /**
     * Runs every hook in registration order; each receives the previous hook's result, the first the system's default result. The
     * system uses the result of the last hook.
     */
    CHAINED,
    /**
     * Asks the hooks in registration order until one answers; the system uses that answer, or its default when no hook answers.
     */
    FIRST_ANSWER,
    /**
     * Allows at most one hook, which replaces the default behavior; registering a second fails.
     */
    AT_MOST_ONE
}
