package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.log.Logger;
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
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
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
 * and cancel; the right press of {@link StandardSmartAction}; and the texts of the standard orders in the selection panel. A standard order the
 * content does not declare and a standard command the game's command stream does not have leave out their buttons. A game whose content has no
 * {@code move} order type or whose command stream has no order command has no default command card.
 */
public final class CommandCardUtils {
    private static final @NotNull Logger LOGGER = Logger.of(CommandCardUtils.class);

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
     * Creates the order buttons of the standard orders the content declares. Without the attack order the attack button gives the attack-move.
     *
     * @param orders the standard order types
     * @param texts  the engine texts of the run's locale
     * @return the order buttons in card order
     */
    public static @NotNull List<@NotNull OrderButton> createOrderButtons(@NotNull StandardOrders orders, @NotNull AppTexts texts) {
        List<OrderButton> buttons = new ArrayList<>();
        OrderType attack = orders.findType(StandardOrder.ATTACK);
        OrderType attackMove = orders.findType(StandardOrder.ATTACK_MOVE);

        addButton(buttons, orders.getType(StandardOrder.MOVE), null, texts.get(AppText.ORDER_MOVE), Key.M, true, null, UnitTag.STRUCTURE);
        addButton(buttons, orders.findType(StandardOrder.STOP), null, texts.get(AppText.ORDER_STOP), Key.S, false, null, UnitTag.STRUCTURE);
        addButton(buttons, attack != null ? attack : attackMove, attackMove, texts.get(AppText.ORDER_ATTACK), Key.A, true, null, UnitTag.STRUCTURE);
        addButton(buttons, orders.findType(StandardOrder.PATROL), null, texts.get(AppText.ORDER_PATROL), Key.P, true, null, UnitTag.STRUCTURE);
        addButton(buttons, orders.findType(StandardOrder.HOLD_POSITION), null, texts.get(AppText.ORDER_HOLD), Key.H, false, null, UnitTag.STRUCTURE);
        addButton(buttons, orders.findType(StandardOrder.GATHER), null, texts.get(AppText.ORDER_GATHER), Key.G, true, UnitTag.WORKER, null);

        return List.copyOf(buttons);
    }

    /**
     * Creates the order buttons of the standard orders for a game: those of {@link #createOrderButtons(StandardOrders, AppTexts)}, then in a game
     * with a cargo system load and unload, where the content declares them, for units that carry units ({@link CargoSystem#getCapacity}).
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
            OrderType load = orders.findType(StandardOrder.LOAD);
            OrderType unload = orders.findType(StandardOrder.UNLOAD);
            UnitFilter containers = unit -> cargo.getCapacity(unit) > 0;

            if (load != null) {
                buttons.add(new OrderButton(load, null, texts.get(AppText.ORDER_LOAD), Hotkey.of(Key.L), true, null, null, containers));
            }

            if (unload != null) {
                buttons.add(new OrderButton(unload, null, texts.get(AppText.ORDER_UNLOAD), Hotkey.of(Key.U), true, null, null, containers));
            }
        }

        return List.copyOf(buttons);
    }

    private static void addButton(@NotNull List<@NotNull OrderButton> buttons, @Nullable OrderType order, @Nullable OrderType pointOrder,
                                  @NotNull String label, @NotNull Key key, boolean targeted, @Nullable UnitTag requiredTag,
                                  @Nullable UnitTag excludedTag) {
        if (order != null) {
            buttons.add(new OrderButton(order, pointOrder, label, Hotkey.of(key), targeted, requiredTag, excludedTag));
        }
    }

    /**
     * Creates the texts the selection panel shows for the standard orders the content declares; the idle, guard and stop orders show none.
     *
     * @param orders the standard order types
     * @param texts  the engine texts of the run's locale
     * @return the created {@link OrderTexts} instance
     */
    public static @NotNull OrderTexts createOrderTexts(@NotNull StandardOrders orders, @NotNull AppTexts texts) {
        OrderTexts orderTexts = new OrderTexts();

        setText(orderTexts, orders.getType(StandardOrder.MOVE), texts.get(AppText.ORDER_MOVING), false);
        setText(orderTexts, orders.findType(StandardOrder.ATTACK), texts.get(AppText.ORDER_ATTACKING), true);
        setText(orderTexts, orders.findType(StandardOrder.ATTACK_MOVE), texts.get(AppText.ORDER_ADVANCING), false);
        setText(orderTexts, orders.findType(StandardOrder.PATROL), texts.get(AppText.ORDER_PATROLLING), false);
        setText(orderTexts, orders.findType(StandardOrder.HOLD_POSITION), texts.get(AppText.ORDER_HOLDING), false);
        setText(orderTexts, orders.findType(StandardOrder.GATHER), texts.get(AppText.ORDER_GATHERING), true);
        setText(orderTexts, orders.findType(StandardOrder.RETURN_RESOURCES), texts.get(AppText.ORDER_RETURNING), false);
        setText(orderTexts, orders.findType(StandardOrder.BUILD), texts.get(AppText.ORDER_BUILDING), false);
        setText(orderTexts, orders.findType(StandardOrder.LOAD), texts.get(AppText.ORDER_LOADING), true);
        setText(orderTexts, orders.findType(StandardOrder.UNLOAD), texts.get(AppText.ORDER_UNLOADING), false);

        return orderTexts;
    }

    private static void setText(@NotNull OrderTexts orderTexts, @Nullable OrderType order, @NotNull String text, boolean namingTarget) {
        if (order != null) {
            orderTexts.setText(order, text, namingTarget);
        }
    }

    /**
     * Creates the default command card of a game from the standard orders its content declares and the standard commands of its command stream. A
     * game without card is logged with what it lacks.
     *
     * @param game     the game
     * @param commands the command types of the game's command stream by id
     * @param names    the shown names of the content
     * @param locale   the run's locale
     * @param hotkeys  the hotkeys of the content, rally and cancel buttons, for example {@link #createHotkeys()} with the game's keys
     * @return the created {@link CommandCardSetup} instance, or {@code null} if the content has no {@code move} order type or the command stream no
     *         order command
     */
    public static @Nullable CommandCardSetup create(@NotNull Game game, @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                    @NotNull ContentNames names, @NotNull Locale locale, @NotNull CommandHotkeys hotkeys) {
        StandardOrders orders = StandardOrders.find(game.getContentDefinition());

        if (orders == null) {
            LOGGER.warning("NO COMMAND CARD: the content has no order type named {0}.", StandardOrder.MOVE.getName());

            return null;
        }

        IssueOrderCommandType order = find(commands, StandardCommands.ORDER_ID, IssueOrderCommandType.class);

        if (order == null) {
            LOGGER.warning("NO COMMAND CARD: the command stream has no order command with id {0}.", StandardCommands.ORDER_ID);

            return null;
        }

        AppTexts texts = new AppTexts(locale);
        StandardCommandCardSource source = new StandardCommandCardSource.Builder(game, order, names)
                .setCancellation(find(commands, StandardCommands.CANCEL_ID, CancelProductionCommandType.class))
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
                                    new StandardSmartAction(game, orders, order, source.findRallyAction()), source.findCancelAction(),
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
