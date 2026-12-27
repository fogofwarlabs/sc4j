package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.cargo.CargoSystem;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.hud.OrderButton;
import org.fogofwarlabs.sc4j.engine.client.hud.OrderTexts;
import org.fogofwarlabs.sc4j.engine.client.hud.StandardCommandCardSource;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Creates the engine default command card of a game with the standard orders and commands ({@link StandardOrders}, {@link StandardCommands}):
 * the order buttons move ({@code M}), stop ({@code S}), attack ({@code A}, an attack-move on a point), patrol ({@code P}), hold position
 * ({@code H}) for units that are not buildings, gather ({@code G}) for workers, and in a game with a cargo system load ({@code L}) and unload
 * ({@code U}) for units that carry units; what the requirements let the selection train, build or research; rally ({@code R}) for producers
 * and cancel; the right press of {@link StandardSmartAction}; and the texts of the standard orders in the selection panel. A game whose content
 * lacks a standard order type or whose command stream lacks the order or cancel command has no default command card.
 */
public final class CommandCardUtils {
    /**
     * Creates the hotkeys of the default command card: the rally key {@code R} and no content hotkeys.
     *
     * @return the created {@link CommandHotkeys} instance
     */
    public static @NotNull CommandHotkeys createHotkeys() {
        CommandHotkeys hotkeys = new CommandHotkeys();

        hotkeys.setRallyHotkey(Hotkey.of(Key.R));

        return hotkeys;
    }

    /**
     * Creates the order buttons of the standard orders.
     *
     * @param orders the standard order types
     * @param texts  the engine texts of the run's locale
     * @return the order buttons in card order
     */
    public static @NotNull List<@NotNull OrderButton> createOrderButtons(@NotNull StandardOrders orders, @NotNull AppTexts texts) {
        return List.of(new OrderButton(orders.getMove(), null, texts.get(AppText.ORDER_MOVE), Hotkey.of(Key.M), true, null, UnitTag.STRUCTURE),
                       new OrderButton(orders.getStop(), null, texts.get(AppText.ORDER_STOP), Hotkey.of(Key.S), false, null, UnitTag.STRUCTURE),
                       new OrderButton(orders.getAttack(), orders.getAttackMove(), texts.get(AppText.ORDER_ATTACK), Hotkey.of(Key.A), true, null,
                                       UnitTag.STRUCTURE),
                       new OrderButton(orders.getPatrol(), null, texts.get(AppText.ORDER_PATROL), Hotkey.of(Key.P), true, null, UnitTag.STRUCTURE),
                       new OrderButton(orders.getHoldPosition(), null, texts.get(AppText.ORDER_HOLD), Hotkey.of(Key.H), false, null,
                                       UnitTag.STRUCTURE),
                       new OrderButton(orders.getGather(), null, texts.get(AppText.ORDER_GATHER), Hotkey.of(Key.G), true, UnitTag.WORKER, null));
    }

    /**
     * Creates the order buttons of the standard orders for a game: those of {@link #createOrderButtons(StandardOrders, AppTexts)}, then in a game
     * with a cargo system load and unload for units that carry units ({@link CargoSystem#getCapacity}).
     *
     * @param game   the game
     * @param orders the standard order types
     * @param texts  the engine texts of the run's locale
     * @return the order buttons in card order
     */
    public static @NotNull List<@NotNull OrderButton> createOrderButtons(@NotNull Game game, @NotNull StandardOrders orders,
                                                                         @NotNull AppTexts texts) {
        List<OrderButton> buttons = new ArrayList<>(createOrderButtons(orders, texts));
        CargoSystem cargo = game.findSystem(CargoSystem.KEY);

        if (cargo != null) {
            UnitFilter containers = unit -> cargo.getCapacity(unit) > 0;

            buttons.add(new OrderButton(orders.getLoad(), null, texts.get(AppText.ORDER_LOAD), Hotkey.of(Key.L), true, null, null, containers));
            buttons.add(new OrderButton(orders.getUnload(), null, texts.get(AppText.ORDER_UNLOAD), Hotkey.of(Key.U), true, null, null, containers));
        }

        return List.copyOf(buttons);
    }

