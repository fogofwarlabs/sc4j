/**
 * Defines the trigger framework: the trigger system that evaluates map or mission logic in a tick phase, the
 * {@link org.fogofwarlabs.sc4j.engine.trigger.Trigger} with its condition and action records, the
 * {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerContext} with its optional timers, messages and regions services, the
 * {@link org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger} with the execution state of a trigger for a player, the
 * {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerWait} of wait actions, the unit filter of the unit conditions and actions, and the
 * engine default trigger system ({@link org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerSystem}).
 * <p>
 * The engine conditions and actions are in the {@code condition} and {@code action} subpackages. A mod adds its own by implementing
 * {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition} and {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerAction}.
 */
package org.fogofwarlabs.sc4j.engine.trigger;
