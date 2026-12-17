package org.fogofwarlabs.sc4j.engine.rules.modifier;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.jetbrains.annotations.NotNull;

/**
 * Changes the value of one {@link Stat} for a player, such as the bonus of an upgrade or a tech. Modifiers are registered per stat in the
 * content ({@link ContentRegistry#addModifier}) and applied by the content's rules
 * ({@link ContentRules#apply}).
 * <p>
 * Determinism contract: the modifiers of a stat are applied in registration order, each to the result of the previous one, starting from the
 * table value. A modifier is immutable and shared by every game of a definition; it reads only the simulation state its query names, draws no random
 * value, changes no state and allocates nothing.
 * <p>
 * A query may name no subject ({@link StatQuery#findSubject()}); {@link StatQuery#getSubject()} throws for such a query.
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
