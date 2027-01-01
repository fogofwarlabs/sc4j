package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelation;
import org.fogofwarlabs.sc4j.engine.game.Team;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.fogofwarlabs.sc4j.engine.trigger.action.*;
import org.fogofwarlabs.sc4j.engine.trigger.condition.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Holds the readers and writers of the condition, action and player selector types of the engine map format by type name
 * ({@link JsonConditionReader} with {@link JsonConditionWriter}, {@link JsonActionReader} with {@link JsonActionWriter},
 * {@link JsonPlayerSelectorReader} with {@link JsonPlayerSelectorWriter}). A mod adds or replaces types on a builder of the engine default types
 * and passes the result to its {@link JsonMapLoader} and {@link JsonMapWriter}.
 * {@snippet :
 * JsonTriggerTypes types = JsonTriggerTypes.createStandardBuilder()
 *                                          .addCondition("daytime", fields -> new DaytimeCondition(fields.getInt("hour", 0)),
 *                                                        (condition, fields) -> {
 *                                                            if (!(condition instanceof DaytimeCondition daytime)) {
 *                                                                return false;
 *                                                            }
 *
 *                                                            fields.setInt("hour", daytime.getHour());
 *
 *                                                            return true;
 *                                                        })
 *                                          .build();
 * MapModel map = new JsonMapLoader(schema, types, JsonMapSections.STANDARD).load(file);
 *}
 * <p>
 * A condition, action or player selector is written with the type of the first writer in registration order that writes it; a replaced type keeps
 * its place.
 * <p>
 * The engine default types and their fields (see {@link JsonTriggerFieldReader} for the forms; {@code player} defaults to the current player):
 * <ul>
 *     <li>Conditions: {@code always}, {@code never}; {@code elapsed-ticks} ({@code comparison}, {@code amount}); {@code unit-count} (the unit
 *     filter {@code player}, {@code unitType}, {@code unitTag}, {@code location}; {@code comparison}, {@code amount}); {@code opponents-defeated}
 *     ({@code player}); {@code timer} ({@code timer}, {@code comparison}, {@code amount}); {@code resource-amount} ({@code player},
 *     {@code resourceKind}, {@code comparison}, {@code amount}); {@code variable} ({@code variable}, {@code comparison}, {@code amount};
 *     {@code player} for a variable each player has).</li>
 *     <li>Actions: {@code victory}, {@code defeat}, {@code draw} ({@code player}); {@code display-message} ({@code player}, {@code text});
 *     {@code set-timer} ({@code timer}, {@code operation}, {@code amount}); {@code pause-timer}, {@code resume-timer} ({@code timer});
 *     {@code set-resource} ({@code player}, {@code resourceKind}, {@code operation}, {@code amount}); {@code set-variable} ({@code variable},
 *     {@code operation}, {@code amount}; {@code player} for a variable each player has); {@code wait} ({@code amount}); {@code repeat-trigger};
 *     {@code create-units} ({@code player}, {@code unitType}, {@code location}, {@code amount}, default {@code 1}); {@code remove-units},
 *     {@code kill-units} (the unit filter; {@code amount}, default all); {@code order-units} (the unit filter, {@code order}: the content id of
 *     an order type, {@code destination}: the location the order is aimed at, default nothing; {@code amount}, default all); {@code give-units}
 *     (the unit filter, {@code targetPlayer}; {@code amount}, default all); {@code move-location} (the unit filter, {@code destination}: the
 *     location it centers on the filter's first unit); {@code set-relation} ({@code player}, {@code otherPlayer}, {@code relation}:
 *     {@code "ally"}, {@code "neutral"} or {@code "enemy"}).</li>
 *     <li>Player selectors: {@code current}, {@code all}, {@code allies}, {@code enemies}, {@code neutral} (the constants of
 *     {@link PlayerSelector}); {@code team} ({@code team}: the team number).</li>
 * </ul>
 */
public final class JsonTriggerTypes {
    /**
     * The engine default condition, action and player selector types.
     */
    public static final @NotNull JsonTriggerTypes STANDARD = createStandardBuilder().build();

    /**
     * Builds {@link JsonTriggerTypes} instances.
     */
    public static final class Builder {
        private final @NotNull Map<@NotNull String, @NotNull JsonConditionReader> conditionReaders;
        private final @NotNull Map<@NotNull String, @NotNull JsonConditionWriter> conditionWriters;

