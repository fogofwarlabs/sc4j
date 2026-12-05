package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the frames of an impact sprite: each frame of the sheet shows for the step ticks once, then the impact has no frame.
 */
final class ImpactSpriteTest {
    private static final int FRAME_COUNT = 3;
    private static final int STEP_TICKS = 2;
    private static final int NO_FRAME = -1;

    private static @NotNull DetailSet<SpriteSheet> createSheets() {
        List<SpriteFrame> frames = new ArrayList<>();

        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            frames.add(new SpriteFrame(0, 0, 1, 1, frame));
        }

        return DetailSet.of(new SpriteSheet(1, 1, 0, 0, frames, PixelLayer.ofRgba(new int[FRAME_COUNT]), null, null));
    }

    @Test
    void select_frame_should_play_each_frame_for_the_step_ticks_once() {
        ImpactSprite sprite = new ImpactSprite(createSheets(), STEP_TICKS);
        int[] frames = new int[FRAME_COUNT * STEP_TICKS + 1];

        for (int elapsedTicks = 0; elapsedTicks < frames.length; elapsedTicks++) {
            frames[elapsedTicks] = sprite.selectFrame(elapsedTicks);
        }

        Assertions.assertArrayEquals(new int[]{0, 0, 1, 1, 2, 2, NO_FRAME}, frames);
        Assertions.assertEquals(NO_FRAME, sprite.selectFrame(-1));
        Assertions.assertEquals(STEP_TICKS, sprite.getStepTicks());
        Assertions.assertSame(sprite.getSheets().getResource(), sprite.getSheet());
    }

    @Test
    void constructor_should_reject_a_step_below_one_tick() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ImpactSprite(createSheets(), 0));
    }
}
