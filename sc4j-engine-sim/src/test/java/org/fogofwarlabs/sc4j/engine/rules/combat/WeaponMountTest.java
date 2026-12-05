package org.fogofwarlabs.sc4j.engine.rules.combat;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.state.snapshot.ValueCodecScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Set;

/**
 * Tests the state snapshot form of the weapon mounts of a unit type: the weapons with their optional mount filters, and the refusal of a mount
 * count that the bytes left cannot hold.
 */
final class WeaponMountTest {
    private static final @NotNull WeaponType BOW = new WeaponType(ContentId.of("test", "bow"));
    private static final @NotNull WeaponType SPEAR = new WeaponType(ContentId.of("test", "spear"));

    @Test
    void list_codec_reads_back_the_written_mounts() throws IOException {
        ContentRegistry content = new ContentRegistry();

        content.register(BOW);
        content.register(SPEAR);

        TargetFilter air = new TargetFilter.Builder().addLayer(MovementLayer.AIR).build();
        List<WeaponMount> mounts = List.of(WeaponMount.of(BOW, air), WeaponMount.of(SPEAR));
        List<WeaponMount> read = ValueCodecScenario.roundTrip(WeaponMount.LIST_CODEC, content, mounts);
        TargetFilter readFilter = read.getFirst().getTargets();

        Assertions.assertEquals(2, read.size());
        Assertions.assertSame(BOW, read.getFirst().getWeapon());
        Assertions.assertNotNull(readFilter);
        Assertions.assertEquals(Set.of(MovementLayer.AIR), readFilter.getLayers());
        Assertions.assertSame(SPEAR, read.getLast().getWeapon());
        Assertions.assertNull(read.getLast().getTargets());
    }

    @Test
    void list_codec_refuses_a_mount_count_that_the_unread_bytes_do_not_hold() {
        ContentRegistry content = new ContentRegistry();

        Assertions.assertThrows(IOException.class,
                                () -> ValueCodecScenario.read(WeaponMount.LIST_CODEC, content, writer -> writer.writeInt(Integer.MAX_VALUE)));
        Assertions.assertThrows(IOException.class, () -> ValueCodecScenario.read(WeaponMount.LIST_CODEC, content, writer -> writer.writeInt(-1)));
    }
}
