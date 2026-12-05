package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.movement.DirectionResolution;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the frame grid of a visual sprite: the facing row by the screen direction, the frame column by the frame number and the standing frame.
 */
final class VisualSpriteTest {
    private static final int FRAME_COUNT = 8;
    private static final int FACINGS = 2;
    private static final int COLUMNS = FRAME_COUNT / FACINGS;
    private static final int STANDING_FRAME = 2;

    private static final int DIRECTION_COUNT = 256;
    private static final int QUARTER_TURN = DIRECTION_COUNT / 4;
    private static final @NotNull DirectionResolution DIRECTIONS = new DirectionResolution(DIRECTION_COUNT);
    private static final @NotNull Direction UP = DIRECTIONS.get(0);
    private static final @NotNull Direction DOWN = DIRECTIONS.get(DIRECTION_COUNT / 2);
    /**
     * The facings of a coarse motion model, which pick the rows as a fine one does.
     */
    private static final @NotNull DirectionResolution COARSE_DIRECTIONS = new DirectionResolution(8);

    private static @NotNull DetailSet<SpriteSheet> createSheets(int frameCount) {
        List<SpriteFrame> frames = new ArrayList<>();

        for (int frame = 0; frame < frameCount; frame++) {
            frames.add(new SpriteFrame(0, 0, 1, 1, frame));
        }

        return DetailSet.of(new SpriteSheet(1, 1, 0, 0, frames, PixelLayer.ofRgba(new int[frameCount]), null, null));
    }

    @Test
    void getters_should_return_the_grid_of_the_sheet() {
        DetailSet<SpriteSheet> sheets = createSheets(FRAME_COUNT);
        VisualSprite sprite = new VisualSprite(sheets, FACINGS, STANDING_FRAME);

        Assertions.assertSame(sheets, sprite.getSheets());
        Assertions.assertSame(sheets.getResource(), sprite.getSheet());
        Assertions.assertEquals(FACINGS, sprite.getRowCount());
        Assertions.assertEquals(COLUMNS, sprite.getColumnCount());
        Assertions.assertEquals(STANDING_FRAME, sprite.selectStandingFrame());
    }

    @Test
    void select_frame_should_take_the_row_of_the_screen_direction_and_the_column_of_the_frame() {
        VisualSprite sprite = new VisualSprite(createSheets(FRAME_COUNT), FACINGS, 0);
        VisualSprite single = new VisualSprite(createSheets(FRAME_COUNT), 1, 0);

        Assertions.assertEquals(1, sprite.selectFrame(1, UP));
        Assertions.assertEquals(COLUMNS + 1, sprite.selectFrame(1, DOWN));
        Assertions.assertEquals(1, sprite.selectFrame(COLUMNS + 1, UP));
        Assertions.assertEquals(COLUMNS - 1, sprite.selectFrame(-1, UP));
        Assertions.assertEquals(0, sprite.selectFrame(0, DIRECTIONS.get(-QUARTER_TURN + 1)));
        Assertions.assertEquals(COLUMNS, sprite.selectFrame(0, DIRECTIONS.get(QUARTER_TURN)));
        Assertions.assertEquals(0, sprite.selectFrame(0, DIRECTIONS.get(DOWN.getStep() + QUARTER_TURN)));
        Assertions.assertEquals(FRAME_COUNT - 1, single.selectFrame(FRAME_COUNT - 1, DOWN));
        Assertions.assertEquals(COLUMNS, sprite.selectFrame(0, COARSE_DIRECTIONS.get(2)), "a quarter turn of eight facings");
        Assertions.assertEquals(0, sprite.selectFrame(0, COARSE_DIRECTIONS.get(1)), "an eighth turn rounds to the up row");
    }

    @Test
    void constructor_should_reject_a_grid_the_sheet_does_not_have() {
        DetailSet<SpriteSheet> sheets = createSheets(FRAME_COUNT);

        Assertions.assertThrows(IllegalArgumentException.class, () -> new VisualSprite(sheets, 0, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new VisualSprite(sheets, 3, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new VisualSprite(sheets, FACINGS, COLUMNS));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new VisualSprite(sheets, FACINGS, -1));
    }
}
