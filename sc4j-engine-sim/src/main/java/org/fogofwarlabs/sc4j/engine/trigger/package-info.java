/**
 * Defines the trigger framework: the trigger system that evaluates map or mission logic in a tick phase, the
 * {@link org.fogofwarlabs.sc4j.engine.trigger.Trigger} with its condition and action records, the
 * {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerContext} with its optional timers, messages and regions services, the
 * {@link org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger} with the execution state of a trigger for a player, the
 * {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerWait} of wait actions, the player selectors
 * ({@link org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector}) and the unit filter of the conditions and actions, the variables the triggers of
 * a game keep ({@link org.fogofwarlabs.sc4j.engine.trigger.TriggerVariables}), and the engine default trigger system
 * ({@link org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerSystem}).
 * <p>
 * The engine conditions and actions are in the {@code condition} and {@code action} subpackages. A mod adds its own by implementing
 * {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition} and {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerAction}.
 */
package org.fogofwarlabs.sc4j.engine.trigger;
