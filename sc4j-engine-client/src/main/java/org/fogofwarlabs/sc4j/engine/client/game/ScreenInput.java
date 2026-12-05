package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.InputHandler;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Routes the input of a game screen: hands each event to its handlers in order until one takes it, and keeps the last pointer position for the
 * parts that follow the pointer (edge scrolling, the cursor, the placement footprint), the screen's default {@link ScreenPointer}. The game screen
 * fills the route with its parts; a game adds its own handler before or between them ({@link #addHandler}) without replacing the screen.
 */
public final class ScreenInput implements ScreenPointer {
    private final @NotNull List<@NotNull InputHandler> handlers;

    private float pointerX;
    private float pointerY;

    /**
     * Creates a {@link ScreenInput} instance without handlers and without pointer position.
     */
    public ScreenInput() {
        this.handlers = new ArrayList<>();

        this.pointerX = -1;
        this.pointerY = -1;
    }

    /**
     * @return the handlers in route order, a read-only list
     */
    public @NotNull List<@NotNull InputHandler> getHandlers() {
        return List.copyOf(this.handlers);
    }

    /**
     * @return the logical column of the last pointer move, {@code -1} before the first
     */
    @Override
    public float getPointerX() {
        return this.pointerX;
    }

    /**
     * @return the logical row of the last pointer move, {@code -1} before the first
     */
    @Override
    public float getPointerY() {
        return this.pointerY;
    }

    /**
     * @return {@code true} if a pointer move gave the route a position, {@code false} otherwise
     */
    public boolean hasPointer() {
        return this.pointerX >= 0;
    }

    /**
     * Adds a handler at the end of the route.
     *
     * @param handler the handler
     */
    public void addHandler(@NotNull InputHandler handler) {
        this.handlers.add(handler);
    }

    /**
     * Adds a handler at a position of the route, before the handler that held it.
     *
     * @param index   the position, {@code 0} for the first
     * @param handler the handler
     * @throws IndexOutOfBoundsException if the position is outside the route
     */
    public void addHandler(int index, @NotNull InputHandler handler) {
        this.handlers.add(index, handler);
    }

    /**
     * Handles an input event: a pointer move keeps its position, then the handlers take the event in route order until one takes it.
     *
     * @param event the event
     * @return {@code true} if a handler took the event, {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        if (event.getType() == InputEvent.Type.POINTER_MOVED) {
            this.pointerX = event.getX();
            this.pointerY = event.getY();
        }

        for (int index = 0; index < this.handlers.size(); index++) {
            if (this.handlers.get(index).handleInput(event)) {
                return true;
            }
        }

        return false;
    }
}
