package org.fogofwarlabs.sc4j.engine.content.table;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the builder of {@link ContentSettings} takes a {@code null} value only for a property that allows it.
 */
final class ContentSettingsTest {
    private static final @NotNull UnitType SOLDIER = new UnitType(ContentId.of("test", "soldier"));

    @Test
    void set_should_reject_null_for_a_property_without_null_value() {
        ContentSettings.Builder builder = new ContentSettings.Builder();

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.set(SOLDIER, UnitProperties.HIT_POINTS, null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.set(SOLDIER, UnitProperties.TAGS, null));
        Assertions.assertTrue(builder.build().isEmpty());
        Assertions.assertFalse(builder.set(SOLDIER, UnitProperties.VISUAL, null).build().isEmpty());
    }

    @Test
    void set_player_should_reject_null_for_a_property_without_null_value() {
        ContentSettings.Builder builder = new ContentSettings.Builder();

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setPlayer(0, SOLDIER, PlayerProperties.UNIT_AVAILABLE, null));
        Assertions.assertTrue(builder.build().isEmpty());
    }
}
