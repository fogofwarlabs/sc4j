/**
 * Defines the unit lifecycle: the engine-enforced places of a unit's life (spawn, construction, completion and the return to construction, removal,
 * owner change, also to and from no player, and type change, {@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle}), the listeners the systems
 * that keep per-unit state implement ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener}), the causes of a removal and the
 * placement of a new unit. A unit that dies may stay dying for a while to play its death: out of the game and of every gameplay query, seen only by
 * the animation system and the presentation, until its slot is released at its release time or by the game. A game that allocates its units itself
 * announces them, and they are in the game like spawned units. The unit counts of the players are kept by the lifecycle unless the game keeps them
 * under its own rules.
 */
package org.fogofwarlabs.sc4j.engine.lifecycle;
