package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the sound effect: the values the game took when it raised the sound read as their own type, and a sound without values has none.
 */
final class SoundEffectTest {
    private static final int SOURCE_INDEX = 1;
    private static final int SOUND_X = 10;
    private static final int SOUND_Y = 20;
    private static final @NotNull SoundType CLICK = new SoundType(ContentId.of("test", "click"));
    private static final @NotNull String VOICE = "voice";

    @Test
    void find_values_should_return_the_values_only_as_a_type_they_have() {
        Unit source = new Unit(SOURCE_INDEX);
        SoundEffect effect = new SoundEffect(source, CLICK, SOUND_X, SOUND_Y, VOICE);
        SoundEffect silent = new SoundEffect(source, CLICK, SOUND_X, SOUND_Y, null);

        Assertions.assertSame(source, effect.findSource());
        Assertions.assertSame(CLICK, effect.getSound());
        Assertions.assertEquals(SOUND_X, effect.getX());
        Assertions.assertEquals(SOUND_Y, effect.getY());
        Assertions.assertSame(VOICE, effect.findValues(String.class));
        Assertions.assertSame(VOICE, effect.findValues(CharSequence.class));
        Assertions.assertNull(effect.findValues(Integer.class));
        Assertions.assertNull(silent.findValues(Object.class));
    }

    @Test
    void require_values_should_throw_when_the_sound_has_no_values_of_the_type() {
        Unit source = new Unit(SOURCE_INDEX);
        SoundEffect effect = new SoundEffect(source, CLICK, SOUND_X, SOUND_Y, VOICE);
        SoundEffect silent = new SoundEffect(source, CLICK, SOUND_X, SOUND_Y, null);

        Assertions.assertSame(VOICE, effect.requireValues(String.class));
        Assertions.assertThrows(IllegalStateException.class, () -> effect.requireValues(Integer.class));
        Assertions.assertThrows(IllegalStateException.class, () -> silent.requireValues(Object.class));
    }
}
