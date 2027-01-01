package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.work.ThreadSpec;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.client.host.SystemPointerSpeed;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CountDownLatch;

/**
 * Sets the speed of the system pointer only while a window of the host has the focus ({@link #onFocusChanged}). The system gets its own speed
 * back when the window loses the focus or closes, and for good when the work scope closes. The first change starts a thread of the scope that
 * waits for that.
 * <p>
 * The system's own speed is read before the first change since the window has the focus, so a speed the user sets in between is kept. The methods
 * may be called on any thread.
 */
@ApiStatus.Internal
public final class GlfwPointerSpeed implements SystemPointerSpeed {
    private static final @NotNull String THREAD_NAME = "sc4j-pointer-speed";
    /**
     * The value of a speed that is not set.
     */
    private static final int NONE = -1;

    private final @NotNull SystemPointerSpeed system;
    private final @Nullable WorkScope work;

    private int wantedSpeed;
    private int originalSpeed;

    private boolean focused;

    private boolean threadStarted;
    private boolean ended;

    /**
     * Creates a {@link GlfwPointerSpeed} instance that has changed nothing; no window has the focus yet.
     *
     * @param system the pointer speed of the operating system
     * @param work   the work scope whose close gives the system its own speed back, or {@code null} if only the focus does
     */
    public GlfwPointerSpeed(@NotNull SystemPointerSpeed system, @Nullable WorkScope work) {
        this.system = system;
        this.work   = work;

        this.wantedSpeed   = NONE;
        this.originalSpeed = NONE;

        this.focused = false;

        this.threadStarted = false;
        this.ended         = false;
    }

    /**
     * Reads the current system pointer speed.
     *
     * @return the speed from {@link #MINIMUM_SPEED} to {@link #MAXIMUM_SPEED}, or {@code -1} if it cannot be read
     * @throws IllegalStateException if the platform call fails
     */
    @Override
    public synchronized int readSpeed() {
        return this.system.readSpeed();
    }

    /**
     * Sets the system pointer speed for the session (not saved).
     * <p>
     * Without the focus the speed is set once a window gets the focus.
     *
     * @param speed the speed from {@link #MINIMUM_SPEED} to {@link #MAXIMUM_SPEED}
     * @throws IllegalStateException if the platform refuses the speed or the call fails
     */
    @Override
    public synchronized void writeSpeed(int speed) {
        if (speed < MINIMUM_SPEED || speed > MAXIMUM_SPEED) {
            throw Exceptions.newIllegalStateException("The pointer speed {0} is not from {1} to {2}.", speed, MINIMUM_SPEED, MAXIMUM_SPEED);
        }

        this.wantedSpeed = speed;

        if (this.focused) {
            this.apply();
        }
    }


    /**
     * Applies the speed last set when a window gets the focus and gives the system its own speed back when the window loses it. A failure is
     * logged.
     *
     * @param focused {@code true} if a window of the host has the focus, {@code false} otherwise
     */
    synchronized void onFocusChanged(boolean focused) {
        this.focused = focused;

        IgnoreException.execute(
                focused ? this::apply : this::restore
        );
    }

    private void apply() {
        if (this.wantedSpeed == NONE || this.ended || this.work != null && this.work.isClosed()) {
            return;
        }

        if (this.work != null && !this.threadStarted) {
            this.work.startThread(ThreadSpec.named(THREAD_NAME), this::endWithScope);
            this.threadStarted = true;
        }

        if (this.originalSpeed == NONE) {
            int speed = this.system.readSpeed();

            this.originalSpeed = speed == NONE ? DEFAULT_SPEED : speed;
        }

        this.system.writeSpeed(this.wantedSpeed);
    }

    private void restore() {
        if (this.originalSpeed == NONE) {
            return;
        }

        this.system.writeSpeed(this.originalSpeed);
        this.originalSpeed = NONE;
    }

    /**
     * Waits until the close of the work scope interrupts the thread, then gives the system its own speed back for good.
     */
    private void endWithScope() {
        try {
            new CountDownLatch(1).await();
        } catch (InterruptedException exception) {
            // The scope closes.
        }

        synchronized (this) {
            this.ended = true;

            this.restore();
        }
    }
}
