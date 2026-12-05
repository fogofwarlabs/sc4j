package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests that a {@link DesyncMonitor} with a mod's own {@link SyncCheck} tells its listener what was checked: the participant, the tick, the
 * local and the received payload as bytes, or why the value could not be read with the bytes that could not be read.
 */
final class DesyncMonitorTest {
    private static final int CHECKED_TICK = 12;
    private static final int CURRENT_TICK = 20;

    private static final byte @NotNull [] LOCAL_PAYLOAD = {0x12, 0x34};
    private static final byte @NotNull [] RECEIVED_PAYLOAD = {0x43, 0x21};
    private static final byte @NotNull [] UNREADABLE_PAYLOAD = {0x43, 0x21, 0x00};

    /**
     * A mod's sync format: a turn is two bytes holding the sender's checksum of {@value #CHECKED_TICK}.
     */
    private static final class ChecksumCheck implements SyncCheck {
        @Override
        public @Nullable SyncMismatch check(@NotNull PeerTurn turn) {
            byte[] bytes = turn.getTurn();

            if (bytes.length != LOCAL_PAYLOAD.length) {
                return SyncMismatch.ofUnreadableValue(turn.getPeer(), bytes, "the checksum record has " + bytes.length + " bytes");
            }

            return Arrays.equals(bytes, LOCAL_PAYLOAD) ? null : SyncMismatch.ofDifferentValue(turn.getPeer(), CHECKED_TICK, LOCAL_PAYLOAD, bytes);
        }
    }

    @Test
    void the_listener_hears_what_was_checked() {
        LockstepPeer peer = new LockstepPeer(1);
        List<SyncMismatch> mismatches = new ArrayList<>();
        List<Integer> currentTicks = new ArrayList<>();
        DesyncMonitor monitor = new DesyncMonitor(new ChecksumCheck(), (mismatch, currentTick, count) -> {
            mismatches.add(mismatch);
            currentTicks.add(currentTick);
        });

        Assertions.assertTrue(monitor.check(new PeerTurn(peer, LOCAL_PAYLOAD.clone()), CURRENT_TICK));
        Assertions.assertFalse(monitor.check(new PeerTurn(peer, RECEIVED_PAYLOAD.clone()), CURRENT_TICK));
        Assertions.assertFalse(monitor.check(new PeerTurn(peer, UNREADABLE_PAYLOAD.clone()), CURRENT_TICK + 1));

        SyncMismatch different = mismatches.get(0);
        SyncMismatch unreadable = mismatches.get(1);

        Assertions.assertEquals(2, monitor.getMismatchCount());
        Assertions.assertEquals(List.of(CURRENT_TICK, CURRENT_TICK + 1), currentTicks);
        Assertions.assertSame(peer, different.getPeer());
        Assertions.assertEquals(CHECKED_TICK, different.getTick());
        Assertions.assertTrue(different.hasLocalValue());
        Assertions.assertArrayEquals(LOCAL_PAYLOAD, different.getLocalPayload());
        Assertions.assertArrayEquals(RECEIVED_PAYLOAD, different.getReceivedPayload());
        Assertions.assertTrue(different.getDescription().contains("4321"), "the description shows the received bytes");
        Assertions.assertEquals(SyncMismatch.Kind.UNREADABLE_VALUE, unreadable.getKind());
        Assertions.assertEquals(SyncMismatch.NO_TICK, unreadable.getTick());
        Assertions.assertFalse(unreadable.hasReceivedValue());
        Assertions.assertArrayEquals(UNREADABLE_PAYLOAD, unreadable.getReceivedPayload(), "the bytes that could not be read are kept");
        Assertions.assertArrayEquals(new byte[0], unreadable.getLocalPayload());
        Assertions.assertTrue(unreadable.getDescription().contains("checksum record"));
    }
}
