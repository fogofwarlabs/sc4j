package org.fogofwarlabs.sc4j.engine.client.render;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a 2D affine transform applies its last change first to a point, inverts and copies.
 */
final class Affine2Test {
    private static final float DELTA = 1.0e-5f;

    private static final float OFFSET_X = 10;
    private static final float OFFSET_Y = 20;
    private static final float FACTOR = 2;

    private static final float POINT_X = 3;
    private static final float POINT_Y = 4;

    @Test
    void translate_should_apply_after_a_later_scale() {
        Affine2 transform = new Affine2().translate(OFFSET_X, OFFSET_Y).scale(FACTOR, FACTOR);

        Assertions.assertEquals(OFFSET_X + POINT_X * FACTOR, transform.transformX(POINT_X, POINT_Y), DELTA);
        Assertions.assertEquals(OFFSET_Y + POINT_Y * FACTOR, transform.transformY(POINT_X, POINT_Y), DELTA);
    }

    @Test
    void rotate_should_turn_the_x_axis_towards_the_y_axis() {
        Affine2 transform = new Affine2().rotate((float) (Math.PI / 2));

        Assertions.assertEquals(-POINT_Y, transform.transformX(POINT_X, POINT_Y), DELTA);
        Assertions.assertEquals(POINT_X, transform.transformY(POINT_X, POINT_Y), DELTA);
    }

    @Test
    void concatenate_should_apply_the_other_transform_first() {
        Affine2 moved = new Affine2().translate(OFFSET_X, OFFSET_Y);
        Affine2 scaled = new Affine2().scale(FACTOR, FACTOR);

        moved.concatenate(scaled);

        Assertions.assertEquals(new Affine2().translate(OFFSET_X, OFFSET_Y).scale(FACTOR, FACTOR), moved);
    }

    @Test
    void invert_should_map_a_mapped_point_back() {
        Affine2 transform = new Affine2().translate(OFFSET_X, OFFSET_Y).rotate(1).scale(FACTOR, 1);
        Affine2 inverse = new Affine2(transform).invert();
        float mappedX = transform.transformX(POINT_X, POINT_Y);
        float mappedY = transform.transformY(POINT_X, POINT_Y);

        Assertions.assertEquals(POINT_X, inverse.transformX(mappedX, mappedY), DELTA);
        Assertions.assertEquals(POINT_Y, inverse.transformY(mappedX, mappedY), DELTA);
        Assertions.assertThrows(IllegalStateException.class, () -> new Affine2().scale(0, 1).invert());
    }

    @Test
    void set_to_identity_should_leave_points_in_place() {
        Affine2 transform = new Affine2().translate(OFFSET_X, OFFSET_Y);

        Assertions.assertFalse(transform.isIdentity());
        Assertions.assertTrue(transform.setToIdentity().isIdentity());
        Assertions.assertEquals(POINT_X, transform.transformX(POINT_X, POINT_Y));
    }
}
