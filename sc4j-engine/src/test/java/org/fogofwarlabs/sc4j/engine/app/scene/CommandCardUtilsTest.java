package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.cargo.CargoSystem;
import org.fogofwarlabs.sc4j.engine.cargo.StandardCargoSystem;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.command.StandardCommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.hud.OrderButton;
import org.fogofwarlabs.sc4j.engine.client.hud.OrderTexts;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.CancelProductionCommandType;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tests that the default command card and its right press use the orders the content declares and the commands the game's stream has, and that the
 * load and unload buttons are for the units that carry units in a game with a cargo system only.
 */
final class CommandCardUtilsTest {
    private static final int MAP_TILES = 16;
    private static final int SCOUT_X = 160;
    private static final int SCOUT_Y = 160;
    private static final int MINE_X = 320;
    private static final int MINE_Y = 320;

    private static @NotNull Game createGame(@NotNull SkirmishScenario scenario, boolean cargo) {
        GameDefinition.Builder builder = scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES));

        if (cargo) {
            builder.useSystem(CargoSystem.KEY, context -> new StandardCargoSystem.Builder().build());
        }

        GameSetup setup = new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private static @NotNull StandardOrders findOrders(@NotNull Game game) {
        StandardOrders orders = StandardOrders.find(game.getContentDefinition());

        Assertions.assertNotNull(orders);

        return orders;
    }

    /**
     * Finds the orders of a content that declares only some orders of a game.
     */
    private static @NotNull StandardOrders findOrders(@NotNull Game game, @NotNull StandardOrder @NotNull ... declared) {
        StandardOrders orders = findOrders(game);
        ContentRegistry content = new ContentRegistry();

        for (StandardOrder order : declared) {
            content.register(orders.getType(order));
        }

        StandardOrders found = StandardOrders.find(content);

        Assertions.assertNotNull(found);

        return found;
    }

    private static @Nullable CommandCardSetup createCard(@NotNull Game game, @NotNull CommandType<?> @NotNull ... types) {
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(StandardCommands.FIRST_MOD_ID);

        for (CommandType<?> type : types) {
            commands.register(type);
        }

        commands.freeze();

        return CommandCardUtils.create(game, commands, type -> type.getId().getName(), Locale.ENGLISH, CommandCardUtils.createHotkeys());
    }


    @Test
    void order_buttons_should_leave_out_the_orders_the_content_does_not_declare() {
        AppTexts texts = new AppTexts(Locale.ENGLISH);
        StandardOrders orders = findOrders(createGame(new SkirmishScenario(), false), StandardOrder.MOVE, StandardOrder.ATTACK_MOVE);
        List<OrderButton> buttons = CommandCardUtils.createOrderButtons(orders, texts);
        OrderTexts orderTexts = CommandCardUtils.createOrderTexts(orders, texts);

        Assertions.assertEquals(List.of(orders.getType(StandardOrder.MOVE), orders.getType(StandardOrder.ATTACK_MOVE)),
                                buttons.stream().map(OrderButton::getOrderType).toList(), "the attack button gives the attack-move");
        Assertions.assertNotNull(orderTexts.findText(orders.getType(StandardOrder.ATTACK_MOVE)));
    }

    @Test
    void create_should_need_the_order_command_and_the_move_order_only() {
        SkirmishScenario scenario = new SkirmishScenario();
        Game game = createGame(scenario, false);
        IssueOrderCommandType order = new IssueOrderCommandType(StandardCommands.ORDER_ID);
        CommandCardSetup card = createCard(game, order);
        CommandCardSetup cancelling = createCard(game, order, new CancelProductionCommandType(StandardCommands.CANCEL_ID));

        Assertions.assertNotNull(card);
        Assertions.assertNotNull(cancelling);
        Assertions.assertNotNull(card.findDefaultAction());
        Assertions.assertNull(card.findCancelAction(), "the command stream has no cancel command");
        Assertions.assertNotNull(cancelling.findCancelAction());
        Assertions.assertNull(createCard(game), "the command stream has no order command");
    }

    @Test
    void create_should_give_no_card_to_a_game_without_the_move_order() {
        GameDefinition definition = new GameDefinition.Builder().setMaps(setup -> SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES)).build();
        Game game = Game.create(definition, new GameSetup.Builder(new MapReference("open", 0L, new byte[0])).build());

        Assertions.assertNull(createCard(game, new IssueOrderCommandType(StandardCommands.ORDER_ID)));
    }

    @Test
    void a_right_press_should_move_a_unit_whose_other_orders_the_content_does_not_declare() {
        SkirmishScenario scenario = new SkirmishScenario();
        Game game = createGame(scenario, false);
        Player player = game.getPlayer(0);
        StandardOrders orders = findOrders(game);
        Unit keeper = SkirmishScenario.spawnUnit(game, player, scenario.getKeeper(), SCOUT_X, SCOUT_Y);
        Unit mine = SkirmishScenario.spawnUnit(game, player, scenario.getGoldMine(), MINE_X, MINE_Y);
        OrderedSelection selection = new OrderedSelection(1);
        IssueOrderCommandType command = new IssueOrderCommandType(StandardCommands.ORDER_ID);
        List<OrderType> submitted = new ArrayList<>();
        CommandIssuer issuer = new StandardCommandIssuer(player, new CommandSink() {
            @Override
            public <C> void submit(@NotNull Player sender, @NotNull CommandType<C> type, @NotNull C issued) {
                int order = Assertions.assertInstanceOf(IssueOrderCommand.class, issued).getOrderTypeIndex();

                submitted.add(game.getContentDefinition().getTypes(OrderType.KIND).get(order));
            }
        }, selection, new KeyBindingTable<>(), (x, y) -> null);

        Assertions.assertNotNull(keeper);
        Assertions.assertNotNull(mine);
        selection.select(keeper);

        for (StandardOrders declared : List.of(orders, findOrders(game, StandardOrder.MOVE))) {
            Assertions.assertTrue(new StandardSmartAction(game, declared, command, null).issue(issuer, CommandTarget.of(mine), false));
        }

        Assertions.assertEquals(List.of(orders.getType(StandardOrder.GATHER), orders.getType(StandardOrder.MOVE)), submitted);
    }

    @Test
    void order_buttons_should_add_load_and_unload_for_containers_in_a_game_with_a_cargo_system() {
        SkirmishScenario scenario = new SkirmishScenario();
        AppTexts texts = new AppTexts(Locale.ENGLISH);
        Game plain = createGame(scenario, false);
        Game carrying = createGame(scenario, true);
        StandardOrders plainOrders = findOrders(plain);
        StandardOrders orders = findOrders(carrying);
        List<OrderButton> plainButtons = CommandCardUtils.createOrderButtons(plain, plainOrders, texts);
        List<OrderButton> buttons = CommandCardUtils.createOrderButtons(carrying, orders, texts);
        Unit scout = SkirmishScenario.spawnUnit(carrying, carrying.getPlayer(0), scenario.getScout(), SCOUT_X, SCOUT_Y);
        Unit keeper = SkirmishScenario.spawnUnit(carrying, carrying.getPlayer(0), scenario.getKeeper(), SCOUT_X, SCOUT_Y);

        Assertions.assertNotNull(scout);
        Assertions.assertNotNull(keeper);
        Assertions.assertEquals(CommandCardUtils.createOrderButtons(plainOrders, texts).size(), plainButtons.size());
        Assertions.assertEquals(plainButtons.size() + 2, buttons.size());

        OrderButton load = buttons.get(buttons.size() - 2);
        OrderButton unload = buttons.getLast();

        Assertions.assertSame(orders.getType(StandardOrder.LOAD), load.getOrderType());
        Assertions.assertSame(orders.getType(StandardOrder.UNLOAD), unload.getOrderType());

        for (OrderButton button : List.of(load, unload)) {
            Assertions.assertTrue(button.getFilter().accepts(scout));
            Assertions.assertFalse(button.getFilter().accepts(keeper));
        }

        OrderTexts orderTexts = CommandCardUtils.createOrderTexts(orders, texts);

        Assertions.assertNotNull(orderTexts.findText(orders.getType(StandardOrder.LOAD)));
        Assertions.assertNotNull(orderTexts.findText(orders.getType(StandardOrder.UNLOAD)));
    }
}
