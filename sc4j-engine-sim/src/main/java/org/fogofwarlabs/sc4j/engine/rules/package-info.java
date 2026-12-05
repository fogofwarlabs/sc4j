/**
 * Defines the rules of a game: the {@link org.fogofwarlabs.sc4j.engine.rules.StandardRuleset}, which defines a complete engine game on a game
 * definition in one call (the standard systems, phases, hooks, order behaviors and start resources, with its
 * {@link org.fogofwarlabs.sc4j.engine.rules.StandardRulesetSettings}, the {@link org.fogofwarlabs.sc4j.engine.rules.StandardOrders} the behaviors
 * are given to and the {@link org.fogofwarlabs.sc4j.engine.rules.StandardCommands} of the command stream), and the rules of a content that are not
 * table values: the {@link org.fogofwarlabs.sc4j.engine.rules.ContentRules} of the stat modifiers and the damage layers, built with the content
 * definition and shared by every game, the combat rules of the content ({@code rules.combat}), the stat modifiers ({@code rules.modifier}) and the
 * requirement system with its open actions ({@code rules.requirement}).
 */
package org.fogofwarlabs.sc4j.engine.rules;
