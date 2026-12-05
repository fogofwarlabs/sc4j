package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;

/**
 * Evaluates the triggers of a game: the map or mission script logic of a mod, as conditions that are tested and actions that run when they
 * hold. The engine fixes when the triggers run and what they are built from: the system is a tick phase of the mod's phase list (by default
 * also in paused ticks, so that a trigger can end a pause), and a {@link Trigger} is made of {@link TriggerCondition} and {@link TriggerAction}
 * objects with their own fields, which read a {@link TriggerContext}. The engine conditions and actions are a default set; a game adds its own
 * classes and its map format builds them by name. How triggers are stored, the interval of the evaluation and the order of the players' triggers
 * are the trigger system's. A mod without triggers registers no trigger system.
 * <p>
 * Determinism contract: its phase runs at the system's position in the tick phase list, in every tick its schedule names. It walks the
 * players and their triggers in an order that depends only on the game state; it tests the conditions of a trigger in list order up to the
 * first that does not hold and runs the actions of a trigger whose conditions held in list order, up to the first that does not finish, at
 * which the next run of the trigger resumes. It draws random values only from the game's generator and allocates nothing per tick.
 * <p>
 * The interface does not force a tick phase: the standard implementation is also a {@link TickPhase} that the mod lists by the system's key
 * (the default), and a game that runs this step inside its own sequence of another system implements the interface alone and calls its own
 * implementation where its sequence needs it.
 */
public interface TriggerSystem extends GameSystem {
    /**
     * The key of the trigger system.
     */
    @NotNull SystemKey<TriggerSystem> KEY = SystemKey.of("triggers", TriggerSystem.class);
}
