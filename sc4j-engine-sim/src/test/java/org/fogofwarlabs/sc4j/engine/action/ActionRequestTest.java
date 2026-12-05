package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.engine.command.SurrenderCommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the request of an action: the player and the command it names, and its preview, which names the same and is kept by the request.
 */
final class ActionRequestTest {
    private static final int COMMAND_ID = 4;

    @Test
    void a_request_holds_its_player_its_command_and_its_preview() {
        Player player = new Player(1);
        SurrenderCommandType command = new SurrenderCommandType(COMMAND_ID);
        ActionRequest request = ActionRequest.ofCommand(player, command);
        ActionRequest preview = request.getPreview();

        Assertions.assertSame(player, request.getPlayer());
        Assertions.assertSame(command, request.findCommand());
        Assertions.assertFalse(request.isPreview());
        Assertions.assertSame(player, preview.getPlayer());
        Assertions.assertSame(command, preview.findCommand());
        Assertions.assertTrue(preview.isPreview());
        Assertions.assertSame(preview, request.getPreview(), "the request keeps its preview");
        Assertions.assertSame(preview, preview.getPreview());
        Assertions.assertEquals("(player 1, command 4, preview)", preview.toString());
    }

    @Test
    void a_request_without_command_names_none() {
        ActionRequest request = ActionRequest.of(new Player(0));

        Assertions.assertNull(request.findCommand());
        Assertions.assertNull(request.getPreview().findCommand());
        Assertions.assertEquals("(player 0, no command)", request.toString());
    }
}
