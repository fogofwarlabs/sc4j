package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

/**
 * Checks that the demo's game screen holds the engine parts and gives them as their engine classes: the engine selection and the engine widgets
 * in the HUD's roles.
 */
final class DemoHudAssert {
    /**
     * Asserts that a screen has the engine selection.
     *
     * @param screen the screen
     * @return the engine selection
     */
    static @NotNull OrderedSelection assertOrderedSelection(@NotNull GameScreen screen) {
        return Assertions.assertInstanceOf(OrderedSelection.class, screen.getSelection(), "the screen has the engine selection");
    }

    /**
     * Asserts that a HUD's console plate role holds the engine plate.
     *
     * @param hud the HUD
     * @return the console plate
     */
    static @NotNull ConsolePlate assertConsolePlate(@NotNull HudLayer hud) {
        return Assertions.assertInstanceOf(ConsolePlate.class, hud.getConsolePlate(), "the HUD has the engine console plate");
    }

    /**
     * Asserts that a HUD's resource display role holds the engine resource bar.
     *
     * @param hud the HUD
     * @return the resource bar
     */
    static @NotNull ResourceBar assertResourceBar(@NotNull HudLayer hud) {
        return Assertions.assertInstanceOf(ResourceBar.class, hud.getResourceDisplay(), "the HUD has the engine resource bar");
    }

    /**
     * Asserts that a HUD's minimap role holds the engine minimap.
     *
     * @param hud the HUD
     * @return the minimap
     */
    static @NotNull Minimap assertMinimap(@NotNull HudLayer hud) {
        return Assertions.assertInstanceOf(Minimap.class, hud.getMinimapDisplay(), "the HUD has the engine minimap");
    }

    /**
     * Asserts that a HUD's selection display role holds the engine selection panel.
     *
     * @param hud the HUD
     * @return the selection panel
     */
    static @NotNull SelectionPanel assertSelectionPanel(@NotNull HudLayer hud) {
        return Assertions.assertInstanceOf(SelectionPanel.class, hud.getSelectionDisplay(), "the HUD has the engine selection panel");
    }

    /**
     * Asserts that a HUD's command display role holds the engine command card.
     *
     * @param hud the HUD
     * @return the command card
     */
    static @NotNull CommandCard assertCommandCard(@NotNull HudLayer hud) {
        return Assertions.assertInstanceOf(CommandCard.class, hud.getCommandDisplay(), "the HUD has the engine command card");
    }

    private DemoHudAssert() {
    }
}
