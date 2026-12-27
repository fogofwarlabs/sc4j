package org.fogofwarlabs.sc4j.engine.client.render.material;

/**
 * Says how a team colour mask mixes the team colour into a colour layer ({@link StandardPass#teamColor}). The mask {@code m} is read from the
 * red channel of the team mask layer after its swizzle, {@code 0} to {@code 1}; {@code rgb} and {@code a} are the colour layer's straight colour
 * and alpha.
 */
public enum TeamColorRule {
    /**
     * Mixes towards the team colour, {@code rgb' = mix(rgb, team, m)}, with a straight mask, drawn with the colour's alpha.
     */
    LERP,
    /**
     * Mixes towards the colour multiplied with the team colour, {@code rgb' = mix(rgb, rgb * team, m)}, drawn with the colour's alpha.
     */
    MULTIPLY,
    /**
     * Adds the team colour weighted by a mask stored multiplied with the colour's alpha: the premultiplied output is
     * {@code (rgb * a + team * m, a)}, drawn with {@link org.fogofwarlabs.sc4j.engine.client.render.BlendMode#PREMULTIPLIED}.
     */
    ADD;

    private static final int ALPHA_SHIFT = 24;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;

    private static final int CHANNEL_MASK = 0xFF;
    private static final float CHANNEL_MAXIMUM = 255.0f;
    private static final float ROUNDING = 0.5f;

    /**
     * Mixes a team colour into one colour channel by the rule.
     *
     * @param color the colour channel, {@code 0} to {@code 1}
     * @param alpha the colour layer's alpha, {@code 0} to {@code 1}
     * @param team  the team colour channel, {@code 0} to {@code 1}
     * @param mask  the mask value, {@code 0} to {@code 1}
     * @return the straight channel for {@link #LERP} and {@link #MULTIPLY}, the premultiplied channel for {@link #ADD}
     */
    public float mixChannel(float color, float alpha, float team, float mask) {
        return switch (this) {
            case LERP -> color + (team - color) * mask;
            case MULTIPLY -> color + (color * team - color) * mask;
            case ADD -> color * alpha + team * mask;
        };
    }

    /**
     * Composes a pixel of a colour layer in a team colour as a straight colour drawn with alpha blending: for {@link #ADD} the premultiplied
     * output divided by the alpha and limited to {@code 1}.
     *
     * @param color     the colour layer's pixel, packed {@code 0xAARRGGBB} with straight alpha
     * @param mask      the mask value, {@code 0} to {@code 255}
     * @param teamColor the team colour, packed {@code 0xRRGGBB}
     * @return the composed pixel, packed {@code 0xAARRGGBB} with straight alpha
     */
    public int composeArgb(int color, int mask, int teamColor) {
        int alpha = color >>> ALPHA_SHIFT;

        if (alpha == 0) {
            return color;
        }

        float alphaValue = alpha / CHANNEL_MAXIMUM;
        float maskValue = (mask & CHANNEL_MASK) / CHANNEL_MAXIMUM;
        int red = this.composeChannel(color >>> RED_SHIFT & CHANNEL_MASK, alphaValue, teamColor >>> RED_SHIFT & CHANNEL_MASK, maskValue);
        int green = this.composeChannel(color >>> GREEN_SHIFT & CHANNEL_MASK, alphaValue, teamColor >>> GREEN_SHIFT & CHANNEL_MASK, maskValue);
        int blue = this.composeChannel(color & CHANNEL_MASK, alphaValue, teamColor & CHANNEL_MASK, maskValue);

        return alpha << ALPHA_SHIFT | red << RED_SHIFT | green << GREEN_SHIFT | blue;
    }

    private int composeChannel(int color, float alpha, int team, float mask) {
        float mixed = this.mixChannel(color / CHANNEL_MAXIMUM, alpha, team / CHANNEL_MAXIMUM, mask);
        float straight = this == ADD ? mixed / alpha : mixed;

        return (int) (Math.min(straight, 1) * CHANNEL_MAXIMUM + ROUNDING);
    }
}
