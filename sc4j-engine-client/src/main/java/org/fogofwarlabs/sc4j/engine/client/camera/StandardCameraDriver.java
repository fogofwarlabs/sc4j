package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.engine.client.camera.scripted.SteppedScrollRate;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBinding;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Moves a screen's camera by the player's input, the engine default {@link CameraDriver}: the scroll keys held and the pointer at a screen edge,
 * through a {@link CameraScroll} at a {@link ScrollRate}. The keys are the bindings of a key table to {@link ScrollDirection}s
 * ({@link #createDefaultBindings}: the arrow keys, with any modifiers); the rate is continuous ({@link ContinuousScrollRate}), which scrolls at
 * every frame's update ({@link #update}) by the elapsed time, or stepped ({@link SteppedScrollRate}), which scrolls one step at every interface
 * tick ({@link #updateTick}) ({@link ScrollRate#isStepped}). It keeps which bound keys are held from their press and release events
 * ({@link #handleKey}); an edge scroll pauses while a drag (for example a selection box) runs. The camera's slash commands are
 * {@link CameraCommands} ({@link #createCommands}).
 */
public final class StandardCameraDriver implements CameraDriver {
    private static final @NotNull ScrollDirection @NotNull [] DIRECTIONS = ScrollDirection.values();

    /**
     * Creates the default scroll key bindings: the arrow keys, repeatable, whatever modifiers are held.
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
     * @param bindings the bindings of the scroll keys, kept and read at every key event, so a game rebinds them while it runs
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
     * Sets the rate of the scroll by keys and screen edges, for example a stepped rate whose table the game's scroll speed option chooses; the
     * scroll's acceleration starts over.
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
     * Keeps whether each bound scroll key is held, from its press and release events (a repeat of a held key holds it too).
     *
     * @param event the event
     * @return {@code true} if the event is one of a bound scroll key, {@code false} otherwise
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
     * Scrolls the camera one step of a stepped rate while scroll keys are held or the pointer rests at a screen edge; a continuous rate scrolls
     * at the frame's update instead.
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
     * Scrolls the camera of a continuous rate for the time since the last frame while scroll keys are held or the pointer rests at a screen edge;
     * a stepped rate scrolls at the interface ticks instead.
     *
     * @param milliseconds the time since the last frame
     * @param pointerX     the logical column of the pointer, negative without pointer
     * @param pointerY     the logical row of the pointer
     * @param dragging     whether a drag runs, which pauses the edge scroll
     */
    @Override
    public void update(long milliseconds, float pointerX, float pointerY, boolean dragging) {
        if (!this.scroll.getRate().isStepped()) {
            this.updateScroll(milliseconds, pointerX, pointerY, dragging);
        }
    }

    /**
     * Creates the camera's slash commands: the camera and camera scroll commands of {@link CameraCommands}.
     *
     * @return the created {@link CameraCommands} instance
     */
    public @NotNull CameraCommands createCommands() {
        return new CameraCommands(this.camera, this.scroll);
    }

    /**
     * Registers the camera's slash commands in a registry: the camera and camera scroll commands of {@link CameraCommands}.
     *
     * @param registry the registry of the client's commands
     */
    @Override
    public void registerCommands(@NotNull ConsoleCommandRegistry registry) {
        this.createCommands().register(registry);
    }

    /**
     * Scrolls the camera for one update of the scroll by the held keys and the pointer's edge.
     *
     * @param milliseconds the time of the update, for a continuous rate
     * @param pointerX     the logical column of the pointer, negative without pointer
     * @param pointerY     the logical row of the pointer
     * @param dragging     whether a drag runs, which pauses the edge scroll
     */
    private void updateScroll(long milliseconds, float pointerX, float pointerY, boolean dragging) {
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
                           milliseconds);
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
