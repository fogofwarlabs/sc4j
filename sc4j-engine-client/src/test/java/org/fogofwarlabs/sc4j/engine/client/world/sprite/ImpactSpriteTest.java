package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.render.CanvasPoolScenario;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.material.StandardMaterials;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentSheet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that {@link ImpactSprite} shows each frame of its sheet once for the step ticks, then no frame.
 */
final class ImpactSpriteTest {
    private static final int FRAME_COUNT = 3;
    private static final int STEP_TICKS = 2;
    private static final int NO_FRAME = -1;

    private CanvasPoolScenario residency;

    private @NotNull DetailSet<ResidentSheet> createSheets() {
        SpriteLayout.Builder layout = new SpriteLayout.Builder(1, 1, FRAME_COUNT, 1);

        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            layout.addFrame(new SpriteFrame(0, 0, 1, 1, frame, 0));
        }

        SheetLayer color = SheetLayer.of(LayerRoles.COLOR, PixelStorage.ofRgba(FRAME_COUNT, 1, new int[FRAME_COUNT]));

        return VisualSprites.trackSheets(this.residency.getPool(), DetailSet.of(new SpriteSheet(layout.build(), List.of(color))));
    }

    @BeforeEach
    void open() {
        this.residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
    }

    @AfterEach
    void close() {
        this.residency.close();
    }

    @Test
    void select_frame_should_play_each_frame_for_the_step_ticks_once() {
        ImpactSprite sprite = new ImpactSprite(this.createSheets(), StandardMaterials.COLOR, STEP_TICKS);
        int[] frames = new int[FRAME_COUNT * STEP_TICKS + 1];

        for (int elapsedTicks = 0; elapsedTicks < frames.length; elapsedTicks++) {
            frames[elapsedTicks] = sprite.selectFrame(elapsedTicks);
        }

        Assertions.assertArrayEquals(new int[]{0, 0, 1, 1, 2, 2, NO_FRAME}, frames);
        Assertions.assertEquals(NO_FRAME, sprite.selectFrame(-1));
        Assertions.assertEquals(STEP_TICKS, sprite.getStepTicks());
        Assertions.assertSame(sprite.getSheets().getResource().findSheet(), sprite.getSheet());
        Assertions.assertSame(StandardMaterials.COLOR, sprite.getMaterial());
    }

    @Test
    void constructor_should_reject_a_step_below_one_tick() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ImpactSprite(this.createSheets(), StandardMaterials.COLOR, 0));
    }
}
