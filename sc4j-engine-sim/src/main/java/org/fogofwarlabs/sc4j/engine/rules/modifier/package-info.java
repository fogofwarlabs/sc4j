/**
 * Defines the stat modifiers through which upgrades, techs and other rules of a mod change type values.
 * <p>
 * A mod adds modifiers per stat to the content; the rule set of the content applies them in registration order
 * ({@link org.fogofwarlabs.sc4j.engine.rules.ContentRules#apply}) to a {@link org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery}, which names the
 * player, the subject and the unit the value is for. Upgrade effects are only modifiers: the engine supplies a bonus per upgrade level and a bonus
 * for a researched tech, each for selected subjects.
 */
package org.fogofwarlabs.sc4j.engine.rules.modifier;
