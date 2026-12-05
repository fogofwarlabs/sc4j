package org.fogofwarlabs.sc4j.engine.rules.modifier;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.jetbrains.annotations.NotNull;

/**
 * Changes the value of one {@link Stat}: how an upgrade, a tech or another rule of the mod changes a table value for a player. A mod registers
 * the modifiers of each stat in the content ({@link org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry#addModifier}); the rule set
 * of the content applies them ({@link org.fogofwarlabs.sc4j.engine.rules.ContentRules#apply}).
 * <p>
 * Determinism contract: the modifiers of a stat are applied in registration order, each to the result of the previous one, starting from the
 * table value. A modifier is immutable and shared by every game of a definition; it reads only the game state its query names, draws no random
 * value, changes no state and allocates nothing. Effects of a unit's own state (status effects, abilities) are not modifiers: the systems owning
 * that state apply them.
 * <p>
 * A query may name no subject, such as a weapon factor asked for a unit type whatever weapon it fires ({@link StatQuery}): a modifier reads the
 * subject with {@link StatQuery#findSubject()} and decides whether it applies to a query without subject; {@link StatQuery#getSubject()} throws
 * for such a query.
 *
 * @param <S> the subject identity type of the stat
 */
@FunctionalInterface
public interface StatModifier<S extends ContentType> {
    /**
     * Applies this modifier to a value.
     *
     * @param query the query: the game content, the player, the subject if any ({@link StatQuery#findSubject()}) and the unit the value is for
     * @param value the value before this modifier
     * @return the value after this modifier
     */
    int apply(@NotNull StatQuery<S> query, int value);
}
