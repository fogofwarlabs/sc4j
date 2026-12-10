package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.command.EditableSelection;
import org.fogofwarlabs.sc4j.engine.client.command.TargetPicker;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.world.pick.SelectionDrag;
import org.fogofwarlabs.sc4j.engine.client.world.pick.WorldPicker;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps the local player's selection of a game screen with its {@link TargetPicker} and {@link SelectionDrag}.
 * <p>
 * The screen hands it the input events of its route and calls {@link #update} at every frame. The engine default is
 * {@link StandardScreenSelection} with a {@link WorldPicker}.
 */
public interface ScreenSelection {
    /**
     * @return the local player's selection
     */
    @NotNull EditableSelection getSelection();

    /**
     * @return the picker of units and targets under the pointer
     */
    @NotNull TargetPicker getPicker();

    /**
     * @return the selection drag, which pauses the edge scroll while it runs
     */
    @NotNull SelectionDrag getDrag();


    /**
     * Handles an input event of the screen's input route.
     *
     * @param event the event
     * @return {@code true} if the selection used the event, {@code false} otherwise
     */
    boolean handleInput(@NotNull InputEvent event);

    /**
     * Ends the running selection press or drag without selecting.
     */
    void cancelDrag();

    /**
     * Updates the selection at a frame.
     */
    void update();
}
