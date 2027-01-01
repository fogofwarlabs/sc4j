package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.engine.app.FrameDriver;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.engine.session.TickWatch;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Drives the frames of a client that an external program controls. It opens the control port, runs the requests and the operations of the program
 * at the start of each frame, and reads the client time from the {@link SimulationControl}, which holds and advances the shown game.
 * <p>
 * The {@link TickWatch} of the client requests the end of a tick that exceeds its time limit ({@link SimulationControl#getTickTimeLimit()}).
 * <p>
 * The frames of an advance are not drawn, except its last one and, while its tick is delayed by other participants of a network game, one frame in
 * each interval ({@link SimulationControl#isFrameDrawn()}). Window input reaches the client only while the client time follows the host time
 * ({@link WindowInputFilter}).
 */
@ApiStatus.Internal
public final class ControlledFrameDriver implements FrameDriver {
    private static final @NotNull String CLOSED_MESSAGE = "The client closed.";
    /**
     * The time that a tick of a network game is delayed before the frame loop waits between two frames.
     */
    private static final long DELAY_NANOS = TimeUnit.MILLISECONDS.toNanos(5);

    /**
     * Sends the event {@code Game.stopIgnored} for a tick that did not end after the request.
     */
    private final class StopListener implements TickWatch.Listener {
        /**
         * Called once for a tick that did not end after the watch requested it.
         *
         * @param tick   the tick
         * @param millis the time that the tick has run in milliseconds
         */
        @Override
        public void onStopIgnored(int tick, long millis) {
            ControlledFrameDriver.this.gameDomain.sendStopIgnored(tick, millis);
        }
    }

    private final @NotNull SceneClient client;
    private final int port;

    private final @NotNull ScriptInspector inspector;
    private final @NotNull ControlConsole console;

    private final @NotNull SimulationControl simulation;

    private final @NotNull ControlOperations operations;
    private final @NotNull ControlInput input;
    private final @NotNull FramePictures pictures;

    private final @NotNull GameDomain gameDomain;

    private final @NotNull WindowInputFilter windowInputFilter;
    private final @NotNull ClientControl control;

    private long hostTime;

    private boolean tickDelayed;
    private long delayStartNanos;
    private boolean delayLong;

    /**
     * Creates a {@link ControlledFrameDriver} instance whose port is closed ({@link #start()}).
     *
     * @param client the client
     * @param port   the port, or {@code 0} for a free one
     */
    @ClosedToMods("Use SceneClient.findControl().")
    public ControlledFrameDriver(@NotNull SceneClient client, int port) {
        this.client = client;
        this.port   = port;

        this.inspector = new ScriptInspector(client.getRun().getContext().getManifest().getId(), client.getWork());
        this.console   = new ControlConsole(this.inspector, client.getWork());

        GameStage stage = client.getStage();

        this.simulation = new SimulationControl(stage);

        this.operations = new ControlOperations(this.simulation);
        this.input      = new ControlInput(client.getInjectedInput());
        this.pictures   = new FramePictures(client);

        GameEvents events = new GameEvents(stage, this.console);
        SavedStates states = new SavedStates(client.getInjectedInput());
        ControlledGame game = new ControlledGame(client, stage, this.simulation, events, states);
        PageDomain pageDomain = new PageDomain(this.inspector, this.operations, game, this.pictures);

        this.gameDomain = new GameDomain(this.inspector, this.console, this.operations, game, events);

        this.windowInputFilter = new WindowInputFilter(this.simulation);
        this.control           = new ClientControl(this.simulation, this.inspector, this.console);

        this.hostTime = 0L;

        this.tickDelayed     = false;
        this.delayStartNanos = 0L;
        this.delayLong       = false;

        stage.addListener(events);
        stage.addListener(states);

        // The presses of the control are paired apart from those of the window.
        client.getInjectedInput().separateDoublePresses();

        // Requests have no time limit.
        this.inspector.setRequestTimeout(null);
        this.inspector.addDomain(this.gameDomain);
        this.inspector.addDomain(pageDomain);
        this.inspector.addDomain(new InputDomain(this.inspector, this.operations, this.input));

        this.console.addApi(new ControlScript(this.inspector, pageDomain, this.operations, game, this.input));
    }

    /**
     * @return the control of the client, or {@code null} if the client has none
     */
    @Override
    public @NotNull ClientControl findControl() {
        return this.control;
    }

    /**
     * Returns the current client time. In a client with a control, a game that is shown within a frame can change it.
     *
     * @return the client time in milliseconds
     */
    @Override
    public long getTime() {
        return this.simulation.getTime(this.hostTime);
    }

    /**
     * Returns whether the client time is held. A held client time does not follow the host time.
     *
     * @return {@code true} if the client time is held, {@code false} otherwise
     */
    @Override
    public boolean isTimeHeld() {
        return this.simulation.isTimeHeld();
    }

    /**
     * Returns whether new window input reaches the client ({@link #acceptWindowInput}).
     *
     * @return {@code true} if window input is accepted, {@code false} otherwise
     */
    @Override
    public boolean isWindowInputAccepted() {
        return this.windowInputFilter.isOpen();
    }

    /**
     * Returns whether the client may clip and move the pointer of the window ({@link SceneClient#canClipPointer()}).
     *
     * @return {@code true} if the client may clip and move the pointer, {@code false} otherwise
     */
    @Override
    public boolean canClipPointer() {
        return false;
    }

    /**
     * Returns the time limit of the ticks that run now, which the {@link TickWatch} of the client applies. Can be called on any thread.
     *
     * @return the limit in milliseconds, or {@link SimulationAdvance#NO_TIME_LIMIT}
     */
    @Override
    public long getTickTimeLimit() {
        return this.simulation.getTickTimeLimit();
    }

    /**
     * Returns how the frame loop waits after the frame that ended.
     * <p>
     * The next frame starts immediately while an operation is pending or runs, except for an advance that is pending until a game is shown while the
     * window is minimized, and for an advance whose next tick has required the turns of other participants for several milliseconds
     * ({@link SimulationControl#isTickDelayed()}), after which the frame loop waits a short time. The frame loop waits for window events while the
     * client time is held and there is no operation.
     *
     * @param minimized {@code true} if the window is minimized and has no framebuffer, {@code false} otherwise
     * @return the wait
     */
    @Override
    public @NotNull Wait getWait(boolean minimized) {
        if (this.operations.isBusy()) {
            if (this.delayLong) {
                return Wait.SHORT;
            }

            return minimized && this.isGameAwaited() ? Wait.EVENTS : Wait.NONE;
        }

        return minimized || this.simulation.isTimeHeld() ? Wait.EVENTS : Wait.FRAME_LIMIT;
    }

    private boolean isGameAwaited() {
        SimulationAdvance advance = this.simulation.findAdvance();

        return advance != null && advance.findStop() == null && this.simulation.getState() == SimulationControl.State.LOADING;
    }


    /**
     * Prepares the driver before the first scene is created.
     * <p>
     * Opens the control port and adds the listener of the ticks that do not end.
     *
     * @throws IOException if a port that the driver needs cannot be opened
     */
    @Override
    public void start() throws IOException {
        try {
            this.inspector.start(this.port);
        } catch (IOException exception) {
            throw Exceptions.newIOException(exception, "The control port {0} cannot be opened: {1}", String.valueOf(this.port),
                                            exception.getMessage());
        }

        this.client.getTickWatch().addListener(new StopListener());
    }

    /**
     * Opens the script console after the first scene was created and before it opens. Does nothing for a driver without a console.
     * <p>
     * If the script runtime is not available, a warning is logged and no console opens.
     *
     * @throws ModException if a prelude of the console fails
     */
    @Override
    public void openConsole() throws ModException {
        this.console.open();
    }

    /**
     * Begins a frame and sets the client time.
     * <p>
     * Runs the requests and starts the operations before the client time is set, and sends the pending events after it.
     *
     * @param hostTime          the time in milliseconds that the frame loop passes to the frame
     * @param framebufferWidth  the framebuffer width in pixels, {@code 0} while the window is minimized
     * @param framebufferHeight the framebuffer height in pixels, {@code 0} while the window is minimized
     */
    @Override
    public void beginFrame(long hostTime, int framebufferWidth, int framebufferHeight) {
        this.hostTime = hostTime;
        this.pictures.setSize(framebufferWidth, framebufferHeight);

        // Releases the injected keys and buttons while no program is connected.
        if (!this.inspector.isConnected()) {
            this.input.releaseHeld();
        }

        this.operations.beginFrame();
        this.inspector.runRequests();
        this.operations.run();
        this.cancelOnQuit();

        this.simulation.beginFrame(hostTime);
        this.gameDomain.sendEvents();
    }

    /**
     * Reads the time that stamps a button press of the window.
     *
     * @param inputClock the input clock of the client in milliseconds
     * @return the time in milliseconds
     */
    @Override
    public long readInputTime(@NotNull LongSupplier inputClock) {
        return this.getTime();
    }

    /**
     * Tests whether an event of the window reaches the client. Must be called once for each event.
     *
     * @param event the event
     * @return {@code true} if the event reaches the client, {@code false} otherwise
     */
    @Override
    public boolean acceptWindowInput(@NotNull InputEvent event) {
        return this.windowInputFilter.accept(event);
    }

    /**
     * Ends the update of the frame, after the scenes and the stage updated ({@link GameStage#endUpdate}).
     * <p>
     * Sends the pending events before the condition of an advance is evaluated.
     */
    @Override
    public void endUpdate() {
        this.gameDomain.sendEvents();
        this.simulation.endUpdate();
        this.cancelOnQuit();
        this.measureDelay();
    }

    /**
     * Returns whether the frame is drawn. The result is valid between {@link #endUpdate()} and {@link #endFrame}.
     * <p>
     * A frame that {@link SimulationControl#isFrameDrawn()} excludes is not drawn, also if a picture is pending. Of the other frames, the one in
     * which an advance stopped, those of a delayed tick ({@link SimulationControl#isTickDelayed()}) and those that a picture requires are drawn
     * although a scene skipped them.
     *
     * @param skipped {@code true} if a scene skipped the drawing ({@link SceneClient#skipFrame()}), {@code false} otherwise
     * @return {@code true} if the frame is drawn, {@code false} otherwise
     */
    @Override
    public boolean isFrameDrawn(boolean skipped) {
        SimulationAdvance advance = this.simulation.findAdvance();
        boolean advanceStopped = advance != null && advance.findStop() != null;
        boolean skippable = !advanceStopped && !this.simulation.isTickDelayed() && !this.operations.isDrawRequired();

        return this.simulation.isFrameDrawn() && !(skipped && skippable);
    }

    /**
     * Ends the frame.
     * <p>
     * Sends the pending events and answers the operations that are done.
     *
     * @param drawn {@code true} if the frame was drawn, {@code false} otherwise
     */
    @Override
    public void endFrame(boolean drawn) {
        this.simulation.endFrame();
        this.gameDomain.sendEvents();
        this.operations.endFrame(drawn);
    }

    /**
     * Disposes resources. Called after the scenes closed.
     * <p>
     * Sends the pending events, answers the operations with an error, closes the script console, sends the queued messages to the connections and
     * closes the port.
     */
    @Override
    public void close() {
        this.gameDomain.sendEvents();
        this.operations.failAll(CLOSED_MESSAGE);

        this.console.close();
        this.inspector.stop();
    }

    /**
     * Measures how long the tick of an advance is delayed by other participants.
     */
    private void measureDelay() {
        boolean delayed = this.simulation.isTickDelayed();
        long now = System.nanoTime();

        if (delayed && !this.tickDelayed) {
            this.delayStartNanos = now;
        }

        this.tickDelayed = delayed;
        this.delayLong   = delayed && now - this.delayStartNanos >= DELAY_NANOS;
    }

    private void cancelOnQuit() {
        if (this.client.isQuitRequested()) {
            this.operations.cancelAdvance();
        }
    }
}
