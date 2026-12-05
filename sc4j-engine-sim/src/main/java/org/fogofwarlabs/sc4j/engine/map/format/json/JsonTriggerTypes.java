package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelation;
import org.fogofwarlabs.sc4j.engine.trigger.action.*;
import org.fogofwarlabs.sc4j.engine.trigger.condition.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Holds the condition and action types the engine map format reads by name: for each name the reader that builds its object
 * ({@link JsonConditionReader}, {@link JsonActionReader}). A game adds its own types (or replaces a standard one) on a builder of the standard
 * types and gives the result to its {@link JsonMapLoader}.
 * {@snippet :
 * JsonTriggerTypes types = JsonTriggerTypes.createStandardBuilder()
 *                                          .addCondition("switch", fields -> new SwitchCondition(fields.getInt("switch", 0)))
 *                                          .build();
 * MapModel map = new JsonMapLoader(schema, types).load(file);
 *}
 * <p>
 * The standard types and their fields (see {@link JsonTriggerFields} for the forms; {@code player} defaults to the current player):
 * <ul>
 *     <li>Conditions: {@code always}, {@code never}; {@code elapsed-ticks} ({@code comparison}, {@code amount}); {@code unit-count} (the unit
 *     filter {@code player}, {@code unitType}, {@code unitTag}, {@code location}; {@code comparison}, {@code amount}); {@code opponents-defeated}
 *     ({@code player}); {@code timer} ({@code timer}, {@code comparison}, {@code amount}); {@code resource-amount} ({@code player},
 *     {@code resourceKind}, {@code comparison}, {@code amount}).</li>
 *     <li>Actions: {@code victory}, {@code defeat}, {@code draw} ({@code player}); {@code display-message} ({@code player}, {@code text});
 *     {@code set-timer} ({@code timer}, {@code amount}); {@code wait} ({@code amount}); {@code repeat-trigger}; {@code create-units} ({@code player},
 *     {@code unitType}, {@code location}, {@code amount}, default {@code 1}); {@code remove-units} (the unit filter; {@code amount}, default all);
 *     {@code give-units} (the unit filter, {@code targetPlayer}; {@code amount}, default all); {@code move-location} (the unit filter,
 *     {@code destination}: the location it centres on the filter's first unit); {@code set-relation} ({@code player}, {@code otherPlayer},
 *     {@code relation}: {@code "ally"}, {@code "neutral"} or {@code "enemy"}).</li>
 * </ul>
 */
public final class JsonTriggerTypes {
    /**
     * The standard condition and action types.
     */
    public static final @NotNull JsonTriggerTypes STANDARD = createStandardBuilder().build();

    /**
     * Builds {@link JsonTriggerTypes} instances.
     */
    public static final class Builder {
        private final @NotNull Map<@NotNull String, @NotNull JsonConditionReader> conditions;
        private final @NotNull Map<@NotNull String, @NotNull JsonActionReader> actions;

        /**
         * Creates a {@link Builder} instance without types.
         */
        public Builder() {
            this.conditions = new LinkedHashMap<>();
            this.actions    = new LinkedHashMap<>();
        }

        /**
         * Registers a condition type, replacing a type of the same name.
         *
         * @param name   the type name a map names it by
         * @param reader builds the condition from its fields
         * @return this instance for chaining
         */
        public @NotNull Builder addCondition(@NotNull String name, @NotNull JsonConditionReader reader) {
            this.conditions.put(name, reader);

            return this;
        }

        /**
         * Registers an action type, replacing a type of the same name.
         *
         * @param name   the type name a map names it by
         * @param reader builds the action from its fields
         * @return this instance for chaining
         */
        public @NotNull Builder addAction(@NotNull String name, @NotNull JsonActionReader reader) {
            this.actions.put(name, reader);

            return this;
        }

        /**
         * Builds a {@link JsonTriggerTypes} instance with these types.
         *
         * @return the built {@link JsonTriggerTypes} instance
         */
        public @NotNull JsonTriggerTypes build() {
            return new JsonTriggerTypes(this);
        }
    }

