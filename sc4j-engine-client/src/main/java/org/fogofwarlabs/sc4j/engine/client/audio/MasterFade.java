package org.fogofwarlabs.sc4j.engine.client.audio;

/**
 * Fades the sound out when the window goes to the background, unless sound plays in the background, and back in when the window is active.
 * <p>
 * The level moves linearly over {@link #FADE_MILLISECONDS} of host time. The fade factor is the squared level, from {@code 0} to {@code 1}; a
 * client multiplies the sound volume by it to get its master bus gain.
 */
public final class MasterFade {
    /**
     * The master sound fade duration in milliseconds.
     */
    public static final long FADE_MILLISECONDS = 300;

    private static final float FULL_LEVEL = 1.0f;
    private static final float SILENT_LEVEL = 0.0f;

    private float level;

    private boolean fading;
    private float target;
    private long fadeStartMilliseconds;

    private boolean active;

    /**
     * Creates a {@link MasterFade} instance for an active window at full level.
     */
    public MasterFade() {
        this.level = FULL_LEVEL;

        this.fading                = false;
        this.target                = FULL_LEVEL;
        this.fadeStartMilliseconds = 0;

        this.active = true;
    }

    /**
     * Follows the window activation and advances the fade.
     *
     * @param nowMilliseconds   the host clock in milliseconds
     * @param active            whether the window is active
     * @param soundInBackground whether sound keeps playing while the window is in the background
     * @return the fade factor ({@code level * level}), from {@code 0} to {@code 1}
     */
    public float update(long nowMilliseconds, boolean active, boolean soundInBackground) {
        if (active != this.active) {
            this.active = active;

            if (active) {
                this.startFade(nowMilliseconds, FULL_LEVEL);
            } else if (!soundInBackground) {
                this.startFade(nowMilliseconds, SILENT_LEVEL);
            }
        }

        if (this.fading) {
            float elapsed = (nowMilliseconds - this.fadeStartMilliseconds) / (float) FADE_MILLISECONDS;

            this.level = Math.clamp((2 * this.target - 1) * elapsed + (1 - this.target), SILENT_LEVEL, FULL_LEVEL);

            if (this.level == this.target) {
                this.fading = false;
            }
        }

        return this.level * this.level;
    }

    /**
     * Starts a fade toward a target, continuing from the current level.
     *
     * @param nowMilliseconds the host clock in milliseconds
     * @param fadeTarget      the target master level
     */
    private void startFade(long nowMilliseconds, float fadeTarget) {
        this.target = fadeTarget;

        // Move the start back by the share of the fade the current level already covers.
        float completedFraction = fadeTarget == FULL_LEVEL ? this.level : FULL_LEVEL - this.level;

        this.fadeStartMilliseconds = nowMilliseconds - (long) (completedFraction * FADE_MILLISECONDS);
        this.fading                = true;
    }
}
