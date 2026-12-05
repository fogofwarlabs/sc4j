package org.fogofwarlabs.sc4j.engine.rules;

import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatModifier;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds the rules of a content that are not table values: the modifiers of each stat and the damage layers of each unit type. The content
 * registry builds it with the content definition ({@code ContentDefinition.getRules()}); it is immutable and shared by every game of the
 * definition, whose per-game state stays in the game.
 * <p>
 * Determinism contract: {@link #apply} applies the modifiers of a stat in registration order and allocates nothing; the damage layers of a
 * unit type keep the order they were added in.
 */
public final class ContentRules {
    /**
     * Builds {@link ContentRules} instances; the content registry fills one while a mod registers.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull Stat<?>> modifierStats;
        private final @NotNull List<@NotNull StatModifier<?>> modifiers;

        private final @NotNull List<@NotNull UnitType> layerTypes;
        private final @NotNull List<@NotNull DamageLayer> layers;

        /**
         * Creates a {@link Builder} instance without rules.
         */
        public Builder() {
            this.modifierStats = new ArrayList<>();
            this.modifiers     = new ArrayList<>();

            this.layerTypes = new ArrayList<>();
            this.layers     = new ArrayList<>();
        }

        /**
         * Adds a modifier to a stat, after the modifiers added to it before.
         *
         * @param <S>      the subject identity type
         * @param stat     the stat
         * @param modifier the modifier
         * @return this instance for chaining
         */
        public <S extends ContentType> @NotNull Builder addModifier(@NotNull Stat<S> stat, @NotNull StatModifier<S> modifier) {
            this.modifierStats.add(stat);
            this.modifiers.add(modifier);

            return this;
        }

        /**
         * Adds a damage layer at the end of the chain of a unit type.
         *
         * @param type  the unit type
         * @param layer the damage layer
         * @return this instance for chaining
         */
        public @NotNull Builder addDamageLayer(@NotNull UnitType type, @NotNull DamageLayer layer) {
            this.layerTypes.add(type);
            this.layers.add(layer);

            return this;
        }

        /**
         * Builds a {@link ContentRules} instance over the registries of a content, which own the stat and unit type indices.
         *
         * @param content the content
         * @return the built {@link ContentRules} instance
         * @throws IllegalArgumentException if a rule names a stat or a unit type that is not registered in the content
         */
        public @NotNull ContentRules build(@NotNull TypeResolver content) {
            TypeRegistry<Stat<?>> stats = content.getTypes(Stat.KIND);
            TypeRegistry<UnitType> unitTypes = content.getTypes(UnitType.KIND);
            List<List<StatModifier<?>>> statModifiers = new ArrayList<>(stats.getCount());
            List<List<DamageLayer>> typeLayers = new ArrayList<>(unitTypes.getCount());

            for (int index = 0; index < stats.getCount(); index++) {
                statModifiers.add(new ArrayList<>());
            }

            for (int index = 0; index < unitTypes.getCount(); index++) {
                typeLayers.add(new ArrayList<>());
            }

            for (int index = 0; index < this.modifiers.size(); index++) {
                statModifiers.get(stats.requireIndex(this.modifierStats.get(index))).add(this.modifiers.get(index));
            }

            for (int index = 0; index < this.layers.size(); index++) {
                typeLayers.get(unitTypes.requireIndex(this.layerTypes.get(index))).add(this.layers.get(index));
            }

            StatModifier<?>[][] builtModifiers = new StatModifier<?>[statModifiers.size()][];
            List<List<DamageLayer>> builtLayers = new ArrayList<>(typeLayers.size());

            for (int index = 0; index < builtModifiers.length; index++) {
                builtModifiers[index] = statModifiers.get(index).toArray(new StatModifier<?>[0]);
            }

            for (List<DamageLayer> chain : typeLayers) {
                builtLayers.add(List.copyOf(chain));
            }

            return new ContentRules(stats, builtModifiers, unitTypes, Collections.unmodifiableList(builtLayers));
        }
    }

    private final @NotNull TypeRegistry<Stat<?>> stats;
    private final @NotNull StatModifier<?> @NotNull [] @NotNull [] modifiers;

    private final @NotNull TypeRegistry<UnitType> unitTypes;
    private final @NotNull List<@NotNull List<@NotNull DamageLayer>> damageLayers;

    private ContentRules(@NotNull TypeRegistry<Stat<?>> stats, @NotNull StatModifier<?> @NotNull [] @NotNull [] modifiers,
                         @NotNull TypeRegistry<UnitType> unitTypes, @NotNull List<@NotNull List<@NotNull DamageLayer>> damageLayers) {
        this.stats     = stats;
        this.modifiers = modifiers;

        this.unitTypes    = unitTypes;
        this.damageLayers = damageLayers;
    }

    /**
     * Returns the modifiers of a stat.
     *
     * @param <S>  the subject identity type
     * @param stat the stat
     * @return the modifiers in registration order; the list cannot be changed
     * @throws IllegalArgumentException if the stat is not registered in the content
     */
    @SuppressWarnings("unchecked")
    public <S extends ContentType> @NotNull List<@NotNull StatModifier<S>> getModifiers(@NotNull Stat<S> stat) {
        // The builder files a modifier only under a stat of its subject type.
        return List.of((StatModifier<S>[]) this.modifiers[this.stats.requireIndex(stat)]);
    }

    /**
     * Applies the modifiers of a stat to a value, in registration order, each to the result of the previous one. Allocates nothing.
     *
     * @param <S>   the subject identity type
     * @param stat  the stat
     * @param query the query: the player, the subject if it names one ({@link StatQuery#findSubject()}) and the unit the value is for
     * @param value the table value
     * @return the modified value
     * @throws IllegalArgumentException if the stat is not registered in the content
     */
    @SuppressWarnings("unchecked")
    public <S extends ContentType> int apply(@NotNull Stat<S> stat, @NotNull StatQuery<S> query, int value) {
        int result = value;

        for (StatModifier<?> modifier : this.modifiers[this.stats.requireIndex(stat)]) {
            // The builder files a modifier only under a stat of its subject type.
            result = ((StatModifier<S>) modifier).apply(query, result);
        }

        return result;
    }

    /**
     * Returns the damage layers of a unit type in chain order: the layers that take a hit's damage before the hit points, first to last.
     *
     * @param type the unit type
     * @return the damage layers, empty for a type without any; the list cannot be changed
     * @throws IllegalArgumentException if the unit type is not registered in the content
     */
    public @NotNull List<@NotNull DamageLayer> getDamageLayers(@NotNull UnitType type) {
        return this.damageLayers.get(this.unitTypes.requireIndex(type));
    }

    /**
     * Returns the damage layers of the unit type at an index, for code that resolved the index once.
     *
     * @param typeIndex the unit type index in the content
     * @return the damage layers, empty for a type without any; the list cannot be changed
     * @throws IndexOutOfBoundsException if no unit type has the index
     */
    public @NotNull List<@NotNull DamageLayer> getDamageLayers(int typeIndex) {
        return this.damageLayers.get(typeIndex);
    }
}
