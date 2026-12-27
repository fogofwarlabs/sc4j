package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.cargo.CargoSystem;
import org.fogofwarlabs.sc4j.engine.cargo.StandardCargoSystem;
import org.fogofwarlabs.sc4j.engine.client.hud.OrderButton;
import org.fogofwarlabs.sc4j.engine.client.hud.OrderTexts;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

/**
 * Tests that the default command card gives the load and unload buttons to the units that carry units in a game with a cargo system only.
 */
final class CommandCardUtilsTest {
    private static final int MAP_TILES = 16;
    private static final int SCOUT_X = 160;
    private static final int SCOUT_Y = 160;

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

        Assertions.assertSame(orders.getLoad(), load.getOrderType());
        Assertions.assertSame(orders.getUnload(), unload.getOrderType());

        for (OrderButton button : List.of(load, unload)) {
            Assertions.assertTrue(button.getFilter().accepts(scout));
            Assertions.assertFalse(button.getFilter().accepts(keeper));
        }

        OrderTexts orderTexts = CommandCardUtils.createOrderTexts(orders, texts);

        Assertions.assertNotNull(orderTexts.findText(orders.getLoad()));
        Assertions.assertNotNull(orderTexts.findText(orders.getUnload()));
    }
}
