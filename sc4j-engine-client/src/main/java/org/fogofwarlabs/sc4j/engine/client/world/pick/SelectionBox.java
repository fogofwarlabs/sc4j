package org.fogofwarlabs.sc4j.engine.client.world.pick;

import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.command.SelectionFilter;
import org.fogofwarlabs.sc4j.engine.client.command.SelectionRules;
import org.fogofwarlabs.sc4j.engine.client.command.StandardSelectionRules;
import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Engine default {@link SelectionDrag}: selects units with the pointer in the world view by a game's {@link SelectionRules} through a
 * {@link SelectionFilter} of the selection's capacity, by default with the {@link StandardSelectionRules} and the engine filter:
 * <ul>
 * <li>a left click selects the listed unit the player sees there alone; with Shift held it removes a selected unit or merges it into the
 * selection;</li>
 * <li>a double press selects the clicked unit, then the shown units of its kind ({@link SelectionFilter#filterType});</li>
 * <li>a left drag beyond {@link #DRAG_DISTANCE} pixels draws a box; on release the filter chooses from the units that overlap it
 * ({@link SelectionFilter#filterBox}) and Shift held merges them into the selection; a box without such units keeps the selection.</li>
 * </ul>
 * Each unit stands for its main unit. A left press begins the box's drag in the {@link PointerCapture}; cancelling the capture drops the box
 * without selecting. The drag keeps the pointer in the world view. The box edges are in logical units. A unit overlaps the box when the screen
 * box of its footprint outline does.
 */
public final class SelectionBox implements SelectionDrag {
    /**
     * The pointer distance in logical units from which a left press becomes a box.
     */
    public static final float DRAG_DISTANCE = 4;

    /**
     * Follows the pointer from the left press and selects on the left release.
     */
    private final class BoxDrag implements PointerDrag {
        /**
         * Returns the rectangle the pointer stays in while the drag runs: the world view.
         *
         * @return the rectangle in the coordinates of {@link #move}
         */
        @Override
        public @NotNull PointerClip findClip() {
            return PointerClip.of(0, 0, SelectionBox.this.picker.getScreenWidth(), SelectionBox.this.picker.getScreenHeight());
        }


        /**
         * Follows a pointer move while the drag runs: moves the box's end to the pointer; from {@link #DRAG_DISTANCE} pixels on, the press is
         * a box.
         *
         * @param x the pointer column
         * @param y the pointer row
         */
        @Override
        public void move(float x, float y) {
            SelectionBox.this.moveEnd(x, y);
        }

        /**
         * Takes a button release while the drag runs: the left release selects by the box, or by the pressed point if the press never became a
         * box, and ends the drag.
         *
         * @param event the button release
         * @return {@code true} if the release ended the drag, {@code false} if the drag goes on
         */
        @Override
        public boolean release(@NotNull InputEvent event) {
            if (event.findButton() != PointerButton.LEFT) {
                return false;
            }

            SelectionBox.this.select(event.isModifierDown(KeyModifier.SHIFT));

            return true;
        }

        /**
         * Drops the drag without its release action: the box closes without selecting.
         */
        @Override
        public void cancel() {
            SelectionBox.this.dragging = false;
        }
    }


    private final @NotNull GameView view;
    private final @NotNull WorldPicker picker;
    private final @NotNull OrderedSelection selection;
    private final @NotNull PointerCapture capture;
    private final @NotNull SelectionRules<Unit> rules;
    private final SelectionFilter.@NotNull Factory<Unit> filterFactory;

    private final @NotNull List<@NotNull Unit> found;
    private final float @NotNull [] corners;

    private final @NotNull BoxDrag drag;

    private @NotNull SelectionFilter<Unit> filter;

    private boolean dragging;
    private float startX;
    private float startY;
    private float endX;
    private float endY;

    /**
     * Creates a {@link SelectionBox} instance that selects by the {@link StandardSelectionRules}.
     *
     * @param view      the game view
     * @param picker    the picker of the world view, which converts positions in logical units to the world
     * @param selection the local player's selection
     * @param capture   the client's pointer capture, which holds the box's drag
     */
    public SelectionBox(@NotNull GameView view, @NotNull WorldPicker picker, @NotNull OrderedSelection selection, @NotNull PointerCapture capture) {
        this(view, picker, selection, capture, new StandardSelectionRules(view));
    }

    /**
     * Creates a {@link SelectionBox} instance that selects through the engine {@link SelectionFilter}.
     *
     * @param view      the game view
     * @param picker    the picker of the world view, which converts positions in logical units to the world
     * @param selection the local player's selection
     * @param capture   the client's pointer capture, which holds the box's drag
     * @param rules     the selection rules of the game
     */
    public SelectionBox(@NotNull GameView view, @NotNull WorldPicker picker, @NotNull OrderedSelection selection, @NotNull PointerCapture capture,
                        @NotNull SelectionRules<Unit> rules) {
        this(view, picker, selection, capture, rules, SelectionFilter::new);
    }

    /**
     * Creates a {@link SelectionBox} instance.
     *
     * @param view          the game view
     * @param picker        the picker of the world view, which converts positions in logical units to the world
     * @param selection     the local player's selection
     * @param capture       the client's pointer capture, which holds the box's drag
     * @param rules         the selection rules of the game
     * @param filterFactory the factory of the filter, called again with the selection's new capacity after it changed
     */
    public SelectionBox(@NotNull GameView view, @NotNull WorldPicker picker, @NotNull OrderedSelection selection, @NotNull PointerCapture capture,
                        @NotNull SelectionRules<Unit> rules, SelectionFilter.@NotNull Factory<Unit> filterFactory) {
        this.view          = view;
        this.picker        = picker;
        this.selection     = selection;
        this.capture       = capture;
        this.rules         = rules;
        this.filterFactory = filterFactory;

        this.found   = new ArrayList<>();
        this.corners = new float[WorldProjection.OUTLINE_LENGTH];

        this.drag = new BoxDrag();

        this.filter = filterFactory.create(selection.getCapacity(), rules);

        this.dragging = false;
        this.startX   = 0;
        this.startY   = 0;
        this.endX     = 0;
        this.endY     = 0;
    }

    /**
     * @return {@code true} if a left press holds the pointer capture, as a box or not yet, {@code false} otherwise
     */
    public boolean isPressed() {
        return this.capture.findDrag() == this.drag;
    }

    /**
     * @return {@code true} if a box is being dragged, {@code false} otherwise
     */
    @Override
    public boolean isDragging() {
        return this.dragging && this.isPressed();
    }

    /**
     * @return the logical column of the box's left edge
     */
    @Override
    public float getLeft() {
        return Math.min(this.startX, this.endX);
    }

    /**
     * @return the logical row of the box's top edge
     */
    @Override
    public float getTop() {
        return Math.min(this.startY, this.endY);
    }

    /**
     * @return the logical column of the box's right edge
     */
    @Override
    public float getRight() {
        return Math.max(this.startX, this.endX);
    }

    /**
     * @return the logical row of the box's bottom edge
     */
    @Override
    public float getBottom() {
        return Math.max(this.startY, this.endY);
    }


    /**
     * Handles an input event: a left press in the world view begins the box's drag in the pointer capture; a double press selects the clicked
     * unit's kind at once.
     *
     * @param event the event
     * @return {@code true} if the event is a left press in the world view, {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        if (event.getType() != InputEvent.Type.BUTTON_PRESSED || event.findButton() != PointerButton.LEFT ||
            !this.picker.contains(event.getX(), event.getY())) {
            return false;
        }

        if (event.isDoublePress()) {
            this.selectType(event.getX(), event.getY());

            return true;
        }

        this.capture.begin(this.drag);

        this.dragging = false;
        this.startX   = event.getX();
        this.startY   = event.getY();
        this.endX     = event.getX();
        this.endY     = event.getY();

        return true;
    }

    /**
     * Drops a pressed or dragged box without selecting: cancels the pointer capture while the box's drag holds it.
     */
    public void cancel() {
        if (this.isPressed()) {
            this.capture.cancel();
        }
    }

    private void moveEnd(float x, float y) {
        this.endX     = x;
        this.endY     = y;
        this.dragging = this.dragging || Math.abs(this.endX - this.startX) >= DRAG_DISTANCE || Math.abs(this.endY - this.startY) >= DRAG_DISTANCE;
    }

    private void select(boolean adding) {
        if (this.dragging) {
            this.selectBox(adding);
        } else {
            this.selectPoint(this.startX, this.startY, adding);
        }

        this.dragging = false;
    }

    private void selectPoint(float x, float y, boolean toggling) {
        Unit unit = this.findListedUnit(x, y);

        if (unit == null) {
            if (!toggling) {
                this.selection.clear();
            }

            return;
        }

        if (!toggling || this.selection.isEmpty()) {
            this.selection.select(unit);

            return;
        }

        if (!this.selection.remove(unit)) {
            this.selection.select(this.findFilter().merge(List.copyOf(this.selection.getUnits()), List.of(unit)));
        }
    }

    private void selectBox(boolean adding) {
        this.findShownUnits(this.getLeft(), this.getTop(), this.getRight(), this.getBottom());

        List<Unit> chosen = this.findFilter().filterBox(this.found);

        if (chosen.isEmpty()) {
            return;
        }

        if (adding && !this.selection.isEmpty()) {
            this.selection.select(this.findFilter().merge(List.copyOf(this.selection.getUnits()), chosen));
        } else {
            this.selection.select(chosen);
        }
    }

    private void selectType(float x, float y) {
        Unit unit = this.findListedUnit(x, y);

        if (unit == null) {
            return;
        }

        this.findShownUnits(0, 0, this.picker.getScreenWidth() - 1, this.picker.getScreenHeight() - 1);
        this.selection.select(this.findFilter().filterType(this.found, unit));
    }

    /**
     * Returns the filter of the selection's current capacity, created again after the capacity changed.
     */
    private @NotNull SelectionFilter<Unit> findFilter() {
        if (this.filter.getCapacity() != this.selection.getCapacity()) {
            this.filter = this.filterFactory.create(this.selection.getCapacity(), this.rules);
        }

        return this.filter;
    }

    /**
     * Finds the main unit of the unit the player sees at a position in logical units, if the rules list it.
     */
    private @Nullable Unit findListedUnit(float x, float y) {
        Unit picked = this.picker.pickUnit(x, y);
        Unit unit = picked != null ? this.rules.getMainUnit(picked) : null;

        return unit != null && this.rules.isListable(unit) ? unit : null;
    }

    /**
     * Collects into {@code found} the units shown in a rectangle in logical units, in the view's search order: the units of the world box around the
     * rectangle's four corners whose screen box of the footprint outline overlaps the rectangle.
     */
    private void findShownUnits(float left, float top, float right, float bottom) {
        int topLeftX = this.picker.toWorldX(left, top);
        int topLeftY = this.picker.toWorldY(left, top);
        int topRightX = this.picker.toWorldX(right, top);
        int topRightY = this.picker.toWorldY(right, top);
        int bottomRightX = this.picker.toWorldX(right, bottom);
        int bottomRightY = this.picker.toWorldY(right, bottom);
        int bottomLeftX = this.picker.toWorldX(left, bottom);
        int bottomLeftY = this.picker.toWorldY(left, bottom);

        this.found.clear();
        this.view.findUnits(Math.min(Math.min(topLeftX, topRightX), Math.min(bottomRightX, bottomLeftX)),
                            Math.min(Math.min(topLeftY, topRightY), Math.min(bottomRightY, bottomLeftY)),
                            Math.max(Math.max(topLeftX, topRightX), Math.max(bottomRightX, bottomLeftX)),
                            Math.max(Math.max(topLeftY, topRightY), Math.max(bottomRightY, bottomLeftY)),
                            this.found);
        this.found.removeIf(unit -> !this.isShownInside(this.view.getUnitView(unit), left, top, right, bottom));
    }

    private boolean isShownInside(@NotNull UnitView unitView, float left, float top, float right, float bottom) {
        this.picker.outlineOnScreen(unitView.getLeft(), unitView.getTop(), unitView.getRight() + 1, unitView.getBottom() + 1, this.corners);

        return QuadrilateralUtils.overlaps(this.corners, left, top, right, bottom);
    }
}
