package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.text.ChainFont;
import org.fogofwarlabs.sc4j.engine.client.view.StandardGameView;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that the engine default look shows the names, hotkeys and team colours its builder sets, and the defaults of the look contract
 * otherwise, and that its font is a chain font of every character that draws pixel snapped by default.
 */
final class StandardLookTest {
    private static final @NotNull List<@NotNull Integer> TEAM_COLORS = List.of(0x2060C0, 0xC04020);

    private static final int EXTENDED_LATIN_CHARACTER = 0x0100;

    private static final @NotNull UnitType WORKER = UnitType.KIND.create(ContentId.of("test", "worker"));

    private static @NotNull CommandHotkeys createHotkeys() {
        CommandHotkeys hotkeys = new CommandHotkeys();

        hotkeys.setHotkey(WORKER, Hotkey.of(Key.W));

        return hotkeys;
    }


    @Test
    void build_should_create_a_look_with_the_set_names_hotkeys_and_team_colors() {
        try (StandardLook look = new StandardLook.Builder().setNames(type -> "Worker")
                                                           .setHotkeys(StandardLookTest::createHotkeys)
                                                           .setTeamColors(TEAM_COLORS)
                                                           .build()) {
            Assertions.assertEquals("Worker", look.getNames().getName(WORKER));
            Assertions.assertEquals(Hotkey.of(Key.W), look.createHotkeys().findHotkey(WORKER));
            Assertions.assertNotSame(look.createHotkeys(), look.createHotkeys(), "every command card gets its own hotkeys");
            Assertions.assertEquals(TEAM_COLORS, look.getTeamColors());
        }
    }

    @Test
    void a_look_without_settings_has_the_default_names_hotkeys_and_team_colors() {
        try (StandardLook look = new StandardLook()) {
            Assertions.assertEquals("worker", look.getNames().getName(WORKER));
            Assertions.assertNull(look.createHotkeys().findHotkey(WORKER));
            Assertions.assertEquals(Hotkey.of(Key.R), look.createHotkeys().findRallyHotkey());
            Assertions.assertEquals(StandardGameView.DEFAULT_TEAM_COLORS, look.getTeamColors());
        }
    }

    @Test
    void set_team_colors_should_refuse_an_empty_list() {
        StandardLook.Builder builder = new StandardLook.Builder();

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setTeamColors(List.of()));
    }

    @Test
    void the_font_of_a_look_holds_characters_no_text_named_in_advance() {
        try (StandardLook look = new StandardLook()) {
            ChainFont font = Assertions.assertInstanceOf(ChainFont.class, look.getFont());

            Assertions.assertTrue(font.getSources().getFirst().getFont().hasGlyph(EXTENDED_LATIN_CHARACTER));
        }
    }

    @Test
    void the_font_of_a_look_draws_pixel_snapped_by_default() {
        try (StandardLook look = new StandardLook()) {
            Assertions.assertTrue(look.getFont().getDefaultStyle().isPixelSnapped());
        }
    }
}
