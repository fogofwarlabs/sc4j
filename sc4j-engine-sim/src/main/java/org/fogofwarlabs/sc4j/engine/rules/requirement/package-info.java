/**
 * Defines the requirement system: whether a player may do an action with a type, and why not.
 * <p>
 * An action ({@link org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction}) is an open key with the content kind of its types and an
 * optional built-in condition; the engine declares building, researching, using and ordering, and a mod declares its own. A condition
 * ({@link org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementCondition}) tests a
 * {@link org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementContext}: the player, the acting unit, the type and the game content. The
 * system is replaceable as a whole ({@link org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem#KEY}); the engine default is
 * declarative ({@code requirement.declarative}).
 */
package org.fogofwarlabs.sc4j.engine.rules.requirement;