    /**
     * Creates a builder with the standard condition and action types registered, to which a game adds its own.
     *
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder createStandardBuilder() {
        Builder builder = new Builder();

        builder.addCondition("always", fields -> ConstantCondition.ALWAYS);
        builder.addCondition("never", fields -> ConstantCondition.NEVER);
        builder.addCondition("elapsed-ticks", fields -> new ElapsedTimeCondition(fields.getComparison("comparison"), fields.getInt("amount", 0)));
        builder.addCondition("unit-count", fields -> new UnitCountCondition(fields.getUnitFilter(), fields.getComparison("comparison"),
                                                                            fields.getInt("amount", 0)));
        builder.addCondition("opponents-defeated", fields -> new OpponentsDefeatedCondition(fields.getPlayer("player")));
        builder.addCondition("timer", fields -> new TimerCondition(readTimer(fields), fields.getComparison("comparison"),
                                                                   fields.getInt("amount", 0)));
        builder.addCondition("resource-amount", fields -> new ResourceAmountCondition(fields.getPlayer("player"),
                                                                                      fields.requireType(ResourceKind.KIND, "resourceKind"),
                                                                                      fields.getComparison("comparison"),
                                                                                      fields.getInt("amount", 0)));

        builder.addAction("victory", fields -> new OutcomeAction(fields.getPlayer("player"), PlayerOutcome.VICTORY));
        builder.addAction("defeat", fields -> new OutcomeAction(fields.getPlayer("player"), PlayerOutcome.DEFEAT));
        builder.addAction("draw", fields -> new OutcomeAction(fields.getPlayer("player"), PlayerOutcome.DRAW));
        builder.addAction("display-message", fields -> new DisplayTextAction(fields.getPlayer("player"), fields.getText("text", "")));
        builder.addAction("set-timer", fields -> new SetTimerAction(readTimer(fields), fields.getInt("amount", 0)));
        builder.addAction("wait", fields -> new WaitAction(fields.getInt("amount", 0)));
        builder.addAction("repeat-trigger", fields -> RepeatTriggerAction.INSTANCE);
        builder.addAction("create-units", fields -> new CreateUnitsAction(fields.getPlayer("player"), fields.requireType(UnitType.KIND, "unitType"),
                                                                          fields.requireRegion("location"), fields.getInt("amount", 1)));
        builder.addAction("remove-units", fields -> new RemoveUnitsAction(fields.getUnitFilter(),
                                                                          fields.getInt("amount", RemoveUnitsAction.ALL_UNITS)));
        builder.addAction("give-units", fields -> new GiveUnitsAction(fields.getUnitFilter(), fields.getPlayer("targetPlayer"),
                                                                      fields.getInt("amount", RemoveUnitsAction.ALL_UNITS)));
        builder.addAction("move-location", fields -> new MoveRegionAction(fields.requireRegion("destination"), fields.getUnitFilter()));
        builder.addAction("set-relation", fields -> new SetRelationAction(fields.getPlayer("player"), fields.getPlayer("otherPlayer"),
                                                                          readRelation(fields)));

        return builder;
    }

    private static int readTimer(@NotNull JsonTriggerFields fields) throws IOException {
        int timer = fields.getInt("timer", 0);

        if (timer < 0) {
            throw Exceptions.newIOException("{0}: no timer {1}.", fields.getObject().getLocation("timer"), timer);
        }

        return timer;
    }

    private static @NotNull PlayerRelation readRelation(@NotNull JsonTriggerFields fields) throws IOException {
        String name = fields.getObject().getText("relation");

        for (PlayerRelation relation : PlayerRelation.values()) {
            if (relation.name().equalsIgnoreCase(name)) {
                return relation;
            }
        }

        throw Exceptions.newIOException("{0}: unknown relation {1}.", fields.getObject().getLocation("relation"), name);
    }

    private final @NotNull Map<@NotNull String, @NotNull JsonConditionReader> conditions;
    private final @NotNull Map<@NotNull String, @NotNull JsonActionReader> actions;

    private JsonTriggerTypes(@NotNull Builder builder) {
        this.conditions = Collections.unmodifiableMap(new LinkedHashMap<>(builder.conditions));
        this.actions    = Collections.unmodifiableMap(new LinkedHashMap<>(builder.actions));
    }

    /**
     * Finds the reader of a condition type.
     *
     * @param name the type name
     * @return the reader, or {@code null} if no condition type has the name
     */
    public @Nullable JsonConditionReader findCondition(@NotNull String name) {
        return this.conditions.get(name);
    }

    /**
     * Finds the reader of an action type.
     *
     * @param name the type name
     * @return the reader, or {@code null} if no action type has the name
     */
    public @Nullable JsonActionReader findAction(@NotNull String name) {
        return this.actions.get(name);
    }
}