        private final @NotNull Map<@NotNull String, @NotNull JsonActionReader> actionReaders;
        private final @NotNull Map<@NotNull String, @NotNull JsonActionWriter> actionWriters;

        private final @NotNull Map<@NotNull String, @NotNull JsonPlayerSelectorReader> playerSelectorReaders;
        private final @NotNull Map<@NotNull String, @NotNull JsonPlayerSelectorWriter> playerSelectorWriters;

        /**
         * Creates a {@link Builder} instance with the engine default player selector types, without condition and action types.
         */
        public Builder() {
            this.conditionReaders = new LinkedHashMap<>();
            this.conditionWriters = new LinkedHashMap<>();

            this.actionReaders = new LinkedHashMap<>();
            this.actionWriters = new LinkedHashMap<>();

            this.playerSelectorReaders = new LinkedHashMap<>();
            this.playerSelectorWriters = new LinkedHashMap<>();

            this.addPlayerSelector("current", fields -> PlayerSelector.CURRENT, (player, fields) -> player == PlayerSelector.CURRENT);
            this.addPlayerSelector("all", fields -> PlayerSelector.ALL, (player, fields) -> player == PlayerSelector.ALL);
            this.addPlayerSelector("allies", fields -> PlayerSelector.ALLIES, (player, fields) -> player == PlayerSelector.ALLIES);
            this.addPlayerSelector("enemies", fields -> PlayerSelector.ENEMIES, (player, fields) -> player == PlayerSelector.ENEMIES);
            this.addPlayerSelector("neutral", fields -> PlayerSelector.NEUTRAL, (player, fields) -> player == PlayerSelector.NEUTRAL);
            this.addPlayerSelector("team", JsonTriggerTypes::readTeam, JsonTriggerTypes::writeTeam);
        }

        /**
         * Registers a condition type, replacing a type of the same name.
         *
         * @param name   the type name a map names it by
         * @param reader builds the condition from its fields
         * @param writer writes the fields of a condition of the type
         * @return this instance for chaining
         */
        public @NotNull Builder addCondition(@NotNull String name, @NotNull JsonConditionReader reader, @NotNull JsonConditionWriter writer) {
            this.conditionReaders.put(name, reader);
            this.conditionWriters.put(name, writer);

            return this;
        }

        /**
         * Registers an action type, replacing a type of the same name.
         *
         * @param name   the type name a map names it by
         * @param reader builds the action from its fields
         * @param writer writes the fields of an action of the type
         * @return this instance for chaining
         */
        public @NotNull Builder addAction(@NotNull String name, @NotNull JsonActionReader reader, @NotNull JsonActionWriter writer) {
            this.actionReaders.put(name, reader);
            this.actionWriters.put(name, writer);

            return this;
        }

