package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.command.EditableSelection;
import org.fogofwarlabs.sc4j.engine.client.command.TargetPicker;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.world.pick.SelectionDrag;
import org.fogofwarlabs.sc4j.engine.client.world.pick.WorldPicker;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps the local player's selection of a game screen: the selection part of the screen. The screen reads the {@link EditableSelection} (the
 * command issuer's units, the selection notice, the command card) and the engine HUD's selection display reads it and asks it for changes; the
 * screen picks targets in the world through its {@link TargetPicker} (the engine default is the {@link WorldPicker}; a game whose world picks by
 * rules of its own supplies its picker), hands it the input events its route gives the selection, ends its drag when an issued action takes a
 * press, pauses the edge scroll while its {@link SelectionDrag} runs, which the engine selection layer outlines, and updates it at every frame. The
 * engine default is the {@link StandardScreenSelection}, changed by the client's own input; a game whose selection is game state supplies its own
 * part, which shows that state.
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
     * Takes an input event of the screen's input route, for example a press that selects or begins a selection drag.
     *
     * @param event the event
     * @return {@code true} if the selection used the event, {@code false} otherwise
     */
    boolean handleInput(@NotNull InputEvent event);

    /**
     * Ends the running selection press or drag without selecting, for example when an issued action took the press.
     */
    void cancelDrag();

    /**
     * Updates the selection at a frame, for example drops units that left the game or that the local player no longer sees.
     */
    void update();
}
