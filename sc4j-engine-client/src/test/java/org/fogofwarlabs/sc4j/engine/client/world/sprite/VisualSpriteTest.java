package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.render.CanvasPoolScenario;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.material.StandardMaterials;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentSheet;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.movement.DirectionResolution;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the frame grid of {@link VisualSprite}: the facing row by the screen direction, the column by the frame number and the standing frame.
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
     * The directions of a coarse motion model.
     */
    private static final @NotNull DirectionResolution COARSE_DIRECTIONS = new DirectionResolution(8);

    private CanvasPoolScenario residency;

    private @NotNull DetailSet<ResidentSheet> createSheets(int frameCount) {
        SpriteLayout.Builder layout = new SpriteLayout.Builder(1, 1, frameCount, 1);

        for (int frame = 0; frame < frameCount; frame++) {
            layout.addFrame(new SpriteFrame(0, 0, 1, 1, frame, 0));
        }

        SheetLayer color = SheetLayer.of(LayerRoles.COLOR, PixelStorage.ofRgba(frameCount, 1, new int[frameCount]));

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
    void getters_should_return_the_grid_of_the_sheet() {
        DetailSet<ResidentSheet> sheets = this.createSheets(FRAME_COUNT);
        VisualSprite sprite = new VisualSprite(sheets, StandardMaterials.COLOR, FACINGS, STANDING_FRAME);

        Assertions.assertSame(sheets, sprite.getSheets());
        Assertions.assertSame(sheets.getResource().findSheet(), sprite.getSheet());
        Assertions.assertEquals(FACINGS, sprite.getRowCount());
        Assertions.assertEquals(COLUMNS, sprite.getColumnCount());
        Assertions.assertEquals(STANDING_FRAME, sprite.selectStandingFrame());
    }

    @Test
    void select_frame_should_take_the_row_of_the_screen_direction_and_the_column_of_the_frame() {
        VisualSprite sprite = new VisualSprite(this.createSheets(FRAME_COUNT), StandardMaterials.COLOR, FACINGS, 0);
        VisualSprite single = new VisualSprite(this.createSheets(FRAME_COUNT), StandardMaterials.COLOR, 1, 0);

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
        DetailSet<ResidentSheet> sheets = this.createSheets(FRAME_COUNT);

        Assertions.assertThrows(IllegalArgumentException.class, () -> new VisualSprite(sheets, StandardMaterials.COLOR, 0, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new VisualSprite(sheets, StandardMaterials.COLOR, 3, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new VisualSprite(sheets, StandardMaterials.COLOR, FACINGS, COLUMNS));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new VisualSprite(sheets, StandardMaterials.COLOR, FACINGS, -1));
    }
}