        /**
         * Registers a player selector type, replacing a type of the same name.
         *
         * @param name   the type name a map names it by
         * @param reader builds the player selector from its fields
         * @param writer writes the fields of a player selector of the type
         * @return this instance for chaining
         */
        public @NotNull Builder addPlayerSelector(@NotNull String name, @NotNull JsonPlayerSelectorReader reader,
                                                  @NotNull JsonPlayerSelectorWriter writer) {
            this.playerSelectorReaders.put(name, reader);
            this.playerSelectorWriters.put(name, writer);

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
     * Creates a builder with the engine default condition, action and player selector types registered.
     *
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder createStandardBuilder() {
        Builder builder = new Builder();

        builder.addCondition("always", fields -> ConstantCondition.ALWAYS, (condition, fields) -> condition == ConstantCondition.ALWAYS);
        builder.addCondition("never", fields -> ConstantCondition.NEVER, (condition, fields) -> condition == ConstantCondition.NEVER);
        builder.addCondition("elapsed-ticks", fields -> new ElapsedTimeCondition(fields.getComparison("comparison"), fields.getInt("amount", 0)),
                             JsonTriggerTypes::writeElapsedTicks);
        builder.addCondition("unit-count", fields -> new UnitCountCondition(fields.getUnitFilter(), fields.getComparison("comparison"),
                                                                            fields.getInt("amount", 0)),
                             JsonTriggerTypes::writeUnitCount);
        builder.addCondition("opponents-defeated", fields -> new OpponentsDefeatedCondition(fields.getPlayer("player")),
                             JsonTriggerTypes::writeOpponentsDefeated);
        builder.addCondition("timer", fields -> new TimerCondition(readTimer(fields), fields.getComparison("comparison"),
                                                                   fields.getInt("amount", 0)),
                             JsonTriggerTypes::writeTimer);
        builder.addCondition("resource-amount", fields -> new ResourceAmountCondition(fields.getPlayer("player"),
                                                                                      fields.requireType(ResourceKind.KIND, "resourceKind"),
                                                                                      fields.getComparison("comparison"),
                                                                                      fields.getInt("amount", 0)),
                             JsonTriggerTypes::writeResourceAmount);
        builder.addCondition("variable", JsonTriggerTypes::readVariableCondition, JsonTriggerTypes::writeVariableCondition);

        builder.addAction("victory", fields -> new OutcomeAction(fields.getPlayer("player"), PlayerOutcome.VICTORY),
                          (action, fields) -> writeOutcome(action, PlayerOutcome.VICTORY, fields));
        builder.addAction("defeat", fields -> new OutcomeAction(fields.getPlayer("player"), PlayerOutcome.DEFEAT),
                          (action, fields) -> writeOutcome(action, PlayerOutcome.DEFEAT, fields));
        builder.addAction("draw", fields -> new OutcomeAction(fields.getPlayer("player"), PlayerOutcome.DRAW),
                          (action, fields) -> writeOutcome(action, PlayerOutcome.DRAW, fields));
        builder.addAction("display-message", fields -> new DisplayTextAction(fields.getPlayer("player"), fields.getText("text", "")),
                          JsonTriggerTypes::writeDisplayMessage);
        builder.addAction("set-timer", fields -> new SetTimerAction(readTimer(fields), fields.getOperation("operation"), fields.getInt("amount", 0)),
                          JsonTriggerTypes::writeSetTimer);
        builder.addAction("pause-timer", fields -> new PauseTimerAction(readTimer(fields), true),
                          (action, fields) -> writePauseTimer(action, true, fields));
        builder.addAction("resume-timer", fields -> new PauseTimerAction(readTimer(fields), false),
                          (action, fields) -> writePauseTimer(action, false, fields));
        builder.addAction("set-resource", fields -> new SetResourceAction(fields.getPlayer("player"),
                                                                          fields.requireType(ResourceKind.KIND, "resourceKind"),
                                                                          fields.getOperation("operation"), fields.getInt("amount", 0)),
                          JsonTriggerTypes::writeSetResource);
        builder.addAction("set-variable", JsonTriggerTypes::readSetVariable, JsonTriggerTypes::writeSetVariable);
        builder.addAction("wait", fields -> new WaitAction(fields.getInt("amount", 0)), JsonTriggerTypes::writeWait);
        builder.addAction("repeat-trigger", fields -> RepeatTriggerAction.INSTANCE, (action, fields) -> action == RepeatTriggerAction.INSTANCE);
        builder.addAction("create-units", fields -> new CreateUnitsAction(fields.getPlayer("player"), fields.requireType(UnitType.KIND, "unitType"),
                                                                          fields.requireRegion("location"), fields.getInt("amount", 1)),
                          JsonTriggerTypes::writeCreateUnits);
        builder.addAction("remove-units", fields -> new RemoveUnitsAction(fields.getUnitFilter(), RemovalCause.REMOVED,
                                                                          fields.getInt("amount", UnitAction.ALL_UNITS)),
                          (action, fields) -> writeRemoveUnits(action, RemovalCause.REMOVED, fields));
        builder.addAction("kill-units", fields -> new RemoveUnitsAction(fields.getUnitFilter(), RemovalCause.DEATH,
                                                                        fields.getInt("amount", UnitAction.ALL_UNITS)),
                          (action, fields) -> writeRemoveUnits(action, RemovalCause.DEATH, fields));
        builder.addAction("give-units", fields -> new GiveUnitsAction(fields.getUnitFilter(), fields.getPlayer("targetPlayer"),
                                                                      fields.getInt("amount", UnitAction.ALL_UNITS)),
                          JsonTriggerTypes::writeGiveUnits);
        builder.addAction("order-units", fields -> new OrderUnitsAction(fields.getUnitFilter(), fields.requireType(OrderType.KIND, "order"),
                                                                        fields.findRegion("destination"),
                                                                        fields.getInt("amount", UnitAction.ALL_UNITS)),
                          JsonTriggerTypes::writeOrderUnits);
        builder.addAction("move-location", fields -> new MoveRegionAction(fields.requireRegion("destination"), fields.getUnitFilter()),
                          JsonTriggerTypes::writeMoveLocation);
        builder.addAction("set-relation", fields -> new SetRelationAction(fields.getPlayer("player"), fields.getPlayer("otherPlayer"),
                                                                          readRelation(fields)),
                          JsonTriggerTypes::writeSetRelation);

        return builder;
    }

    private static int readTimer(@NotNull JsonTriggerFieldReader fields) throws IOException {
        int timer = fields.getInt("timer", 0);

        if (timer < 0) {
            throw Exceptions.newIOException("{0}: no timer {1}.", fields.getObject().getLocation("timer"), timer);
        }

        return timer;
    }

    private static @NotNull PlayerRelation readRelation(@NotNull JsonTriggerFieldReader fields) throws IOException {
        String name = fields.getObject().getText("relation");

        for (PlayerRelation relation : PlayerRelation.values()) {
            if (relation.name().equalsIgnoreCase(name)) {
                return relation;
            }
        }

        throw Exceptions.newIOException("{0}: unknown relation {1}.", fields.getObject().getLocation("relation"), name);
    }

    private static @NotNull VariableCondition readVariableCondition(@NotNull JsonTriggerFieldReader fields) throws IOException {
        TriggerVariable variable = fields.requireVariable("variable");

        return new VariableCondition(readVariablePlayer(variable, fields), variable, fields.getComparison("comparison"), fields.getInt("amount", 0));
    }

    private static @NotNull SetVariableAction readSetVariable(@NotNull JsonTriggerFieldReader fields) throws IOException {
        TriggerVariable variable = fields.requireVariable("variable");

        return new SetVariableAction(readVariablePlayer(variable, fields), variable, fields.getOperation("operation"), fields.getInt("amount", 0));
    }

    /**
     * Reads the players of a variable; a variable of the game has no field for them.
     */
    private static @NotNull PlayerSelector readVariablePlayer(@NotNull TriggerVariable variable,
                                                              @NotNull JsonTriggerFieldReader fields) throws IOException {
        return variable.getScope() == TriggerVariableScope.PLAYER ? fields.getPlayer("player") : PlayerSelector.CURRENT;
    }

    private static @NotNull PlayerSelector readTeam(@NotNull JsonTriggerFieldReader fields) throws IOException {
        int team = fields.getObject().getInt("team");

        if (team < 0) {
            throw Exceptions.newIOException("{0}: invalid team {1}.", fields.getObject().getLocation("team"), team);
        }

        return PlayerSelector.ofTeam(Team.of(team));
    }


    private static boolean writeElapsedTicks(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) {
        if (!(condition instanceof ElapsedTimeCondition elapsed)) {
            return false;
        }

        fields.setComparison("comparison", elapsed.getComparison());
        fields.setInt("amount", elapsed.getTime());

        return true;
    }

    private static boolean writeUnitCount(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(condition instanceof UnitCountCondition count)) {
            return false;
        }

        fields.setUnitFilter(count.getUnits());
        fields.setComparison("comparison", count.getComparison());
        fields.setInt("amount", count.getAmount());

        return true;
    }

