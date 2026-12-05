package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.pick.SelectionBox;
import org.fogofwarlabs.sc4j.engine.client.world.pick.WorldPicker;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.function.Predicate;

/**
 * Keeps the local player's selection of a game screen, the engine default {@link ScreenSelection}: the {@link OrderedSelection} the client's own
 * input changes, the {@link WorldPicker} that finds units and targets under the pointer through the camera, and the {@link SelectionBox} that
 * selects by press or drag. The selection holds any number of units until the game sets a capacity ({@link GameScreen#setSelectionCapacity},
 * {@link OrderedSelection#setCapacity}). At every update it drops selected units that left the game (dying or removed, {@link Unit#isInGame()})
 * or the map, or that the local player no longer sees ({@link #update}).
 */
public final class StandardScreenSelection implements ScreenSelection {
    private final @NotNull GameView view;

    private final @NotNull OrderedSelection selection;
    private final @NotNull WorldPicker picker;
    private final @NotNull SelectionBox box;

    private final @NotNull Predicate<@NotNull Unit> keptUnits;

    /**
     * Creates a {@link StandardScreenSelection} instance with an empty selection of {@link OrderedSelection#UNBOUNDED_CAPACITY}.
     *
     * @param view    the game view
     * @param camera  the camera of the world view
     * @param capture the pointer capture of the client's layer stack, which holds the selection box's drag
     */
    public StandardScreenSelection(@NotNull GameView view, @NotNull Camera camera, @NotNull PointerCapture capture) {
        this.view = view;

        this.selection = new OrderedSelection(OrderedSelection.UNBOUNDED_CAPACITY);
        this.picker    = new WorldPicker(view, camera);
        this.box       = new SelectionBox(view, this.picker, this.selection, capture);

        this.keptUnits = this::isKept;
    }

    /**
     * @return the local player's selection, which the client's own input changes
     */
    @Override
    public @NotNull OrderedSelection getSelection() {
        return this.selection;
    }

    /**
     * @return the picker of units and targets under the pointer
     */
    @Override
    public @NotNull WorldPicker getPicker() {
        return this.picker;
    }

    /**
     * @return the selection box, the selection drag, which pauses the edge scroll while it runs
     */
    @Override
    public @NotNull SelectionBox getDrag() {
        return this.box;
    }


    /**
     * Takes an input event of the screen's input route: the selection box's press, drag and release.
     *
     * @param event the event
     * @return {@code true} if the selection box used the event, {@code false} otherwise
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        return this.box.handleInput(event);
    }

    /**
     * Ends the selection box's running press or drag without selecting, for example when an issued action took the press.
     */
    @Override
    public void cancelDrag() {
        this.box.cancel();
    }

    /**
     * Drops the selected units that left the game or the map, or that the local player no longer sees.
     */
    @Override
    public void update() {
        this.selection.retain(this.keptUnits);
    }

    private boolean isKept(@NotNull Unit unit) {
        UnitView unitView = this.view.getUnitView(unit);
        Player player = this.view.getLocalPlayer();

        return unit.isInGame() && unitView.isPlaced() && (player == null || this.view.isUnitVisible(player, unit));
    }
}
