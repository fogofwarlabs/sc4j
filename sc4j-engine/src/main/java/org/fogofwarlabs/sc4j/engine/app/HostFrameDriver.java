package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.TickWatch;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.LongSupplier;

/**
 * Drives the frames of a client without a control: the client time of a frame is the time that the frame loop passes to it, all window input
 * reaches the client, and each frame is drawn unless a scene skips it. The ticks have no time limit.
 */
final class HostFrameDriver implements FrameDriver {
    private final boolean hidden;

    private long time;

    /**
     * Creates a {@link HostFrameDriver} instance at the client time {@code 0}.
     *
     * @param hidden {@code true} if the window of the client stays hidden, {@code false} otherwise
     */
    HostFrameDriver(boolean hidden) {
        this.hidden = hidden;

        this.time = 0L;
    }

    /**
     * @return the control of the client, or {@code null} if the client has none
     */
    @Override
    public @Nullable ClientControl findControl() {
        return null;
    }

    /**
     * Returns the current client time. In a client with a control, a game that is shown within a frame can change it.
     *
     * @return the client time in milliseconds
     */
    @Override
    public long getTime() {
        return this.time;
    }

    /**
     * Returns whether the client time is held. A held client time does not follow the host time.
     *
     * @return {@code true} if the client time is held, {@code false} otherwise
     */
    @Override
    public boolean isTimeHeld() {
        return false;
    }

    /**
     * Returns whether new window input reaches the client ({@link #acceptWindowInput}).
     *
     * @return {@code true} if window input is accepted, {@code false} otherwise
     */
    @Override
    public boolean isWindowInputAccepted() {
        return true;
    }

    /**
     * Returns whether the client may clip and move the pointer of the window ({@link SceneClient#canClipPointer()}).
     *
     * @return {@code true} if the client may clip and move the pointer, {@code false} otherwise
     */
    @Override
    public boolean canClipPointer() {
        return !this.hidden;
    }

    /**
     * Returns the time limit of the ticks that run now, which the {@link TickWatch} of the client applies. Can be called on any thread.
     *
     * @return the limit in milliseconds, or {@link SimulationAdvance#NO_TIME_LIMIT}
     */
    @Override
    public long getTickTimeLimit() {
        return SimulationAdvance.NO_TIME_LIMIT;
    }

    /**
     * Returns how the frame loop waits after the frame that ended.
     *
     * @param minimized {@code true} if the window is minimized and has no framebuffer, {@code false} otherwise
     * @return the wait
     */
    @Override
    public @NotNull Wait getWait(boolean minimized) {
        return minimized ? Wait.EVENTS : Wait.FRAME_LIMIT;
    }


    /**
     * Prepares the driver before the first scene is created.
     */
    @Override
    public void start() {
    }

    /**
     * Opens the script console after the first scene was created and before it opens. Does nothing for a driver without a console.
     */
    @Override
    public void openConsole() {
    }

    /**
     * Begins a frame and sets the client time.
     *
     * @param hostTime          the time in milliseconds that the frame loop passes to the frame
     * @param framebufferWidth  the framebuffer width in pixels, {@code 0} while the window is minimized
     * @param framebufferHeight the framebuffer height in pixels, {@code 0} while the window is minimized
     */
    @Override
    public void beginFrame(long hostTime, int framebufferWidth, int framebufferHeight) {
        this.time = hostTime;
    }

    /**
     * Reads the time that stamps a button press of the window.
     *
     * @param inputClock the input clock of the client in milliseconds
     * @return the time in milliseconds
     */
    @Override
    public long readInputTime(@NotNull LongSupplier inputClock) {
        return inputClock.getAsLong();
    }

    /**
     * Tests whether an event of the window reaches the client. Must be called once for each event.
     *
     * @param event the event
     * @return {@code true} if the event reaches the client, {@code false} otherwise
     */
    @Override
    public boolean acceptWindowInput(@NotNull InputEvent event) {
        return true;
    }

    /**
     * Ends the update of the frame, after the scenes and the stage updated ({@link GameStage#endUpdate}).
     */
    @Override
    public void endUpdate() {
    }

    /**
     * Returns whether the frame is drawn. The result is valid between {@link #endUpdate()} and {@link #endFrame}.
     *
     * @param skipped {@code true} if a scene skipped the drawing ({@link SceneClient#skipFrame()}), {@code false} otherwise
     * @return {@code true} if the frame is drawn, {@code false} otherwise
     */
    @Override
    public boolean isFrameDrawn(boolean skipped) {
        return !skipped;
    }

    /**
     * Ends the frame.
     *
     * @param drawn {@code true} if the frame was drawn, {@code false} otherwise
     */
    @Override
    public void endFrame(boolean drawn) {
    }

    /**
     * Disposes resources. Called after the scenes closed.
     */
    @Override
    public void close() {
    }
}