    private static boolean writeOpponentsDefeated(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(condition instanceof OpponentsDefeatedCondition defeated)) {
            return false;
        }

        fields.setPlayer("player", defeated.getPlayer());

        return true;
    }

    private static boolean writeTimer(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) {
        if (!(condition instanceof TimerCondition timer)) {
            return false;
        }

        fields.setInt("timer", timer.getTimer());
        fields.setComparison("comparison", timer.getComparison());
        fields.setInt("amount", timer.getTime());

        return true;
    }

    private static boolean writeResourceAmount(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(condition instanceof ResourceAmountCondition amount)) {
            return false;
        }

        fields.setPlayer("player", amount.getPlayer());
        fields.setType("resourceKind", amount.getResourceKind());
        fields.setComparison("comparison", amount.getComparison());
        fields.setInt("amount", amount.getAmount());

        return true;
    }

    private static boolean writeVariableCondition(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(condition instanceof VariableCondition variable)) {
            return false;
        }

        writeVariable(variable.getVariable(), variable.getPlayer(), fields);
        fields.setComparison("comparison", variable.getComparison());
        fields.setInt("amount", variable.getAmount());

        return true;
    }

    /**
     * Writes a variable and its players; a variable of the game has no field for them.
     */
    private static void writeVariable(@NotNull TriggerVariable variable, @NotNull PlayerSelector player,
                                      @NotNull JsonTriggerFieldWriter fields) throws IOException {
        fields.setVariable("variable", variable);

        if (variable.getScope() == TriggerVariableScope.PLAYER) {
            fields.setPlayer("player", player);
        }
    }

    private static boolean writeOutcome(@NotNull TriggerAction action, @NotNull PlayerOutcome outcome,
                                        @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof OutcomeAction outcomeAction) || outcomeAction.getOutcome() != outcome) {
            return false;
        }

        fields.setPlayer("player", outcomeAction.getPlayer());

        return true;
    }

    private static boolean writeDisplayMessage(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof DisplayTextAction display)) {
            return false;
        }

        fields.setPlayer("player", display.getPlayer());
        fields.setText("text", display.getText());

        return true;
    }

    private static boolean writeSetTimer(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) {
        if (!(action instanceof SetTimerAction timer)) {
            return false;
        }

        fields.setInt("timer", timer.getTimer());
        fields.setOperation("operation", timer.getOperation());
        fields.setInt("amount", timer.getTime());

        return true;
    }

    private static boolean writePauseTimer(@NotNull TriggerAction action, boolean paused, @NotNull JsonTriggerFieldWriter fields) {
        if (!(action instanceof PauseTimerAction timer) || timer.isPaused() != paused) {
            return false;
        }

        fields.setInt("timer", timer.getTimer());

        return true;
    }

    private static boolean writeSetResource(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof SetResourceAction resource)) {
            return false;
        }

        fields.setPlayer("player", resource.getPlayer());
        fields.setType("resourceKind", resource.getResourceKind());
        fields.setOperation("operation", resource.getOperation());
        fields.setInt("amount", resource.getAmount());

        return true;
    }

    private static boolean writeSetVariable(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof SetVariableAction variable)) {
            return false;
        }

        writeVariable(variable.getVariable(), variable.getPlayer(), fields);
        fields.setOperation("operation", variable.getOperation());
        fields.setInt("amount", variable.getAmount());

        return true;
    }

    private static boolean writeWait(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) {
        if (!(action instanceof WaitAction wait)) {
            return false;
        }

        fields.setInt("amount", wait.getTime());

        return true;
    }

    private static boolean writeCreateUnits(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof CreateUnitsAction create)) {
            return false;
        }

        fields.setPlayer("player", create.getPlayer());
        fields.setType("unitType", create.getUnitType());
        fields.setRegion("location", create.getRegion());
        fields.setInt("amount", create.getCount());

        return true;
    }

    private static boolean writeRemoveUnits(@NotNull TriggerAction action, @NotNull RemovalCause cause,
                                            @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof RemoveUnitsAction remove) || remove.getCause() != cause) {
            return false;
        }

        fields.setUnitFilter(remove.getUnits());
        fields.setInt("amount", remove.getLimit());

        return true;
    }

    private static boolean writeGiveUnits(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof GiveUnitsAction give)) {
            return false;
        }

        fields.setUnitFilter(give.getUnits());
        fields.setPlayer("targetPlayer", give.getTargetPlayer());
        fields.setInt("amount", give.getLimit());

        return true;
    }

    private static boolean writeOrderUnits(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof OrderUnitsAction order)) {
            return false;
        }

        fields.setUnitFilter(order.getUnits());
        fields.setType("order", order.getOrderType());
        fields.setRegion("destination", order.findDestination());
        fields.setInt("amount", order.getLimit());

        return true;
    }

    private static boolean writeMoveLocation(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof MoveRegionAction move)) {
            return false;
        }

        fields.setRegion("destination", move.getRegion());
        fields.setUnitFilter(move.getUnits());

        return true;
    }

    private static boolean writeSetRelation(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException {
        if (!(action instanceof SetRelationAction relation)) {
            return false;
        }

        fields.setPlayer("player", relation.getPlayer());
        fields.setPlayer("otherPlayer", relation.getOtherPlayer());
        fields.setText("relation", relation.getRelation().name().toLowerCase(Locale.ROOT));

        return true;
    }

    private static boolean writeTeam(@NotNull PlayerSelector player, @NotNull JsonTriggerFieldWriter fields) {
        if (!(player instanceof TeamPlayerSelector selector)) {
            return false;
        }

        fields.setInt("team", selector.getTeam().getNumber());

        return true;
    }


    private final @NotNull Map<@NotNull String, @NotNull JsonConditionReader> conditionReaders;
    private final @NotNull Map<@NotNull String, @NotNull JsonConditionWriter> conditionWriters;

    private final @NotNull Map<@NotNull String, @NotNull JsonActionReader> actionReaders;
    private final @NotNull Map<@NotNull String, @NotNull JsonActionWriter> actionWriters;

    private final @NotNull Map<@NotNull String, @NotNull JsonPlayerSelectorReader> playerSelectorReaders;
    private final @NotNull Map<@NotNull String, @NotNull JsonPlayerSelectorWriter> playerSelectorWriters;

    private JsonTriggerTypes(@NotNull Builder builder) {
        this.conditionReaders = Collections.unmodifiableMap(new LinkedHashMap<>(builder.conditionReaders));
        this.conditionWriters = Collections.unmodifiableMap(new LinkedHashMap<>(builder.conditionWriters));

        this.actionReaders = Collections.unmodifiableMap(new LinkedHashMap<>(builder.actionReaders));
        this.actionWriters = Collections.unmodifiableMap(new LinkedHashMap<>(builder.actionWriters));

        this.playerSelectorReaders = Collections.unmodifiableMap(new LinkedHashMap<>(builder.playerSelectorReaders));
        this.playerSelectorWriters = Collections.unmodifiableMap(new LinkedHashMap<>(builder.playerSelectorWriters));
    }

    /**
     * @return the names of the condition types in registration order, unmodifiable
     */
    public @NotNull Set<@NotNull String> getConditionNames() {
        return this.conditionReaders.keySet();
    }

    /**
     * @return the names of the action types in registration order, unmodifiable
     */
    public @NotNull Set<@NotNull String> getActionNames() {
        return this.actionReaders.keySet();
    }

    /**
     * @return the names of the player selector types in registration order, unmodifiable
     */
    public @NotNull Set<@NotNull String> getPlayerSelectorNames() {
        return this.playerSelectorReaders.keySet();
    }


    /**
     * Finds the reader of a condition type.
     *
     * @param name the type name
     * @return the reader, or {@code null} if no condition type has the name
     */
    public @Nullable JsonConditionReader findCondition(@NotNull String name) {
        return this.conditionReaders.get(name);
    }

    /**
     * Finds the writer of a condition type.
     *
     * @param name the type name
     * @return the writer, or {@code null} if no condition type has the name
     */
    public @Nullable JsonConditionWriter findConditionWriter(@NotNull String name) {
        return this.conditionWriters.get(name);
    }

    /**
     * Finds the reader of an action type.
     *
     * @param name the type name
     * @return the reader, or {@code null} if no action type has the name
     */
    public @Nullable JsonActionReader findAction(@NotNull String name) {
        return this.actionReaders.get(name);
    }

    /**
     * Finds the writer of an action type.
     *
     * @param name the type name
     * @return the writer, or {@code null} if no action type has the name
     */
    public @Nullable JsonActionWriter findActionWriter(@NotNull String name) {
        return this.actionWriters.get(name);
    }

    /**
     * Finds the reader of a player selector type.
     *
     * @param name the type name
     * @return the reader, or {@code null} if no player selector type has the name
     */
    public @Nullable JsonPlayerSelectorReader findPlayerSelector(@NotNull String name) {
        return this.playerSelectorReaders.get(name);
    }

    /**
     * Finds the writer of a player selector type.
     *
     * @param name the type name
     * @return the writer, or {@code null} if no player selector type has the name
     */
    public @Nullable JsonPlayerSelectorWriter findPlayerSelectorWriter(@NotNull String name) {
        return this.playerSelectorWriters.get(name);
    }
}