    /**
     * Creates the texts the selection panel shows for the standard orders; the idle, guard and stop orders show none.
     *
     * @param orders the standard order types
     * @param texts  the engine texts of the run's locale
     * @return the created {@link OrderTexts} instance
     */
    public static @NotNull OrderTexts createOrderTexts(@NotNull StandardOrders orders, @NotNull AppTexts texts) {
        OrderTexts orderTexts = new OrderTexts();

        orderTexts.setText(orders.getMove(), texts.get(AppText.ORDER_MOVING), false);
        orderTexts.setText(orders.getAttack(), texts.get(AppText.ORDER_ATTACKING), true);
        orderTexts.setText(orders.getAttackMove(), texts.get(AppText.ORDER_ADVANCING), false);
        orderTexts.setText(orders.getPatrol(), texts.get(AppText.ORDER_PATROLLING), false);
        orderTexts.setText(orders.getHoldPosition(), texts.get(AppText.ORDER_HOLDING), false);
        orderTexts.setText(orders.getGather(), texts.get(AppText.ORDER_GATHERING), true);
        orderTexts.setText(orders.getReturnResources(), texts.get(AppText.ORDER_RETURNING), false);
        orderTexts.setText(orders.getBuild(), texts.get(AppText.ORDER_BUILDING), false);
        orderTexts.setText(orders.getLoad(), texts.get(AppText.ORDER_LOADING), true);
        orderTexts.setText(orders.getUnload(), texts.get(AppText.ORDER_UNLOADING), false);

        return orderTexts;
    }

    /**
     * Creates the default command card of a game.
     *
     * @param game     the game
     * @param commands the command types of the game's command stream by id
     * @param names    the shown names of the content
     * @param locale   the run's locale
     * @param hotkeys  the hotkeys of the content, rally and cancel buttons, for example {@link #createHotkeys()} with the game's keys
     * @return the created {@link CommandCardSetup} instance, or {@code null} if the game has no standard orders or its command stream no order or cancel command
     */
    public static @Nullable CommandCardSetup create(@NotNull Game game, @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                    @NotNull ContentNames names, @NotNull Locale locale, @NotNull CommandHotkeys hotkeys) {
        StandardOrders orders = StandardOrders.find(game.getContentDefinition());

        if (orders == null ||
            !(commands.find(StandardCommands.ORDER_ID) instanceof IssueOrderCommandType order) ||
            !(commands.find(StandardCommands.CANCEL_ID) instanceof CancelProductionCommandType cancel)) {
            return null;
        }

        AppTexts texts = new AppTexts(locale);
        StandardCommandCardSource source = new StandardCommandCardSource.Builder(game, order, cancel, names)
                .setProduction(find(commands, StandardCommands.TRAIN_ID, TrainUnitCommandType.class),
                               find(commands, StandardCommands.CONSTRUCT_ID, ConstructBuildingCommandType.class))
                .setResearch(find(commands, StandardCommands.RESEARCH_TECH_ID, ResearchTechCommandType.class),
                             find(commands, StandardCommands.RESEARCH_UPGRADE_ID, ResearchUpgradeCommandType.class),
                             find(commands, StandardCommands.CANCEL_RESEARCH_ID, CancelResearchCommandType.class))
                .setRallying(find(commands, StandardCommands.RALLY_ID, SetRallyPointCommandType.class))
                .setOrderButtons(createOrderButtons(game, orders, texts))
                .setHotkeys(hotkeys)
                .setLocale(locale)
                .build();

        return new CommandCardSetup(source,
                                    new StandardSmartAction(game, orders, order, source.getRallyAction()), source.getCancelAction(),
                                    createOrderTexts(orders, texts));
    }

    private static <T extends CommandType<?>> @Nullable T find(@NotNull CommandRegistry<? extends CommandType<?>> commands, int id,
                                                               @NotNull Class<T> type) {
        CommandType<?> found = commands.find(id);

        return type.isInstance(found) ? type.cast(found) : null;
    }

    private CommandCardUtils() {
    }
}
