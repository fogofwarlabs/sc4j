package org.fogofwarlabs.sc4j.example.order;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the order types of the example, the engine default order types its pack content declares ({@link StandardOrders}), and its command
 * stream: the engine default commands ({@link StandardCommands}), the example's own tick rate command ({@link SetTickRateCommandType}, at
 * {@value #TICK_RATE_COMMAND_ID}) and its pause command ({@link PauseProductionCommandType}, at {@value #PAUSE_COMMAND_ID}). The engine default
 * ruleset gives the order types their behaviors.
 */
public final class ExampleOrders {
    /**
     * The id of the tick rate command in the example's command stream.
     */
    public static final int TICK_RATE_COMMAND_ID = StandardCommands.FIRST_MOD_ID;
    /**
     * The id of the pause command in the example's command stream.
     */
    public static final int PAUSE_COMMAND_ID = TICK_RATE_COMMAND_ID + 1;

    private final @NotNull StandardOrders orders;

    private final @NotNull SetTickRateCommandType tickRateCommand;
    private final @NotNull PauseProductionCommandType pauseCommand;
    private final @NotNull StandardCommands commands;

    /**
     * Creates an {@link ExampleOrders} instance with the order types of the example's pack content, the engine default commands, the tick
     * rate command and the pause command.
     *
     * @param schema    the content with the pack's types registered
     * @param namespace the namespace of the example's pack
     * @throws IllegalArgumentException if the pack content lacks an engine default order type
     */
    public ExampleOrders(@NotNull ContentSchema schema, @NotNull String namespace) {
        this.orders = StandardOrders.find(schema, namespace);

        this.tickRateCommand = new SetTickRateCommandType(TICK_RATE_COMMAND_ID);
        this.pauseCommand    = new PauseProductionCommandType(PAUSE_COMMAND_ID);
        this.commands        = new StandardCommands.Builder().addCommand(this.tickRateCommand).addCommand(this.pauseCommand).build();
    }

    /**
     * @return the engine default order types of the pack content
     */
    public @NotNull StandardOrders getStandardOrders() {
        return this.orders;
    }

    /**
     * @return the engine default commands of the example's command stream
     */
    public @NotNull StandardCommands getStandardCommands() {
        return this.commands;
    }

    /**
     * @return the tick rate command type of the example's command stream
     */
    public @NotNull SetTickRateCommandType getTickRateCommand() {
        return this.tickRateCommand;
    }

    /**
     * @return the pause command type of the example's command stream
     */
    public @NotNull PauseProductionCommandType getPauseCommand() {
        return this.pauseCommand;
    }

    /**
     * @return the frozen command types of the example's command stream by id
     */
    public @NotNull CommandRegistry<CommandType<?>> getCommands() {
        return this.commands.getRegistry();
    }
}
