package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the minimap ping table: a ping's lifetime, a full table that drops new pings, the reuse of the first free slot, and pings of a kind or a
 * player.
 */
final class MinimapPingsTest {
    private static final int SLOTS = 16;
    private static final int FRAMES = 20;
    private static final int PING_X = 320;
    private static final int PING_Y = 640;
    private static final int KIND_COLOR = 0x20C020FF;
    /**
     * The world x distance between the pings that fill the slot table.
     */
    private static final int SLOT_SPACING = 32;
    private static final int DROPPED_PING_X = 9999;
    private static final int REUSED_SLOT_X = 64;
    private static final int REUSED_SLOT_Y = 96;
    private static final int TINTING_PLAYER = 3;

    @Test
    void ping_shows_every_frame_then_frees_its_slot() {
        MinimapPings pings = new MinimapPings(SLOTS, FRAMES);

        pings.add(PING_X, PING_Y, MinimapPingKind.ALERT);

        Assertions.assertEquals(0, pings.getFrame(0));
        Assertions.assertSame(MinimapPingKind.ALERT, pings.findKind(0));
        Assertions.assertNull(pings.findPlayer(0));

        for (int tick = 1; tick < FRAMES; tick++) {
            Assertions.assertTrue(pings.advance());
            Assertions.assertEquals(tick, pings.getFrame(0));
        }

        // The tick on the last frame frees the slot and still reports activity, so that the minimap redraws once more.
        Assertions.assertTrue(pings.advance());
        Assertions.assertFalse(pings.isAnyActive());
        Assertions.assertNull(pings.findKind(0), "a free slot holds no kind");
        Assertions.assertFalse(pings.advance());
    }

    @Test
    void full_table_drops_a_ping_and_freed_slots_are_reused() {
        MinimapPings pings = new MinimapPings(SLOTS, FRAMES);

        for (int slot = 0; slot < SLOTS; slot++) {
            pings.add(slot * SLOT_SPACING, 0, MinimapPingKind.ALERT);
        }

        pings.add(DROPPED_PING_X, 0, MinimapPingKind.ALERT);

        for (int slot = 0; slot < SLOTS; slot++) {
            Assertions.assertEquals(slot * SLOT_SPACING, pings.getX(slot));
        }

        for (int tick = 0; tick < FRAMES; tick++) {
            pings.advance();
        }

        Player player = new Player(TINTING_PLAYER);

        pings.add(REUSED_SLOT_X, REUSED_SLOT_Y, player);

        Assertions.assertTrue(pings.isActive(0));
        Assertions.assertEquals(REUSED_SLOT_Y, pings.getY(0));
        Assertions.assertSame(player, pings.findPlayer(0));
        Assertions.assertNull(pings.findKind(0), "a player's ping has no kind");
        Assertions.assertFalse(pings.isActive(1));

        pings.clear();

        Assertions.assertFalse(pings.isAnyActive());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new MinimapPings(0, FRAMES));
    }

    @Test
    void pings_of_kinds_a_game_defines_keep_their_kind_apart_from_one_of_the_same_name() {
        MinimapPings pings = new MinimapPings(SLOTS, FRAMES);
        MinimapPingKind signal = MinimapPingKind.of("signal", KIND_COLOR);
        MinimapPingKind namesake = MinimapPingKind.of("signal", KIND_COLOR);

        pings.add(PING_X, PING_Y, signal);
        pings.add(PING_X, PING_Y, namesake);

        Assertions.assertSame(signal, pings.findKind(0));
        Assertions.assertSame(namesake, pings.findKind(1));
        Assertions.assertNotEquals(pings.findKind(0), pings.findKind(1), "kinds compare by identity");

        pings.clear();

        Assertions.assertNull(pings.findKind(0), "a cleared slot holds no kind");
        Assertions.assertNull(pings.findKind(1));
    }
}
