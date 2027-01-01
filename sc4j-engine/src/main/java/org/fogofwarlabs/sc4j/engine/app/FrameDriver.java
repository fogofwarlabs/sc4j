package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.TickWatch;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.function.LongSupplier;

/**
 * Determines the client time of the frames of a {@link SceneClient}, whether window input reaches the client, whether a frame is drawn and how
 * the frame loop waits after it. A client in host time and a client that an external program controls have different drivers.
 * <p>
 * The client calls {@link #start()} and {@link #openConsole()} once. In each frame it calls, in this order, {@link #beginFrame},
 * {@link #endUpdate()}, {@link #isFrameDrawn} and {@link #endFrame}. All methods except {@link #getTickTimeLimit()} are called on the client
 * thread.
 */
@ApiStatus.Internal
public interface FrameDriver {
    /**
     * Names how the frame loop waits between two frames.
     */
    enum Wait {
        /**
         * The next frame starts immediately.
         */
        NONE,
        /**
         * The next frame starts after about a millisecond. The frame limit of the display does not apply.
         */
        SHORT,
        /**
         * The frame loop waits a short time for window events. The frame limit of the display applies too.
         */
        EVENTS,
        /**
         * The frame loop follows the frame limit of the display.
         */
        FRAME_LIMIT
    }

    /**
     * @return the control of the client, or {@code null} if the client has none
     */
    @Nullable ClientControl findControl();

    /**
     * Returns the current client time. In a client with a control, a game that is shown within a frame can change it.
     *
     * @return the client time in milliseconds
     */
    long getTime();

    /**
     * Returns whether the client time is held. A held client time does not follow the host time.
     *
     * @return {@code true} if the client time is held, {@code false} otherwise
     */
    boolean isTimeHeld();

    /**
     * Returns whether new window input reaches the client ({@link #acceptWindowInput}).
     *
     * @return {@code true} if window input is accepted, {@code false} otherwise
     */
    boolean isWindowInputAccepted();

    /**
     * Returns whether the client may clip and move the pointer of the window ({@link SceneClient#canClipPointer()}).
     *
     * @return {@code true} if the client may clip and move the pointer, {@code false} otherwise
     */
    boolean canClipPointer();

    /**
     * Returns the time limit of the ticks that run now, which the {@link TickWatch} of the client applies. Can be called on any thread.
     *
     * @return the limit in milliseconds, or {@link SimulationAdvance#NO_TIME_LIMIT}
     */
    long getTickTimeLimit();

    /**
     * Returns how the frame loop waits after the frame that ended.
     *
     * @param minimized {@code true} if the window is minimized and has no framebuffer, {@code false} otherwise
     * @return the wait
     */
    @NotNull Wait getWait(boolean minimized);


    /**
     * Prepares the driver before the first scene is created.
     *
     * @throws IOException if a port that the driver needs cannot be opened
     */
    void start() throws IOException;

    /**
     * Opens the script console after the first scene was created and before it opens. Does nothing for a driver without a console.
     *
     * @throws ModException if a prelude of the console fails
     */
    void openConsole() throws ModException;

    /**
     * Begins a frame and sets the client time.
     *
     * @param hostTime          the time in milliseconds that the frame loop passes to the frame
     * @param framebufferWidth  the framebuffer width in pixels, {@code 0} while the window is minimized
     * @param framebufferHeight the framebuffer height in pixels, {@code 0} while the window is minimized
     */
    void beginFrame(long hostTime, int framebufferWidth, int framebufferHeight);

    /**
     * Reads the time that stamps a button press of the window.
     *
     * @param inputClock the input clock of the client in milliseconds
     * @return the time in milliseconds
     */
    long readInputTime(@NotNull LongSupplier inputClock);

    /**
     * Tests whether an event of the window reaches the client. Must be called once for each event.
     *
     * @param event the event
     * @return {@code true} if the event reaches the client, {@code false} otherwise
     */
    boolean acceptWindowInput(@NotNull InputEvent event);

    /**
     * Ends the update of the frame, after the scenes and the stage updated ({@link GameStage#endUpdate}).
     */
    void endUpdate();

    /**
     * Returns whether the frame is drawn. The result is valid between {@link #endUpdate()} and {@link #endFrame}.
     *
     * @param skipped {@code true} if a scene skipped the drawing ({@link SceneClient#skipFrame()}), {@code false} otherwise
     * @return {@code true} if the frame is drawn, {@code false} otherwise
     */
    boolean isFrameDrawn(boolean skipped);

    /**
     * Ends the frame.
     *
     * @param drawn {@code true} if the frame was drawn, {@code false} otherwise
     */
    void endFrame(boolean drawn);

    /**
     * Disposes resources. Called after the scenes closed.
     */
    void close();
}
