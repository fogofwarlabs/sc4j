package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;

/**
 * Holds the time of one frame for the timed visuals of the world layers ({@link WorldLayer#update}): the real time since the last frame, the
 * interface ticks due in it, the game ticks the shown game ran in it, whether the game is paused and whether its time jumped. The screen fills
 * one object every frame.
 * <p>
 * A visual that follows the game, such as a burst of particles, moves while the game runs and stops while it is paused or its ticks stay
 * {@code 0}; a jump, such as a replay seek, cuts the game's time, so such visuals start over.
 */
public final class FrameTime {
    private long milliseconds;
    private int interfaceTicks;

    private int gameTicks;
    private boolean paused;
    private boolean jumped;

    /**
     * Creates a {@link FrameTime} instance of a frame without time: no milliseconds, no ticks, neither paused nor jumped.
     */
    public FrameTime() {
        this.milliseconds   = 0;
        this.interfaceTicks = 0;

        this.gameTicks = 0;
        this.paused    = false;
        this.jumped    = false;
    }

    /**
     * @return the real time since the last frame in milliseconds
     */
    public long getMilliseconds() {
        return this.milliseconds;
    }

    /**
     * Sets the real time since the last frame.
     *
     * @param milliseconds the time in milliseconds
     * @throws IllegalArgumentException if the time is negative
     */
    public void setMilliseconds(long milliseconds) {
        if (milliseconds < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid frame time: {0}", milliseconds);
        }

        this.milliseconds = milliseconds;
    }

    /**
     * @return the number of interface ticks due since the last frame
     */
    public int getInterfaceTicks() {
        return this.interfaceTicks;
    }

    /**
     * Sets the number of interface ticks due since the last frame.
     *
     * @param interfaceTicks the number of interface ticks
     * @throws IllegalArgumentException if the number is negative
     */
    public void setInterfaceTicks(int interfaceTicks) {
        if (interfaceTicks < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid interface tick count: {0}", interfaceTicks);
        }

        this.interfaceTicks = interfaceTicks;
    }

    /**
     * @return the number of ticks the shown game ran since the last frame, {@code 0} while it is paused and when its time jumped
     */
    public int getGameTicks() {
        return this.gameTicks;
    }

    /**
     * Sets the number of ticks the shown game ran since the last frame.
     *
     * @param gameTicks the number of game ticks
     * @throws IllegalArgumentException if the number is negative
     */
    public void setGameTicks(int gameTicks) {
        if (gameTicks < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid game tick count: {0}", gameTicks);
        }

        this.gameTicks = gameTicks;
    }

    /**
     * @return {@code true} if the shown game is paused, {@code false} otherwise
     */
    public boolean isPaused() {
        return this.paused;
    }

    /**
     * Sets whether the shown game is paused.
     *
     * @param paused whether the game is paused
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /**
     * @return {@code true} if the time of the shown game jumped since the last frame instead of running on, {@code false} otherwise
     */
    public boolean hasJumped() {
        return this.jumped;
    }

    /**
     * Sets whether the time of the shown game jumped since the last frame.
     *
     * @param jumped whether the time jumped
     */
    public void setJumped(boolean jumped) {
        this.jumped = jumped;
    }
}
