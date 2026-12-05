/**
 * Defines the trigger framework: the trigger system that evaluates a game's map or mission logic in a tick phase, the
 * {@link org.fogofwarlabs.sc4j.engine.trigger.Trigger} with the records of its condition and action objects (a fixed list or records the game
 * changes while it runs), the context they read with its optional timers, messages and regions services (the timers an interface with a standard
 * storage in ticks, which fixes the time unit of the triggers and the elapsed time they compare; the regions where the game moved the regions of
 * its map, with a standard storage of offsets), the running trigger that holds the execution state of a trigger for a player (an interface with a
 * standard implementation, so that a game may keep that state in its own memory), the wait of a wait action with its owner (one running trigger,
 * or a wider owner such as all triggers of a player) and the wait unit a game declares, the unit filter the unit conditions and actions share,
 * and the standard trigger system. The engine conditions and actions are in the {@code condition} and {@code action} subpackages; a game adds
 * its own by implementing {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition} and
 * {@link org.fogofwarlabs.sc4j.engine.trigger.TriggerAction}.
 */
package org.fogofwarlabs.sc4j.engine.trigger;
