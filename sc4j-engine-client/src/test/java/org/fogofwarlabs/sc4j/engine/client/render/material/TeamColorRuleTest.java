package org.fogofwarlabs.sc4j.engine.client.render.material;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the team colour rules on a translucent pixel: the added rule in one pass equals the colour layer drawn and the team layer added on top,
 * and the mixing rules give the straight mix of the colour and the team colour by the mask.
 */
final class TeamColorRuleTest {
    private static final float COLOR = 0.25f;
    private static final float ALPHA = 0.5f;
    private static final float TEAM = 0.75f;
    private static final float MASK = 0.4f;
    private static final float DESTINATION = 0.1f;
    private static final float TOLERANCE = 1.0e-6f;

    /**
     * A translucent pixel {@code 0x80402010}, a mask of {@code 102} and the team colour {@code 0x2080C0}.
     */
    private static final int TRANSLUCENT_PIXEL = 0x80402010;
    private static final int PIXEL_MASK = 102;
    private static final int TEAM_COLOR = 0x2080C0;
    private static final int CHANNEL_TOLERANCE = 1;
    private static final float CHANNEL_MAXIMUM = 255f;

    @Test
    void add_in_one_pass_should_equal_the_colour_drawn_and_the_team_layer_added() {
        float onePass = TeamColorRule.ADD.mixChannel(COLOR, ALPHA, TEAM, MASK) + DESTINATION * (1 - ALPHA);
        float colorPass = COLOR * ALPHA + DESTINATION * (1 - ALPHA);
        float twoPasses = colorPass + TEAM * MASK;

        Assertions.assertEquals(twoPasses, onePass, TOLERANCE);
    }

    @Test
    void lerp_and_multiply_should_mix_the_straight_colour_by_the_mask() {
        Assertions.assertEquals(COLOR * (1 - MASK) + TEAM * MASK, TeamColorRule.LERP.mixChannel(COLOR, ALPHA, TEAM, MASK), TOLERANCE);
        Assertions.assertEquals(COLOR * (1 - MASK) + COLOR * TEAM * MASK, TeamColorRule.MULTIPLY.mixChannel(COLOR, ALPHA, TEAM, MASK), TOLERANCE);
    }

    @Test
    void compose_argb_should_keep_the_alpha_and_give_the_straight_colour() {
        int added = TeamColorRule.ADD.composeArgb(TRANSLUCENT_PIXEL, PIXEL_MASK, TEAM_COLOR);
        int mixed = TeamColorRule.LERP.composeArgb(TRANSLUCENT_PIXEL, PIXEL_MASK, TEAM_COLOR);
        float alpha = (TRANSLUCENT_PIXEL >>> 24) / CHANNEL_MAXIMUM;
        float mask = PIXEL_MASK / CHANNEL_MAXIMUM;
        float red = 0x40 / CHANNEL_MAXIMUM;
        float teamRed = 0x20 / CHANNEL_MAXIMUM;
        int addedRed = Math.round(Math.min((red * alpha + teamRed * mask) / alpha, 1) * CHANNEL_MAXIMUM);
        int mixedRed = Math.round((red + (teamRed - red) * mask) * CHANNEL_MAXIMUM);

        Assertions.assertEquals(TRANSLUCENT_PIXEL >>> 24, added >>> 24);
        Assertions.assertEquals(addedRed, added >>> 16 & 0xFF, CHANNEL_TOLERANCE);
        Assertions.assertEquals(mixedRed, mixed >>> 16 & 0xFF, CHANNEL_TOLERANCE);
        Assertions.assertEquals(0, TeamColorRule.ADD.composeArgb(0, PIXEL_MASK, TEAM_COLOR), "a clear pixel stays clear");
    }
}
