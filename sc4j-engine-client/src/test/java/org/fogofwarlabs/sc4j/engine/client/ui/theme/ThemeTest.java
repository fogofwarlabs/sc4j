package org.fogofwarlabs.sc4j.engine.client.ui.theme;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.hud.HudStyles;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the theme model: keys give their plain defaults, a theme overrides and derives values, a key without default needs a value, and a
 * theme table chooses the theme of a faction.
 */
final class ThemeTest {
    private static final int TEXT_COLOR = 0x102030FF;
    private static final float PADDING = 5;

    private static final @NotNull StyleKey<Integer> GAME_COLOR = StyleKey.of("game-color", null);

    @Test
    void get_should_return_the_theme_value_else_the_key_default() {
        Theme theme = Theme.builder().set(Widget.TEXT_COLOR, TEXT_COLOR).set(HudStyles.TOOLTIP_PADDING, PADDING).build();

        Assertions.assertEquals(TEXT_COLOR, theme.getColor(Widget.TEXT_COLOR));
        Assertions.assertEquals(PADDING, theme.getSize(HudStyles.TOOLTIP_PADDING));
        Assertions.assertEquals(Widget.FRAME_COLOR.getDefaultValue(), theme.getColor(Widget.FRAME_COLOR));
        Assertions.assertSame(Theme.EMPTY.get(Button.SKIN), theme.get(Button.SKIN), "an unset skin is the engine's plain skin");
        Assertions.assertNull(theme.find(Widget.FONT));
        Assertions.assertThrows(IllegalStateException.class, () -> theme.get(GAME_COLOR), "a key without default needs a value");
    }

    @Test
    void to_builder_should_derive_a_theme_and_clear_should_restore_the_default() {
        Theme base = Theme.builder().set(Widget.TEXT_COLOR, TEXT_COLOR).set(GAME_COLOR, TEXT_COLOR).build();
        Theme derived = base.toBuilder().clear(Widget.TEXT_COLOR).build();

        Assertions.assertEquals(TEXT_COLOR, base.getColor(Widget.TEXT_COLOR), "a derived theme leaves its base");
        Assertions.assertEquals(Widget.TEXT_COLOR.getDefaultValue(), derived.getColor(Widget.TEXT_COLOR));
        Assertions.assertEquals(TEXT_COLOR, derived.getColor(GAME_COLOR));
    }

    @Test
    void theme_table_chooses_the_theme_of_a_faction() throws IOException {
        SkirmishScenario scenario = new SkirmishSessionScenario().getScenario();
        Theme wardens = Theme.builder().set(Widget.TEXT_COLOR, TEXT_COLOR).build();
        ThemeTable table = new ThemeTable(Theme.EMPTY);

        table.setFactionTheme(scenario.getWardens(), wardens);

        Assertions.assertSame(wardens, table.findTheme(scenario.getWardens()));
        Assertions.assertSame(Theme.EMPTY, table.findTheme(scenario.getRaiders()));
        Assertions.assertSame(Theme.EMPTY, table.findTheme(null));
    }
}
