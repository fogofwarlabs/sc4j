package org.fogofwarlabs.sc4j.engine.rules;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.command.SurrenderCommandType;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the command stream of a game of {@link StandardRuleset}: the engine command types at fixed ids ({@link #ORDER_ID} up to
 * {@link #CANCEL_TRANSFORMATION_ID}) and a mod's own command types from {@link #FIRST_MOD_ID}, frozen in one {@link CommandRegistry}. Every
 * engine command acts through the game's player actions, which refuse what the game has no system for. Replays and network turns carry the ids.
 */
public final class StandardCommands {
    /**
     * The id of the order command ({@link IssueOrderCommandType}).
     */
    public static final int ORDER_ID = 0;
    /**
     * The id of the training command ({@link TrainUnitCommandType}).
     */
    public static final int TRAIN_ID = 1;
    /**
     * The id of the construction command ({@link ConstructBuildingCommandType}).
     */
    public static final int CONSTRUCT_ID = 2;
    /**
     * The id of the cancel command of a queue entry or a construction ({@link CancelProductionCommandType}).
     */
    public static final int CANCEL_ID = 3;
    /**
     * The id of the rally point command ({@link SetRallyPointCommandType}).
     */
    public static final int RALLY_ID = 4;
    /**
     * The id of the tech research command ({@link ResearchTechCommandType}).
     */
    public static final int RESEARCH_TECH_ID = 5;
    /**
     * The id of the upgrade research command ({@link ResearchUpgradeCommandType}).
     */
    public static final int RESEARCH_UPGRADE_ID = 6;
    /**
     * The id of the research cancel command ({@link CancelResearchCommandType}).
     */
    public static final int CANCEL_RESEARCH_ID = 7;
    /**
     * The id of the surrender command ({@link SurrenderCommandType}).
     */
    public static final int SURRENDER_ID = 8;
    /**
     * The id of the transformation command ({@link TransformUnitCommandType}).
     */
    public static final int TRANSFORM_ID = 9;
    /**
     * The id of the transformation cancel command ({@link CancelTransformationCommandType}).
     */
    public static final int CANCEL_TRANSFORMATION_ID = 10;

    /**
     * The first id of a mod's own command types; the ids below without a command type are reserved for the engine.
     */
    public static final int FIRST_MOD_ID = 32;

    /**
     * Builds {@link StandardCommands} instances.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull CommandType<?>> modCommands;

        /**
         * Creates a {@link Builder} instance with the engine command types only.
         */
        public Builder() {
            this.modCommands = new ArrayList<>();
        }

        /**
         * Adds a command type of the mod, with an id of {@link #FIRST_MOD_ID} or more.
         *
         * @param type the command type
         * @return this instance for chaining
         * @throws IllegalArgumentException if the id is below {@link #FIRST_MOD_ID}
         */
        public @NotNull Builder addCommand(@NotNull CommandType<?> type) {
            if (type.getId() < FIRST_MOD_ID) {
                throw Exceptions.newIllegalArgumentException("The command id {0} is an engine command id; a mod's ids start at {1}.",
                                                             type.getId(), FIRST_MOD_ID);
            }

            this.modCommands.add(type);

            return this;
        }

        /**
         * Builds a {@link StandardCommands} instance with a frozen registry of these command types.
         *
         * @return the built {@link StandardCommands} instance
         * @throws IllegalArgumentException if two command types of the mod have the same id
         */
        public @NotNull StandardCommands build() {
            return new StandardCommands(this);
        }
    }

    private final @NotNull IssueOrderCommandType orderCommand;
    private final @NotNull TrainUnitCommandType trainCommand;
    private final @NotNull ConstructBuildingCommandType constructCommand;
    private final @NotNull CancelProductionCommandType cancelCommand;
    private final @NotNull SetRallyPointCommandType rallyCommand;
    private final @NotNull ResearchTechCommandType researchTechCommand;
    private final @NotNull ResearchUpgradeCommandType researchUpgradeCommand;
    private final @NotNull CancelResearchCommandType cancelResearchCommand;
    private final @NotNull SurrenderCommandType surrenderCommand;
    private final @NotNull TransformUnitCommandType transformCommand;
    private final @NotNull CancelTransformationCommandType cancelTransformationCommand;

    private final @NotNull CommandRegistry<CommandType<?>> registry;

    private StandardCommands(@NotNull Builder builder) {
        int idCount = FIRST_MOD_ID;

        for (CommandType<?> type : builder.modCommands) {
            idCount = Math.max(idCount, type.getId() + 1);
        }

        this.orderCommand                = new IssueOrderCommandType(ORDER_ID);
        this.trainCommand                = new TrainUnitCommandType(TRAIN_ID);
        this.constructCommand            = new ConstructBuildingCommandType(CONSTRUCT_ID);
        this.cancelCommand               = new CancelProductionCommandType(CANCEL_ID);
        this.rallyCommand                = new SetRallyPointCommandType(RALLY_ID);
        this.researchTechCommand         = new ResearchTechCommandType(RESEARCH_TECH_ID);
        this.researchUpgradeCommand      = new ResearchUpgradeCommandType(RESEARCH_UPGRADE_ID);
        this.cancelResearchCommand       = new CancelResearchCommandType(CANCEL_RESEARCH_ID);
        this.surrenderCommand            = new SurrenderCommandType(SURRENDER_ID);
        this.transformCommand            = new TransformUnitCommandType(TRANSFORM_ID);
        this.cancelTransformationCommand = new CancelTransformationCommandType(CANCEL_TRANSFORMATION_ID);

        this.registry = new CommandRegistry<>(idCount);

        for (CommandType<?> type : List.of(this.orderCommand, this.trainCommand, this.constructCommand, this.cancelCommand, this.rallyCommand,
                                           this.researchTechCommand, this.researchUpgradeCommand, this.cancelResearchCommand,
                                           this.surrenderCommand, this.transformCommand, this.cancelTransformationCommand)) {
            this.registry.register(type);
        }

        for (CommandType<?> type : builder.modCommands) {
            this.registry.register(type);
        }

        this.registry.freeze();
    }

    /**
     * @return the order command type
     */
    public @NotNull IssueOrderCommandType getOrderCommand() {
        return this.orderCommand;
    }

    /**
     * @return the training command type
     */
    public @NotNull TrainUnitCommandType getTrainCommand() {
        return this.trainCommand;
    }

    /**
     * @return the construction command type
     */
    public @NotNull ConstructBuildingCommandType getConstructCommand() {
        return this.constructCommand;
    }

    /**
     * @return the cancel command type of a queue entry or a construction
     */
    public @NotNull CancelProductionCommandType getCancelCommand() {
        return this.cancelCommand;
    }

    /**
     * @return the rally point command type
     */
    public @NotNull SetRallyPointCommandType getRallyCommand() {
        return this.rallyCommand;
    }

    /**
     * @return the tech research command type
     */
    public @NotNull ResearchTechCommandType getResearchTechCommand() {
        return this.researchTechCommand;
    }

    /**
     * @return the upgrade research command type
     */
    public @NotNull ResearchUpgradeCommandType getResearchUpgradeCommand() {
        return this.researchUpgradeCommand;
    }

    /**
     * @return the research cancel command type
     */
    public @NotNull CancelResearchCommandType getCancelResearchCommand() {
        return this.cancelResearchCommand;
    }

    /**
     * @return the surrender command type
     */
    public @NotNull SurrenderCommandType getSurrenderCommand() {
        return this.surrenderCommand;
    }

    /**
     * @return the transformation command type
     */
    public @NotNull TransformUnitCommandType getTransformCommand() {
        return this.transformCommand;
    }

    /**
     * @return the transformation cancel command type
     */
    public @NotNull CancelTransformationCommandType getCancelTransformationCommand() {
        return this.cancelTransformationCommand;
    }

    /**
     * @return the frozen registry of every command type by id
     */
    public @NotNull CommandRegistry<CommandType<?>> getRegistry() {
        return this.registry;
    }
}
