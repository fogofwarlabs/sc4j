package org.fogofwarlabs.sc4j.engine.rules.modifier;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.jetbrains.annotations.NotNull;

/**
 * Adds a fixed bonus per level of one upgrade the player has, for selected subjects: {@code value + level * bonus}. An upgrade that raises the
 * armor of some unit types, or the damage of some weapon types, is one such modifier of the stat.
 *
 * @param <S> the subject identity type of the stat
 */
public final class UpgradeLevelModifier<S extends ContentType> implements StatModifier<S> {
    private final @NotNull UpgradeType upgrade;
    private final int bonusPerLevel;
    private final @NotNull SubjectSelection<S> subjects;

    /**
     * Creates an {@link UpgradeLevelModifier} instance.
     *
     * @param upgrade       the upgrade
     * @param bonusPerLevel the bonus added per level
     * @param subjects      the subjects it applies to; none applies it to every subject and to a query without subject
     */
    @SafeVarargs
    public UpgradeLevelModifier(@NotNull UpgradeType upgrade, int bonusPerLevel, @NotNull S @NotNull ... subjects) {
        this.upgrade       = upgrade;
        this.bonusPerLevel = bonusPerLevel;
        this.subjects      = new SubjectSelection<>(subjects);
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
        if (!this.subjects.contains(query.findSubject())) {
            return value;
        }

        int level = query.getContent().getPlayerTable(UpgradeType.KIND).get(PlayerProperties.UPGRADE_LEVEL, query.getPlayer(), this.upgrade);

        return value + level * this.bonusPerLevel;
    }
}
