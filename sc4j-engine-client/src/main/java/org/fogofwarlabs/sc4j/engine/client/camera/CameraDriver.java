package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Moves the {@link Camera} of a game screen by the player's input: the camera part of the screen, which hands it the key events of its input
 * route, updates it at every interface tick ({@link #updateTick}, for a camera that moves a fixed step per tick) and at every frame
 * ({@link #update}, for a camera that moves by the elapsed time) with the pointer's position, asks it the edge the pointer scrolls toward (for the
 * scroll cursors) and registers its slash commands. The engine default is the {@link StandardCameraDriver} (scroll keys and screen edges at a
 * {@link ScrollRate}); a game whose camera moves by rules of its own supplies its own driver over the screen's camera.
 */
public interface CameraDriver {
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
     * Takes a key event of the screen's input route, for example a scroll key held or released.
     *
     * @param event the event
     * @return {@code true} if the driver used the event, {@code false} otherwise
     */
    boolean handleKey(@NotNull InputEvent event);

    /**
     * Moves the camera for one interface tick, for a camera that moves a fixed step per tick: the screen calls it once for each interface tick
     * due before the frame's update ({@link #update}). By default it moves nothing.
     *
     * @param pointerX the logical column of the pointer, negative without pointer
     * @param pointerY the logical row of the pointer
     * @param dragging whether a drag runs, which pauses the edge scroll
     */
    default void updateTick(float pointerX, float pointerY, boolean dragging) {
    }

    /**
     * Moves the camera for the time since the last frame, for example while scroll keys are held or the pointer rests at a screen edge.
     *
     * @param milliseconds the time since the last frame
     * @param pointerX     the logical column of the pointer, negative without pointer
     * @param pointerY     the logical row of the pointer
     * @param dragging     whether a drag runs, which pauses the edge scroll
     */
    void update(long milliseconds, float pointerX, float pointerY, boolean dragging);

    /**
     * Registers the camera's slash commands in a registry.
     *
     * @param registry the registry of the client's commands
     */
    void registerCommands(@NotNull ConsoleCommandRegistry registry);
}
