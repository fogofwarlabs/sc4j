package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;

/**
 * Evaluates the triggers of a game: map or mission logic as a {@link Trigger} of {@link TriggerCondition} and {@link TriggerAction} objects
 * that read a {@link TriggerContext}. The storage of the triggers, the evaluation interval and the order of the players' triggers belong to
 * the implementation. A mod without triggers registers no trigger system.
 * <p>
 * Determinism contract: the system walks the players and their triggers in an order that depends only on the simulation state. It tests the
 * conditions of a trigger in list order up to the first that does not hold, and runs the actions of a trigger whose conditions held in list
 * order up to the first that does not finish, where the next run resumes. It draws random values only from the game's random generator and
 * allocates nothing per tick.
 * <p>
 * The engine default, {@link StandardTriggerSystem}, is also a {@link TickPhase} listed by the system's key; an implementation may instead run
 * inside another system's sequence.
 */
public interface TriggerSystem extends GameSystem {
    /**
     * The key of the trigger system.
     */
    @NotNull SystemKey<TriggerSystem> KEY = SystemKey.of("triggers", TriggerSystem.class);
}
