package org.fogofwarlabs.sc4j.demo.order;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.production.CancelProductionCommandType;
import org.fogofwarlabs.sc4j.engine.production.ConstructBuildingCommandType;
import org.fogofwarlabs.sc4j.engine.production.SetRallyPointCommandType;
import org.fogofwarlabs.sc4j.engine.production.TrainUnitCommandType;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds the order types of the demo, the engine default order types its pack content declares ({@link StandardOrders}), and its command
 * stream: the engine default commands ({@link StandardCommands}) and the tick rate command ({@link SetTickRateCommandType}, at
 * {@value #TICK_RATE_COMMAND_ID}). The engine default ruleset gives the order types their behaviors; the client gives orders and sends
 * commands through the getters.
 */
public final class DemoOrders {
    /**
     * The id of the tick rate command in the demo's command stream.
     */
    public static final int TICK_RATE_COMMAND_ID = StandardCommands.FIRST_MOD_ID;

    private final @NotNull StandardOrders orders;

    private final @NotNull SetTickRateCommandType tickRateCommand;
    private final @NotNull StandardCommands commands;

    /**
     * Creates a {@link DemoOrders} instance with the order types of the demo's pack content, the engine default commands and the tick rate
     * command.
     *
     * @param schema    the content with the pack's types registered
     * @param namespace the namespace of the demo's pack
     * @throws IllegalArgumentException if the pack content lacks an engine default order type
     */
    public DemoOrders(@NotNull ContentSchema schema, @NotNull String namespace) {
        this.orders = StandardOrders.find(schema, namespace);

        this.tickRateCommand = new SetTickRateCommandType(TICK_RATE_COMMAND_ID);
        this.commands        = new StandardCommands.Builder().addCommand(this.tickRateCommand).build();
    }

    /**
     * @return the engine default order types of the pack content
     */
    public @NotNull StandardOrders getStandardOrders() {
        return this.orders;
    }

    /**
     * @return the engine default commands of the demo's command stream
     */
    public @NotNull StandardCommands getStandardCommands() {
        return this.commands;
    }

    /**
     * @return the order types in the order of the pack content
     */
    public @NotNull List<@NotNull OrderType> getOrderTypes() {
        return this.orders.getTypes();
    }

    /**
     * @return the move order type, also the order of rally points
     */
    public @NotNull OrderType getMove() {
        return this.orders.getMove();
    }

    /**
     * @return the stop order type
     */
    public @NotNull OrderType getStop() {
        return this.orders.getStop();
    }

    /**
     * @return the attack order type, the order of a unit that attacks one target
     */
    public @NotNull OrderType getAttack() {
        return this.orders.getAttack();
    }

    /**
     * @return the patrol order type
     */
    public @NotNull OrderType getPatrol() {
        return this.orders.getPatrol();
    }

    /**
     * @return the hold position order type
     */
    public @NotNull OrderType getHoldPosition() {
        return this.orders.getHoldPosition();
    }

    /**
     * @return the attack-move order type, the order of the computer players' attack waves
     */
    public @NotNull OrderType getAttackMove() {
        return this.orders.getAttackMove();
    }

    /**
     * @return the gather order type
     */
    public @NotNull OrderType getGather() {
        return this.orders.getGather();
    }

    /**
     * @return the return resources order type, the order of a worker that carries its load to a drop-off
     */
    public @NotNull OrderType getReturnResources() {
        return this.orders.getReturnResources();
    }

    /**
     * @return the build order type
     */
    public @NotNull OrderType getBuild() {
        return this.orders.getBuild();
    }

    /**
     * @return the order command type of the demo's command stream
     */
    public @NotNull IssueOrderCommandType getOrderCommand() {
        return this.commands.getOrderCommand();
    }

    /**
     * @return the training command type of the demo's command stream
     */
    public @NotNull TrainUnitCommandType getTrainCommand() {
        return this.commands.getTrainCommand();
    }

    /**
     * @return the construction command type of the demo's command stream
     */
    public @NotNull ConstructBuildingCommandType getConstructCommand() {
        return this.commands.getConstructCommand();
    }

    /**
     * @return the rally command type of the demo's command stream
     */
    public @NotNull SetRallyPointCommandType getRallyCommand() {
        return this.commands.getRallyCommand();
    }

    /**
     * @return the cancel command type of the demo's command stream
     */
    public @NotNull CancelProductionCommandType getCancelCommand() {
        return this.commands.getCancelCommand();
    }

    /**
     * @return the tick rate command type of the demo's command stream
     */
    public @NotNull SetTickRateCommandType getTickRateCommand() {
        return this.tickRateCommand;
    }

    /**
     * @return the frozen command types of the demo's command stream by id
     */
    public @NotNull CommandRegistry<CommandType<?>> getCommands() {
        return this.commands.getRegistry();
    }
}
