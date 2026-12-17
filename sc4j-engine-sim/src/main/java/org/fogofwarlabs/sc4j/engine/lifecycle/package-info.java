/**
 * Defines the unit lifecycle ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle}): spawn, construction, completion, return to
 * construction, removal, owner change and type change; the listeners of systems with per-unit state
 * ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener}); removal causes; and the placement of a new unit. A dying unit is out
 * of the game and of every gameplay query until its slot is released.
 */
package org.fogofwarlabs.sc4j.engine.lifecycle;
