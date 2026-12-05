package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;

/**
 * Chooses the input delay and the mode of the local machine in a tick-stamped network game from what its session measured: the default is
 * {@link AdaptiveDelayPolicy}. The session takes the initial choice before the first tick and asks the policy again at every new tick; it clamps
 * the delay to the rules' maximum and replaces a mode the rules do not allow by an allowed one ({@link InputMode}).
 * <p>
 * Determinism contract: the choice only decides at which tick a local command runs and whether this machine waits or predicts; every
 * machine runs the confirmed inputs the same way whatever each one chose.
 */
public interface DelayPolicy {
    /**
     * Chooses the delay and the mode for the local inputs from the first tick on, before anything is measured.
     *
     * @param rules the session's rules
     * @return the choice
     */
    @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules);

    /**
     * Chooses the delay and the mode for the local inputs from the context's tick on.
     *
     * @param context what the session measured, with the current choice
     * @return the choice, the current one to keep it
     */
    @NotNull DelayChoice choose(@NotNull DelayContext context);
}
