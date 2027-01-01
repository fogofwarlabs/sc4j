package org.fogofwarlabs.sc4j.engine.ability;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.value.OrderTargetKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitTypeChangedEvent;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetRelation;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Lets units use the abilities their types list, with the effects a game gives by ability: the engine default {@link AbilitySystem}. A mod
 * registers it under {@link AbilitySystem#KEY}, usually with an {@link EnergySystem}, and registers a {@link CastBehavior} for each ability
 * order:
 * {@snippet :
 * builder.useSystem(EnergySystem.KEY, context -> new StandardEnergySystem())
 *        .useSystem(AbilitySystem.KEY, context -> new StandardAbilitySystem.Builder().setEffect(heal, new HealEffect()).build())
 *        .addTickPhaseAfter(ProductionSystem.KEY, EnergySystem.KEY);
 * settings.addBehaviors((game, behaviors) -> behaviors.register(heal, new CastBehavior(game.getSystem(AbilitySystem.KEY))));
 *}
 * <p>
 * A check ({@link #check}) refuses, in this order: a caster without owner ({@link ActionVerdict#NOT_OWNED}); a caster out of the game or whose
 * type does not list the ability ({@link ActionVerdict#UNSUPPORTED}); an incomplete caster ({@link ActionVerdict#NOT_COMPLETE}); a caster with
 * less energy than the ability's cost ({@link ActionVerdict#NOT_ENOUGH_ENERGY}); an ability whose cooldown runs
 * ({@link ActionVerdict#COOLING_DOWN}); a target the ability cannot take ({@link ActionVerdict#INVALID_TARGET}); and then what the ability's
 * effect refuses ({@link AbilityEffect#check}). So a check with {@link OrderTarget#NONE} of an ability that needs a target answers
 * {@link ActionVerdict#INVALID_TARGET} once the caster is ready.
 * <p>
 * The target follows the target kind of the ability order ({@link OrderProperties#TARGET_KIND}): an ability of kind {@code none} is aimed at
 * the caster itself and drops the target; one of kind {@code point} needs a point or a unit and is aimed at the point; one of kind
 * {@code unit} needs a unit; one of kind {@code point-or-unit} needs either. A target unit must be in the game on the map and selected by the
 * ability's filter ({@link OrderProperties#TARGETS}), seen from the caster's owner; a filter without relations selects enemies.
 * <p>
 * The range ({@link OrderProperties#CAST_RANGE}) is the gap between the unit bounds of the caster and of a target unit
 * ({@link UnitBounds#getGap}), or the Euclidean distance from the caster's position to a target point; an ability aimed at the caster is
 * always in range.
 * <p>
 * A use ({@link #cast}) spends the energy cost ({@link OrderProperties#ENERGY_COST}, whole points) from the game's {@link EnergySystem},
 * starts the cooldown ({@link OrderProperties#COOLDOWN}), applies the effect if the ability has one and publishes {@link AbilityCastEvent}. An
 * ability without effect changes only the energy and the cooldown; a listener of the event may do what it does. An effect may let other units
 * use abilities, up to {@value #MAXIMUM_CAST_DEPTH} nested uses.
 * <p>
 * Each unit keeps one cooldown per ability its type lists, as the tick at which the ability is ready again. A unit whose type changes keeps the
 * cooldown of each ability both types list.
 * <p>
 * Determinism contract: the system draws no random value and allocates nothing after it is attached. Its state is in its unit column, which the
 * unit pool mixes into the state hash.
 */
public class StandardAbilitySystem implements AbilitySystem {
    /**
     * The most uses of abilities that nest in the effects of other uses.
     */
    public static final int MAXIMUM_CAST_DEPTH = 8;

    /**
     * The name of the unit column holding, per listed ability, the tick at which a unit may use it again.
     */
    private static final @NotNull String READY_TICKS_NAME = "abilities.ready-ticks";
    /**
     * The abilities of a unit without type.
     */
    private static final @NotNull OrderType @NotNull [] NO_ABILITIES = new OrderType[0];

    /**
     * Builds {@link StandardAbilitySystem} instances.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull OrderType> abilities;
        private final @NotNull List<@NotNull AbilityEffect> effects;

        /**
         * Creates a {@link Builder} instance without effects.
         */
        public Builder() {
            this.abilities = new ArrayList<>();
            this.effects   = new ArrayList<>();
        }

        /**
         * Sets the effect of an ability, replacing a previous one.
         *
         * @param ability the ability order type, registered in the content of the games
         * @param effect  what the ability does when a unit uses it
         * @return this instance for chaining
         */
        public @NotNull Builder setEffect(@NotNull OrderType ability, @NotNull AbilityEffect effect) {
            int index = this.abilities.indexOf(ability);

            if (index >= 0) {
                this.effects.set(index, effect);
            } else {
                this.abilities.add(ability);
                this.effects.add(effect);
            }

            return this;
        }

        /**
         * Builds a {@link StandardAbilitySystem} instance with these effects.
         *
         * @return the built {@link StandardAbilitySystem} instance
         */
        public @NotNull StandardAbilitySystem build() {
            return new StandardAbilitySystem(this);
        }
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard ability system is not attached.");
        }

        return value;
    }

    /**
     * Finds the most abilities a unit type of a content lists.
     */
    private static int findAbilityCount(@NotNull ContentDefinition definition) {
        TypeRegistry<UnitType> unitTypes = definition.getTypes(UnitType.KIND);
        int abilityCount = 0;

        for (int typeIndex = 0; typeIndex < unitTypes.getCount(); typeIndex++) {
            List<OrderType> abilities = definition.getDefinition(UnitType.KIND, typeIndex).get(UnitProperties.ABILITIES);

            abilityCount = Math.max(abilityCount, abilities != null ? abilities.size() : 0);
        }

        return abilityCount;
    }

    /**
     * Finds an ability in a list.
     */
    private static int indexOf(@NotNull OrderType @NotNull [] abilities, @NotNull OrderType ability) {
        for (int index = 0; index < abilities.length; index++) {
            if (abilities[index] == ability) {
                return index;
            }
        }

        return -1;
    }


    private final @NotNull List<@NotNull OrderType> effectAbilities;
    private final @NotNull List<@NotNull AbilityEffect> abilityEffects;

    private @Nullable ColumnKey<IntColumn> readyTickKey;
    private int slotCount;

    private @Nullable Game game;
    private @Nullable UnitBounds bounds;
    private @Nullable EnergySystem energy;
    private @Nullable TypeRegistry<UnitType> unitTypes;
    private @Nullable TypeRegistry<OrderType> orderTypes;

    private @NotNull OrderType @Nullable [] @Nullable [] unitAbilities;
    private @Nullable AbilityEffect @Nullable [] effects;
    private int @Nullable [] energyCosts;
    private int @Nullable [] cooldowns;
    private int @Nullable [] castRanges;
    private @NotNull OrderTargetKind @Nullable [] targetKinds;
    private TargetFilter.@NotNull Resolved @Nullable [] filters;

    private @Nullable IntColumn layers;
    private @Nullable IntColumn tags;

    private @Nullable IntColumn readyTicks;
    private int @Nullable [] keptReadyTicks;

    private @NotNull AbilityCast @Nullable [] casts;
    private int castDepth;

    private @Nullable EventChannel<AbilityCastEvent> abilityCast;

    /**
     * Creates a {@link StandardAbilitySystem} instance with the effects of a builder.
     *
     * @param builder the builder
     */
    protected StandardAbilitySystem(@NotNull Builder builder) {
        this.effectAbilities = List.copyOf(builder.abilities);
        this.abilityEffects  = List.copyOf(builder.effects);

        this.readyTickKey = null;
        this.slotCount    = 0;

        this.game       = null;
        this.bounds     = null;
        this.energy     = null;
        this.unitTypes  = null;
        this.orderTypes = null;

        this.unitAbilities = null;
        this.effects       = null;
        this.energyCosts   = null;
        this.cooldowns     = null;
        this.castRanges    = null;
        this.targetKinds   = null;
        this.filters       = null;

        this.layers = null;
        this.tags   = null;

        this.readyTicks     = null;
        this.keptReadyTicks = null;

        this.casts     = null;
        this.castDepth = 0;

        this.abilityCast = null;
    }

    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit column of the cooldowns, one value per ability of the unit type that lists the most.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        int abilityCount = Math.max(1, findAbilityCount(registrar.getContentDefinition()));
        ColumnKey<IntColumn> key = ColumnKey.ofInts(READY_TICKS_NAME, abilityCount, 0, ColumnReset.ON_ALLOCATE);

        this.readyTickKey = key;
        this.slotCount    = abilityCount;

        registrar.addColumn(Unit.KIND, key);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Reads the abilities of every unit type and the values, filter and effect of every order type, binds the unit bounds, the game's
     * {@link EnergySystem} if it has one, the unit columns and the channel of {@link AbilityCastEvent}, then listens to
     * {@link UnitTypeChangedEvent}.
     *
     * @param game the game
     * @throws IllegalArgumentException if an effect names an order type that is not registered, or the unit pool lacks the column of this system ({@link #declareColumns})
     * @throws IllegalStateException    if the columns of this system are not declared
     */
    @Override
    public void attach(@NotNull Game game) {
        ContentDefinition definition = game.getContent().getDefinition();
        TypeRegistry<UnitType> units = definition.getTypes(UnitType.KIND);
        TypeRegistry<OrderType> orders = definition.getTypes(OrderType.KIND);
        TypeTable<UnitType> unitTable = game.getContent().getTable(UnitType.KIND);
        TypeTable<OrderType> orderTable = game.getContent().getTable(OrderType.KIND);
        OrderType[][] abilityLists = new OrderType[units.getCount()][];
        AbilityEffect[] orderEffects = new AbilityEffect[orders.getCount()];
        int[] costs = new int[orders.getCount()];
        int[] ticks = new int[orders.getCount()];
        int[] ranges = new int[orders.getCount()];
        OrderTargetKind[] kinds = new OrderTargetKind[orders.getCount()];
        TargetFilter.Resolved[] resolved = new TargetFilter.Resolved[orders.getCount()];
        AbilityCast[] reusedCasts = new AbilityCast[MAXIMUM_CAST_DEPTH];

        for (int index = 0; index < units.getCount(); index++) {
            List<OrderType> abilities = definition.getDefinition(UnitType.KIND, index).get(UnitProperties.ABILITIES);

            abilityLists[index] = abilities != null ? abilities.toArray(NO_ABILITIES) : NO_ABILITIES;
        }

        for (int index = 0; index < orders.getCount(); index++) {
            OrderType order = orders.get(index);

            costs[index]    = orderTable.get(OrderProperties.ENERGY_COST, order) << FixedPointUtils.FRACTION_BITS;
            ticks[index]    = orderTable.get(OrderProperties.COOLDOWN, order);
            ranges[index]   = orderTable.get(OrderProperties.CAST_RANGE, order);
            kinds[index]    = orderTable.get(OrderProperties.TARGET_KIND, order);
            resolved[index] = orderTable.get(OrderProperties.TARGETS, order).resolve(definition);
        }

        for (int index = 0; index < this.effectAbilities.size(); index++) {
            orderEffects[orders.requireIndex(this.effectAbilities.get(index))] = this.abilityEffects.get(index);
        }

        for (int depth = 0; depth < MAXIMUM_CAST_DEPTH; depth++) {
            reusedCasts[depth] = new AbilityCast(game, this);
        }

        this.game       = game;
        this.bounds     = game.getUnitBounds();
        this.energy     = game.findSystem(EnergySystem.KEY);
        this.unitTypes  = units;
        this.orderTypes = orders;

        this.unitAbilities = abilityLists;
        this.effects       = orderEffects;
        this.energyCosts   = costs;
        this.cooldowns     = ticks;
        this.castRanges    = ranges;
        this.targetKinds   = kinds;
        this.filters       = resolved;

        this.layers = unitTable.getColumn(UnitProperties.MOVEMENT_LAYER);
        this.tags   = unitTable.getColumn(UnitProperties.TAGS);

        this.readyTicks     = game.getPool(Unit.KIND).getColumn(requireAttached(this.readyTickKey));
        this.keptReadyTicks = new int[this.slotCount];

        this.casts     = reusedCasts;
        this.castDepth = 0;

        EventBus events = game.getEvents();

        this.abilityCast = events.getChannel(AbilityCastEvent.TYPE);

        events.addListener(UnitTypeChangedEvent.TYPE, this::onUnitTypeChanged);
    }


    /**
     * Checks whether a unit may use an ability on a target now, wherever the target is.
     *
     * @param caster  the unit that would use the ability
     * @param ability the ability order type
     * @param target  what the ability is aimed at: {@link OrderTarget#NONE} for an ability aimed at the caster itself
     * @return {@link ActionVerdict#ALLOWED} if the unit may use the ability, else why not
     * @throws IllegalArgumentException if the ability is not registered in the game content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict check(@NotNull Unit caster, @NotNull OrderType ability, @NotNull OrderTarget target) {
        int orderIndex = requireAttached(this.orderTypes).requireIndex(ability);
        ActionVerdict ready = this.checkCaster(caster, ability, orderIndex);

        if (!ready.isAllowed()) {
            return ready;
        }

        if (!this.isValidTarget(caster, ability, orderIndex, target)) {
            return ActionVerdict.INVALID_TARGET;
        }

        AbilityEffect effect = requireAttached(this.effects)[orderIndex];

        return effect != null ? effect.check(this.prepare(caster, ability, orderIndex, target)) : ActionVerdict.ALLOWED;
    }

    /**
     * Lets a unit use an ability on a target if it may ({@link #check}), wherever the target is: takes the energy, starts the cooldown, lets the
     * ability take effect and publishes {@link AbilityCastEvent}.
     *
     * @param caster  the unit that uses the ability
     * @param ability the ability order type
     * @param target  what the ability is aimed at: {@link OrderTarget#NONE} for an ability aimed at the caster itself
     * @return the verdict of the check; the ability was used if it is allowed
     * @throws IllegalArgumentException if the ability is not registered in the game content
     * @throws IllegalStateException    if the system is not attached, or the uses nest deeper than {@value #MAXIMUM_CAST_DEPTH}
     */
    @Override
    public @NotNull ActionVerdict cast(@NotNull Unit caster, @NotNull OrderType ability, @NotNull OrderTarget target) {
        ActionVerdict verdict = this.check(caster, ability, target);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        int orderIndex = requireAttached(this.orderTypes).requireIndex(ability);
        int cost = requireAttached(this.energyCosts)[orderIndex];
        AbilityEffect effect = requireAttached(this.effects)[orderIndex];
        AbilityCast current = this.prepare(caster, ability, orderIndex, target);
        EnergySystem energySystem = this.energy;

        if (cost > 0 && energySystem != null) {
            energySystem.spend(caster, cost);
        }

        this.setCooldown(caster, ability, requireAttached(this.cooldowns)[orderIndex]);

        if (effect != null) {
            this.applyEffect(effect, current);
        }

        EventChannel<AbilityCastEvent> channel = requireAttached(this.abilityCast);

        if (channel.isListened()) {
            AbilityCastEvent event = channel.prepare();

            event.set(caster, ability, current.getTarget());
            channel.publish(event);
        }

        return verdict;
    }

    /**
     * Checks whether a target is within the range of an ability of a unit, so the unit uses it where it stands.
     *
     * @param caster  the unit that uses the ability
     * @param ability the ability order type
     * @param target  what the ability is aimed at: {@link OrderTarget#NONE} for an ability aimed at the caster itself
     * @return {@code true} if the target is within the range, {@code false} otherwise
     * @throws IllegalArgumentException if the ability is not registered in the game content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public boolean isInRange(@NotNull Unit caster, @NotNull OrderType ability, @NotNull OrderTarget target) {
        int orderIndex = requireAttached(this.orderTypes).requireIndex(ability);
        OrderTargetKind kind = requireAttached(this.targetKinds)[orderIndex];
        long range = requireAttached(this.castRanges)[orderIndex];
        Unit targetUnit = target.findUnit();

        if (kind == OrderTargetKind.NONE || target.isNone()) {
            return true;
        }

        if (targetUnit != null && kind != OrderTargetKind.POINT) {
            return requireAttached(this.bounds).getGap(caster, targetUnit) <= range;
        }

        long horizontal = (long) target.getX() - caster.getPositionX();
        long vertical = (long) target.getY() - caster.getPositionY();

        return horizontal * horizontal + vertical * vertical <= range * range;
    }

    /**
     * Returns the ticks until a unit may use an ability again.
     *
     * @param unit    the unit
     * @param ability the ability order type
     * @return the ticks, {@code 0} for an ability that is ready or that the unit's type does not list
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getCooldown(@NotNull Unit unit, @NotNull OrderType ability) {
        int slot = this.findSlot(unit, ability);

        if (slot < 0) {
            return 0;
        }

        return Math.max(0, requireAttached(this.readyTicks).get(unit.getIndex(), slot) - requireAttached(this.game).getTick());
    }

    /**
     * Sets the ticks until a unit may use an ability again, such as a cooldown that several abilities share. Changes nothing for an ability the
     * unit's type does not list. A cooldown that would end past the largest tick ends at that tick.
     *
     * @param unit    the unit
     * @param ability the ability order type
     * @param ticks   the ticks, {@code 0} for an ability that is ready at once
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setCooldown(@NotNull Unit unit, @NotNull OrderType ability, int ticks) {
        int slot = this.findSlot(unit, ability);

        if (slot >= 0) {
            long readyTick = (long) requireAttached(this.game).getTick() + Math.max(0, ticks);

            requireAttached(this.readyTicks).set(unit.getIndex(), slot, (int) Math.min(Integer.MAX_VALUE, readyTick));
        }
    }


    /**
     * Checks whether an ability of a caster takes effect on a unit: the unit is in the game on the map, has a type and an owner, and the
     * ability's target filter selects its type and the relation of its owner to the caster's owner; a filter without relations selects enemies.
     *
     * @param caster  the unit that uses the ability
     * @param ability the ability order type
     * @param unit    the unit
     * @return {@code true} if the ability takes effect on the unit, {@code false} otherwise
     * @throws IllegalArgumentException if the ability is not registered in the game content
     * @throws IllegalStateException    if the system is not attached
     */
    protected boolean isSelected(@NotNull Unit caster, @NotNull OrderType ability, @NotNull Unit unit) {
        int typeIndex = unit.getTypeIndex();
        TargetFilter.Resolved filter = requireAttached(this.filters)[requireAttached(this.orderTypes).requireIndex(ability)];
        TargetRelation relation = TargetRelation.of(requireAttached(this.game).getRelations(), caster.findOwner(), unit.findOwner());

        if (!unit.isInWorld() || typeIndex == TypeRegistry.NO_INDEX || relation == null) {
            return false;
        }

        boolean relationSelected = filter.isRelationListed() ? filter.matchesRelation(relation) : relation == TargetRelation.ENEMY;

        return relationSelected && filter.matches(requireAttached(this.layers).get(typeIndex), requireAttached(this.tags), typeIndex);
    }

    /**
     * Keeps the cooldown of each ability that both the previous and the new type of the unit list, and clears the others.
     *
     * @param event the event of the unit with its new type
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitTypeChanged(@NotNull UnitTypeChangedEvent event) {
        Unit unit = event.getUnit();
        UnitType previousType = event.findPreviousType();
        IntColumn column = requireAttached(this.readyTicks);
        int[] kept = requireAttached(this.keptReadyTicks);
        OrderType[] previous = previousType != null ? this.getAbilities(requireAttached(this.unitTypes).indexOf(previousType)) : NO_ABILITIES;
        OrderType[] current = this.getAbilities(unit.getTypeIndex());

        for (int slot = 0; slot < kept.length; slot++) {
            int previousSlot = slot < current.length ? indexOf(previous, current[slot]) : -1;

            kept[slot] = previousSlot >= 0 ? column.get(unit.getIndex(), previousSlot) : 0;
        }

        for (int slot = 0; slot < kept.length; slot++) {
            column.set(unit.getIndex(), slot, kept[slot]);
        }
    }

    /**
     * Checks the caster of an ability whatever the target: owner, game, listed ability, completion, energy and cooldown.
     */
    private @NotNull ActionVerdict checkCaster(@NotNull Unit caster, @NotNull OrderType ability, int orderIndex) {
        if (caster.findOwner() == null) {
            return ActionVerdict.NOT_OWNED;
        }

        if (!caster.isInGame() || this.findSlot(caster, ability) < 0) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (!caster.isComplete()) {
            return ActionVerdict.NOT_COMPLETE;
        }

        int cost = requireAttached(this.energyCosts)[orderIndex];
        EnergySystem energySystem = this.energy;

        if (cost > 0 && (energySystem == null || energySystem.getEnergy(caster) < cost)) {
            return ActionVerdict.NOT_ENOUGH_ENERGY;
        }

        return this.getCooldown(caster, ability) > 0 ? ActionVerdict.COOLING_DOWN : ActionVerdict.ALLOWED;
    }

    /**
     * Checks a target against the target kind and filter of an ability.
     */
    private boolean isValidTarget(@NotNull Unit caster, @NotNull OrderType ability, int orderIndex, @NotNull OrderTarget target) {
        Unit targetUnit = target.findUnit();

        return switch (requireAttached(this.targetKinds)[orderIndex]) {
            case NONE -> true;
            case POINT -> !target.isNone();
            case UNIT -> targetUnit != null && this.isSelected(caster, ability, targetUnit);
            case POINT_OR_UNIT -> !target.isNone() && (targetUnit == null || this.isSelected(caster, ability, targetUnit));
        };
    }

    /**
     * Sets the cast of the current depth to a use, with the target as the target kind of the ability keeps it.
     */
    private @NotNull AbilityCast prepare(@NotNull Unit caster, @NotNull OrderType ability, int orderIndex, @NotNull OrderTarget target) {
        if (this.castDepth >= MAXIMUM_CAST_DEPTH) {
            throw Exceptions.newIllegalStateException("The uses of abilities nest deeper than {0}.", MAXIMUM_CAST_DEPTH);
        }

        return requireAttached(this.casts)[this.castDepth].set(caster, ability, requireAttached(this.targetKinds)[orderIndex], target);
    }

    /**
     * Applies an effect one depth deeper, so the uses its effect makes get casts of their own.
     */
    private void applyEffect(@NotNull AbilityEffect effect, @NotNull AbilityCast current) {
        this.castDepth++;

        try {
            effect.apply(current);
        } finally {
            this.castDepth--;
        }
    }

    private int findSlot(@NotNull Unit unit, @NotNull OrderType ability) {
        return indexOf(this.getAbilities(unit.getTypeIndex()), ability);
    }

    private @NotNull OrderType @NotNull [] getAbilities(int typeIndex) {
        OrderType[][] lists = requireAttached(this.unitAbilities);

        return typeIndex >= 0 && typeIndex < lists.length ? lists[typeIndex] : NO_ABILITIES;
    }
}
