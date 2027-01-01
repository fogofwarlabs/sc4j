package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;

/**
 * Moves the {@link Camera} of a game screen by the player's input. The screen passes it its key events, updates it at every interface tick
 * ({@link #updateTick}) and every frame ({@link #update}) and reads the scroll edge for the scroll cursors. {@link StandardCameraDriver} is the
 * engine default.
 */
public interface CameraDriver extends StatePart {
    /**
     * @return the camera it moves
     */
    @NotNull Camera getCamera();

    /**
     * @return the horizontal direction of the edge the pointer scrolls the camera toward: {@code -1} left, {@code 1} right, else {@code 0}
     */
    int getScrollEdgeX();

    /**
     * @return the vertical direction of the edge the pointer scrolls the camera toward: {@code -1} up, {@code 1} down, else {@code 0}
     */
    int getScrollEdgeY();


    /**
     * Handles a key event of the screen's input route.
     *
     * @param event the event
     * @return {@code true} if the driver used the event, {@code false} otherwise
     */
    boolean handleKey(@NotNull InputEvent event);

    /**
     * Moves the camera for one interface tick. The screen calls it once for each due interface tick before {@link #update}. The default moves
     * nothing.
     *
     * @param pointerX the logical column of the pointer, negative without pointer
     * @param pointerY the logical row of the pointer
     * @param dragging whether a drag runs, which pauses the edge scroll
     */
    default void updateTick(float pointerX, float pointerY, boolean dragging) {
    }

    /**
     * Moves the camera for the time since the last frame.
     *
     * @param millis   the time since the last frame in milliseconds
     * @param pointerX the logical column of the pointer, negative without pointer
     * @param pointerY the logical row of the pointer
     * @param dragging whether a drag runs, which pauses the edge scroll
     */
    void update(long millis, float pointerX, float pointerY, boolean dragging);

    /**
     * Registers the camera's slash commands in a registry.
     *
     * @param registry the registry of the client's commands
     */
    void registerCommands(@NotNull ConsoleCommandRegistry registry);

    /**
     * Saves the current values, between two ticks.
     *
     * @return the saved values
     * @implSpec Saves nothing. A driver whose scroll accelerates or runs toward a target saves that scroll.
     */
    @Override
    default StatePart.@NotNull SavedValues saveValues() {
        return () -> {
        };
    }
}
