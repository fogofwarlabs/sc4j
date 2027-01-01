package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.engine.client.camera.scripted.SteppedScrollRate;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBinding;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Scrolls a screen's camera through a {@link CameraScroll} while bound scroll keys are held or the pointer rests at a screen edge; the engine
 * default {@link CameraDriver}. A {@link ContinuousScrollRate} scrolls at {@link #update} by the elapsed time, a {@link SteppedScrollRate} one
 * step at {@link #updateTick}. The edge scroll pauses while a drag runs.
 */
public class StandardCameraDriver implements CameraDriver {
    private static final @NotNull ScrollDirection @NotNull [] DIRECTIONS = ScrollDirection.values();

    /**
     * Creates the default scroll key bindings: the arrow keys, repeatable, with any modifiers.
     *
     * @return the created {@link KeyBindingTable} instance
     */
    public static @NotNull KeyBindingTable<ScrollDirection> createDefaultBindings() {
        KeyBindingTable<ScrollDirection> bindings = new KeyBindingTable<>(0);

        bindings.bind(Key.LEFT, 0, ScrollDirection.LEFT, true);
        bindings.bind(Key.RIGHT, 0, ScrollDirection.RIGHT, true);
        bindings.bind(Key.UP, 0, ScrollDirection.UP, true);
        bindings.bind(Key.DOWN, 0, ScrollDirection.DOWN, true);

        return bindings;
    }


    private final @NotNull Camera camera;
    private final @NotNull KeyBindingTable<ScrollDirection> bindings;
    private final @NotNull CameraScroll scroll;

    private final @Nullable ScrollDirection @NotNull [] keyDirections;
    private final int @NotNull [] heldCounts;

    /**
     * Creates a {@link StandardCameraDriver} instance with the default edge width and no key held.
     *
     * @param camera   the camera it moves
     * @param rate     the rate of the scroll by keys and screen edges
     * @param bindings the bindings of the scroll keys, read at every key event
     */
    public StandardCameraDriver(@NotNull Camera camera, @NotNull ScrollRate rate, @NotNull KeyBindingTable<ScrollDirection> bindings) {
        this.camera   = camera;
        this.bindings = bindings;
        this.scroll   = new CameraScroll(CameraScroll.DEFAULT_EDGE_WIDTH, rate);

        this.keyDirections = new ScrollDirection[Key.values().length];
        this.heldCounts    = new int[DIRECTIONS.length];
    }

    /**
     * @return the camera it moves
     */
    @Override
    public @NotNull Camera getCamera() {
        return this.camera;
    }

    /**
     * @return the bindings of the scroll keys
     */
    public @NotNull KeyBindingTable<ScrollDirection> getBindings() {
        return this.bindings;
    }

    /**
     * @return the rate of the scroll by keys and screen edges
     */
    public @NotNull ScrollRate getScrollRate() {
        return this.scroll.getRate();
    }

    /**
     * Sets the rate of the scroll by keys and screen edges and restarts the scroll's acceleration.
     *
     * @param rate the rate
     */
    public void setScrollRate(@NotNull ScrollRate rate) {
        this.scroll.setRate(rate);
    }

    /**
     * @return the scroll by keys and screen edges
     */
    public @NotNull CameraScroll getScroll() {
        return this.scroll;
    }

    /**
     * @return the horizontal direction of the edge the pointer scrolls the camera toward: {@code -1} left, {@code 1} right, else {@code 0}
     */
    @Override
    public int getScrollEdgeX() {
        return this.scroll.getEdgeX();
    }

    /**
     * @return the vertical direction of the edge the pointer scrolls the camera toward: {@code -1} up, {@code 1} down, else {@code 0}
     */
    @Override
    public int getScrollEdgeY() {
        return this.scroll.getEdgeY();
    }


    /**
     * Handles a key event of the screen's input route and records whether each bound scroll key is held.
     *
     * @param event the event
     * @return {@code true} if the event presses, repeats or releases a scroll key, {@code false} otherwise
     */
    @Override
    public boolean handleKey(@NotNull InputEvent event) {
        InputEvent.Type type = event.getType();

        if (type != InputEvent.Type.KEY_PRESSED && type != InputEvent.Type.KEY_REPEATED && type != InputEvent.Type.KEY_RELEASED) {
            return false;
        }

        int keyIndex = event.getKey().ordinal();
        ScrollDirection held = this.keyDirections[keyIndex];

        if (type == InputEvent.Type.KEY_RELEASED) {
            this.release(keyIndex);

            return held != null;
        }

        KeyBinding<ScrollDirection> binding = this.bindings.find(event);

        if (binding == null) {
            return held != null && type == InputEvent.Type.KEY_REPEATED;
        }

        this.release(keyIndex);
        this.keyDirections[keyIndex] = binding.getAction();
        this.heldCounts[binding.getAction().ordinal()]++;

        return true;
    }

    /**
     * Moves the camera for one interface tick: one step of a stepped rate. A continuous rate moves nothing here.
     *
     * @param pointerX the logical column of the pointer, negative without pointer
     * @param pointerY the logical row of the pointer
     * @param dragging whether a drag runs, which pauses the edge scroll
     */
    @Override
    public void updateTick(float pointerX, float pointerY, boolean dragging) {
        if (this.scroll.getRate().isStepped()) {
            this.updateScroll(0L, pointerX, pointerY, dragging);
        }
    }

    /**
     * Moves the camera for the time since the last frame at a continuous rate. A stepped rate moves nothing here.
     *
     * @param millis   the time since the last frame in milliseconds
     * @param pointerX the logical column of the pointer, negative without pointer
     * @param pointerY the logical row of the pointer
     * @param dragging whether a drag runs, which pauses the edge scroll
     */
    @Override
    public void update(long millis, float pointerX, float pointerY, boolean dragging) {
        if (!this.scroll.getRate().isStepped()) {
            this.updateScroll(millis, pointerX, pointerY, dragging);
        }
    }

    /**
     * Creates a {@link CameraCommands} instance for the camera and its scroll.
     *
     * @return the created {@link CameraCommands} instance
     */
    public @NotNull CameraCommands createCommands() {
        return new CameraCommands(this.camera, this.camera, this.scroll);
    }

    /**
     * Registers the camera's slash commands in a registry.
     *
     * @param registry the registry of the client's commands
     */
    @Override
    public void registerCommands(@NotNull ConsoleCommandRegistry registry) {
        this.createCommands().register(registry);
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the acceleration and the edge of the scroll. The held scroll keys stay as they are.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        return this.scroll.saveValues();
    }

    /**
     * Scrolls the camera for one update by the held keys and the pointer's edge.
     *
     * @param millis   the time of the update in milliseconds, for a continuous rate
     * @param pointerX the logical column of the pointer, negative without pointer
     * @param pointerY the logical row of the pointer
     * @param dragging whether a drag runs, which pauses the edge scroll
     */
    private void updateScroll(long millis, float pointerX, float pointerY, boolean dragging) {
        int horizontalKeys = 0;
        int verticalKeys = 0;

        for (ScrollDirection direction : DIRECTIONS) {
            if (this.heldCounts[direction.ordinal()] > 0) {
                horizontalKeys += direction.getHorizontal();
                verticalKeys += direction.getVertical();
            }
        }

        if (dragging) {
            this.scroll.clearEdge();
        }

        this.scroll.update(this.camera,
                           Integer.signum(horizontalKeys), Integer.signum(verticalKeys),
                           pointerX, pointerY,
                           pointerX >= 0 && !dragging,
                           this.camera.getScreenWidth(), this.camera.getScreenHeight(),
                           millis);
    }

    /**
     * Releases the direction a key holds, if any.
     *
     * @param keyIndex the ordinal of the key
     */
    private void release(int keyIndex) {
        ScrollDirection held = this.keyDirections[keyIndex];

        if (held == null) {
            return;
        }

        this.keyDirections[keyIndex] = null;
        this.heldCounts[held.ordinal()]--;
    }
}
