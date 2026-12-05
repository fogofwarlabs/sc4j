package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Describes one trigger, as a map or a mod defines it: the players it runs for, its conditions and actions ({@link TriggerRecords}, objects with
 * their own fields) and whether it repeats (runs again each time its conditions hold) or runs once per player. A trigger with a fixed list of
 * conditions and actions is immutable and shared by every game of its map; a trigger on records the game changes ({@link Builder#setRecords}) belongs
 * to the game whose records it reads. The trigger system keeps the execution state of each player's run in a {@link RunningTrigger}.
 * {@snippet :
 * Trigger trigger = new Trigger.Builder().forAllPlayers()
 *                                         .addCondition(new ElapsedTimeCondition(Comparison.AT_LEAST, 600))
 *                                         .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "Reinforcements arrive."))
 *                                         .build();
 *}
 */
public final class Trigger {
    /**
     * Builds {@link Trigger} instances.
     */
    public static final class Builder {
        private boolean allPlayers;
        private final @NotNull List<@NotNull Integer> playerSlots;

        private final @NotNull List<@NotNull TriggerCondition> conditions;
        private final @NotNull List<@NotNull TriggerAction> actions;
        private @Nullable TriggerRecords records;

        private boolean repeating;

        /**
         * Creates a {@link Builder} instance of a trigger that runs once, for no player yet.
         */
        public Builder() {
            this.allPlayers  = false;
            this.playerSlots = new ArrayList<>();

            this.conditions = new ArrayList<>();
            this.actions    = new ArrayList<>();
            this.records    = null;

            this.repeating = false;
        }

        /**
         * Makes the trigger run for every player slot of the setup that is not {@link ControllerKind#NEUTRAL}.
         *
         * @return this instance for chaining
         */
        public @NotNull Builder forAllPlayers() {
            this.allPlayers = true;

            return this;
        }

        /**
         * Makes the trigger run for the player of a slot.
         *
         * @param slotIndex the player slot index, at least {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the slot index is negative
         */
        public @NotNull Builder addPlayer(int slotIndex) {
            if (slotIndex < 0) {
                throw Exceptions.newIllegalArgumentException("Invalid player slot of a trigger: {0}", slotIndex);
            }

            this.playerSlots.add(slotIndex);

            return this;
        }

        /**
         * Appends a condition; every condition must hold for the actions to run.
         *
         * @param condition the condition
         * @return this instance for chaining
         */
        public @NotNull Builder addCondition(@NotNull TriggerCondition condition) {
            this.conditions.add(condition);

            return this;
        }

        /**
         * Appends an action.
         *
         * @param action the action
         * @return this instance for chaining
         */
        public @NotNull Builder addAction(@NotNull TriggerAction action) {
            this.actions.add(action);

            return this;
        }

        /**
         * Sets the records the trigger system reads the conditions and actions from on every run, in place of a fixed list: records the game
         * changes while it runs.
         *
         * @param records the records of one game
         * @return this instance for chaining
         */
        public @NotNull Builder setRecords(@NotNull TriggerRecords records) {
            this.records = records;

            return this;
        }

        /**
         * Sets whether the trigger runs again each time its conditions hold.
         *
         * @param repeating {@code true} to run it again, {@code false} to run it once per player
         * @return this instance for chaining
         */
        public @NotNull Builder setRepeating(boolean repeating) {
            this.repeating = repeating;

            return this;
        }

        /**
         * Builds a {@link Trigger} instance.
         *
         * @return the built {@link Trigger} instance
         * @throws IllegalStateException if the builder has records and conditions or actions
         */
        public @NotNull Trigger build() {
            if (this.records != null && (!this.conditions.isEmpty() || !this.actions.isEmpty())) {
                throw Exceptions.newIllegalStateException("A trigger has either records or conditions and actions.");
            }

            return new Trigger(this);
        }
    }

    /**
     * Holds a fixed list of conditions and actions.
     */
    private static final class ListRecords implements TriggerRecords {
        private final @NotNull List<@NotNull TriggerCondition> conditions;
        private final @NotNull List<@NotNull TriggerAction> actions;

        private ListRecords(@NotNull List<@NotNull TriggerCondition> conditions, @NotNull List<@NotNull TriggerAction> actions) {
            this.conditions = List.copyOf(conditions);
            this.actions    = List.copyOf(actions);
        }

        /**
         * @return the number of conditions
         */
        @Override
        public int getConditionCount() {
            return this.conditions.size();
        }

        /**
         * Returns a condition.
         *
         * @param index the condition index, {@code 0} up to the count minus one
         * @return the condition
         * @throws IndexOutOfBoundsException if the index is out of range
         */
        @Override
        public @NotNull TriggerCondition getCondition(int index) {
            return this.conditions.get(index);
        }

        /**
         * @return the number of actions
         */
        @Override
        public int getActionCount() {
            return this.actions.size();
        }

        /**
         * Returns an action.
         *
         * @param index the action index, {@code 0} up to the count minus one
         * @return the action
         * @throws IndexOutOfBoundsException if the index is out of range
         */
        @Override
        public @NotNull TriggerAction getAction(int index) {
            return this.actions.get(index);
        }
    }

    private final boolean allPlayers;
    private final @NotNull List<@NotNull Integer> playerSlots;

    private final @NotNull TriggerRecords records;

    private final boolean repeating;

    private Trigger(@NotNull Builder builder) {
        TriggerRecords builderRecords = builder.records;

        this.allPlayers  = builder.allPlayers;
        this.playerSlots = List.copyOf(builder.playerSlots);

        this.records = builderRecords != null ? builderRecords : new ListRecords(builder.conditions, builder.actions);

        this.repeating = builder.repeating;
    }

    /**
     * @return {@code true} if the trigger runs for every player slot that is not neutral, {@code false} if only for its listed slots
     */
    public boolean isForAllPlayers() {
        return this.allPlayers;
    }

    /**
     * @return the listed player slot indices in definition order, unmodifiable
     */
    public @NotNull List<@NotNull Integer> getPlayerSlots() {
        return this.playerSlots;
    }

    /**
     * @return the conditions and actions, as the trigger system reads them on every run
     */
    public @NotNull TriggerRecords getRecords() {
        return this.records;
    }

    /**
     * @return {@code true} if the trigger runs again each time its conditions hold, {@code false} if once per player
     */
    public boolean isRepeating() {
        return this.repeating;
    }
}
