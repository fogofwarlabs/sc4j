package org.fogofwarlabs.sc4j.engine.rules.modifier;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.jetbrains.annotations.NotNull;

/**
 * Adds a fixed bonus once the player has researched one tech, for selected subjects.
 *
 * @param <S> the subject identity type of the stat
 */
public final class TechResearchedModifier<S extends ContentType> implements StatModifier<S> {
    private final @NotNull TechType tech;
    private final int bonus;
    private final @NotNull SubjectSelection<S> subjects;

    /**
     * Creates a {@link TechResearchedModifier} instance.
     *
     * @param tech     the tech
     * @param bonus    the bonus added while the tech is researched
     * @param subjects the subjects it applies to; none applies it to every subject and to a query without subject
     */
    @SafeVarargs
    public TechResearchedModifier(@NotNull TechType tech, int bonus, @NotNull S @NotNull ... subjects) {
        this.tech     = tech;
        this.bonus    = bonus;
        this.subjects = new SubjectSelection<>(subjects);
    }

    /**
     * Applies this modifier to a value.
     *
     * @param query the query: the game content, the player, the subject if any ({@link StatQuery#findSubject()}) and the unit the value is for
     * @param value the value before this modifier
     * @return the value after this modifier
     */
    @Override
    public int apply(@NotNull StatQuery<S> query, int value) {
        if (!this.subjects.contains(query.findSubject()) ||
            !query.getContent().getPlayerTable(TechType.KIND).get(PlayerProperties.TECH_RESEARCHED, query.getPlayer(), this.tech)) {
            return value;
        }

        return value + this.bonus;
    }
}
