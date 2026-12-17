/**
 * Defines the stat modifiers through which upgrades, techs and other rules change type values.
 * <p>
 * The content's rules apply the modifiers of a stat in registration order ({@link org.fogofwarlabs.sc4j.engine.rules.ContentRules#apply}) to a
 * {@link org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery}, which names the player, the subject and the unit. The engine supplies a bonus per
 * upgrade level and a bonus for a researched tech, each for selected subjects.
 */
package org.fogofwarlabs.sc4j.engine.rules.modifier;
