package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.model.ComboBoxModel;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Shows the selected entry of a {@link ComboBoxModel} and opens a list to select another: below itself, or above itself when the list does not
 * fit below on the layer's surface and there is more room above ({@link ComboBoxModel#isUpwardNeeded}). While the list is open it takes the
 * next press wherever it lands: a press on a row selects it, and the release closes the list. The row under the pointer is the hovered entry
 * ({@link #getHoveredEntry}). Up and Down move the selection, Enter opens or closes the list, and losing the focus closes it. User changes of
 * the selection are reported ({@link #reportChanged}).
 * <p>
 * Its look is the theme's {@link #SKIN}, the open list its overlay. The skin and the presses read the same list area ({@link #getListTop},
 * {@link #getListHeight}).
 */
public class ComboBox extends TextWidget {
    /**
     * The selection of a combo box without a selected entry.
     */
    public static final int NO_SELECTION = ComboBoxModel.NO_SELECTION;

    /**
     * The look of combo boxes.
     */
    public static final @NotNull StyleKey<WidgetSkin<ComboBox>> SKIN = StyleKey.of("combo-box-skin", new PlainSkin());
    /**
     * The least distance of a combo box's texts from its edges; a larger field padding wins.
     */
    public static final @NotNull StyleKey<Float> TEXT_INSET = StyleKey.of("combo-box-text-inset", 3f);

    /**
     * The half width of the drop-down arrow as a share of the box's height, the room the arrow takes in arrow half widths, and its line
     * thickness.
     */
    private static final float ARROW_SHARE = 0.16f;
    private static final float ARROW_ROOM = 3;
    private static final float ARROW_THICKNESS = 2;
    private static final float HALF = 2;

    /**
     * Draws combo boxes in the engine's plain look: a field with the selected entry and an arrow, and the open list with the hovered entry, else
     * the selected one, marked.
     */
    private static final class PlainSkin implements WidgetSkin<ComboBox> {
        /**
         * Draws the widget itself, without its children.
         *
         * @param canvas the canvas that draws, between its begin and end
         * @param theme  the theme the widget draws in
         * @param box    the widget
         * @param x      the widget's left edge on the canvas
         * @param y      the widget's top edge on the canvas
         */
        @Override
        public void draw(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull ComboBox box, float x, float y) {
            ComboBoxModel<String> model = box.model;
            String text = model.getSelection() == NO_SELECTION ? "" : model.getItem(model.getSelection());
            float width = box.getWidth();
            float height = box.getHeight();
            float inset = FieldSkinUtils.getInset(theme, theme.getSize(TEXT_INSET));
            float arrowSize = Math.max(height * ARROW_SHARE, 1);
            float arrowCenterX = x + width - inset - arrowSize;
            float arrowCenterY = y + height / HALF;
            float textWidth = width - 2 * inset - ARROW_ROOM * arrowSize;
            int color = box.getTextColor(theme);

            FieldSkinUtils.drawBackground(canvas, theme, x, y, width, height);

            canvas.setClip((int) (x + inset), (int) y, (int) textWidth, (int) height);
            box.drawText(canvas, theme, text, x + inset, y, textWidth, height, color);
            canvas.setClip(0, 0, -1, -1);

            canvas.drawLine(arrowCenterX - arrowSize, arrowCenterY - arrowSize / HALF, arrowCenterX, arrowCenterY + arrowSize / HALF,
                            ARROW_THICKNESS, color);
            canvas.drawLine(arrowCenterX, arrowCenterY + arrowSize / HALF, arrowCenterX + arrowSize, arrowCenterY - arrowSize / HALF,
                            ARROW_THICKNESS, color);

            FieldSkinUtils.drawOutline(canvas, theme, x, y, width, height, box.isFocused());
        }

        /**
         * Draws the open list.
         *
         * @param canvas the canvas that draws, between its begin and end
         * @param theme  the theme the widget draws in
         * @param box    the widget
         * @param x      the widget's left edge on the canvas
         * @param y      the widget's top edge on the canvas
         */
        @Override
        public void drawOverlay(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull ComboBox box, float x, float y) {
            ComboBoxModel<String> model = box.model;

            if (!model.isOpen()) {
                return;
            }

            Font font = theme.get(FONT);
            float rowHeight = FieldSkinUtils.getRowHeight(theme);
            float listTop = y + box.getListTop();
            float listHeight = box.getListHeight();
            float inset = FieldSkinUtils.getInset(theme, theme.getSize(TEXT_INSET));
            int marked = model.getHoveredItem() != NO_SELECTION ? model.getHoveredItem() : model.getSelection();

            canvas.fillRectangle(x, listTop, box.getWidth(), listHeight, theme.getColor(FILL_COLOR));
            FieldSkinUtils.drawBackground(canvas, theme, x, listTop, box.getWidth(), listHeight);

            for (int row = 0; row < model.getItemCount(); row++) {
                float rowTop = listTop + row * rowHeight;

                if (row == marked) {
                    FieldSkinUtils.drawSelection(canvas, theme, x, rowTop, box.getWidth(), rowHeight);
                }

                font.draw(canvas, model.getItem(row), x + inset, rowTop, theme.getColor(TEXT_COLOR));
            }

            FieldSkinUtils.drawFrame(canvas, x, listTop, box.getWidth(), listHeight, theme.getSize(FRAME_THICKNESS), theme.getColor(FRAME_COLOR));
        }
    }


    private final @NotNull ComboBoxModel<String> model;

    private boolean listPressed;
    private boolean selectionChanged;

    /**
     * Creates an empty, closed {@link ComboBox} instance.
     */
    public ComboBox() {
        super("");

        this.model = new ComboBoxModel<>();

        this.listPressed      = false;
        this.selectionChanged = false;
    }

    /**
     * @return the entries in order, unmodifiable
     */
    public final @NotNull List<String> getEntries() {
        return this.model.getItems();
    }

    /**
     * Sets the entries, clears the selection and closes the list.
     *
     * @param entries the entries in order, copied
     */
    public final void setEntries(@NotNull List<String> entries) {
        this.model.setItems(entries);
    }

    /**
     * @return the index of the selected entry, or {@link #NO_SELECTION}
     */
    public final int getSelection() {
        return this.model.getSelection();
    }

    /**
     * Sets the selected entry.
     *
     * @param selection the entry index, or {@link #NO_SELECTION}; an index that is not an entry's clears the selection
     */
    public final void setSelection(int selection) {
        this.model.select(selection);
    }

    /**
     * @return {@code true} if the list is open, {@code false} otherwise
     */
    public final boolean isOpen() {
        return this.model.isOpen();
    }

    /**
     * @return the index of the entry under the pointer in the open list, or {@link #NO_SELECTION}
     */
    public final int getHoveredEntry() {
        return this.model.getHoveredItem();
    }

    /**
     * @return the top edge of the open list relative to the box's top: the box's height below the box, minus the list's height above it
     */
    public final float getListTop() {
        return this.model.isUpward() ? -this.getListHeight() : this.getHeight();
    }

    /**
     * @return the height of the list: one theme row per entry ({@link FieldSkinUtils#getRowHeight})
     */
    public final float getListHeight() {
        return this.model.getItemCount() * FieldSkinUtils.getRowHeight(this.getTheme());
    }

    /**
     * @return {@code true} always: a combo box takes presses
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    /**
     * @return {@code true} always: a combo box takes the focus
     */
    @Override
    public boolean isFocusable() {
        return true;
    }

    /**
     * @return {@code true} if the list is open over the other widgets, {@code false} otherwise
     */
    @Override
    public boolean isOverlayOpen() {
        return this.model.isOpen();
    }


    /**
     * Checks whether a point is on the widget: on the box, or anywhere while the list is open.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the list is open or the point is inside the box, {@code false} otherwise
     */
    @Override
    public boolean contains(float x, float y) {
        return this.model.isOpen() || super.contains(x, y);
    }

    /**
     * Called when a left press goes to the widget: a press on the closed box opens the list; a press while the list is open chooses the row
     * under it ({@link ComboBoxModel#chooseItem}), if any.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always: the release reports what the press changed
     */
    @Override
    protected boolean onPressed(float x, float y) {
        this.listPressed      = this.model.isOpen();
        this.selectionChanged = false;

        if (this.listPressed) {
            this.selectionChanged = this.model.chooseItem(this.findEntry(x, y));

            if (this.selectionChanged) {
                this.reportChanged();
            }
        } else {
            this.openList();
        }

        return false;
    }

    /**
     * Called when the pointer moves over the widget: the row under the pointer becomes the hovered entry of the open list.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     */
    @Override
    protected void onPointerMoved(float x, float y) {
        this.model.setHoveredItem(this.findEntry(x, y));
    }

    /**
     * Called when the press of the widget is released, on the widget or elsewhere: the press of an open list closes it.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the widget (a press there would go to it), {@code false} if it lies elsewhere
     * @return {@code true} if the press selected another entry, {@code false} otherwise
     */
    @Override
    protected boolean onReleased(float x, float y, boolean inside) {
        if (this.listPressed) {
            this.model.setOpen(false);
        }

        return this.selectionChanged;
    }

    /**
     * Called when the layer drops the press of the widget without a release: the press of an open list closes it.
     */
    @Override
    protected void onPressCancelled() {
        if (this.listPressed) {
            this.model.setOpen(false);
        }
    }

    /**
     * Called when the widget loses the focus: closes the list.
     */
    @Override
    protected void onFocusLost() {
        this.model.setOpen(false);
    }

    /**
     * Activates the widget: opens or closes the list.
     *
     * @return {@code false} always: opening reports no change
     */
    @Override
    public boolean activate() {
        if (this.model.isOpen()) {
            this.model.setOpen(false);
        } else {
            this.openList();
        }

        return false;
    }

    /**
     * Takes a key while the widget has the focus: Up and Down clear the hovered entry and move the selection by one, from the
     * first entry without a selection.
     *
     * @param key the key
     * @return {@code true} if the widget used the key, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleKey(@NotNull UiKey key) {
        if (key != UiKey.UP && key != UiKey.DOWN) {
            return false;
        }

        int selection = this.model.getSelection();

        this.model.setHoveredItem(NO_SELECTION);
        this.model.step(key == UiKey.DOWN);

        if (this.model.getSelection() != selection) {
            this.reportChanged();
        }

        return true;
    }

    /**
     * Opens the list above the box if it does not fit below on the layer's surface and there is more room above, below the box otherwise.
     */
    private void openList() {
        UiLayer layer = this.findLayer();

        if (layer == null || layer.getSurfaceHeight() <= 0) {
            this.model.setOpen(true);

            return;
        }

        float listHeight = this.getListHeight();
        float roomAbove = layer.getY() + this.getTop();
        float roomBelow = layer.getSurfaceHeight() - roomAbove;

        this.model.setOpen(true, ComboBoxModel.isUpwardNeeded(this.getHeight(), listHeight, roomAbove, roomBelow));
    }

    private int findEntry(float x, float y) {
        return this.model.findItem(x, y - this.getListTop(), this.getWidth(), FieldSkinUtils.getRowHeight(this.getTheme()));
    }

    /**
     * Draws the widget itself through the theme's {@link #SKIN}.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        theme.get(SKIN).draw(canvas, theme, this, x, y);
    }

    /**
     * Draws the open list through the theme's {@link #SKIN}.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawOverlay(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        theme.get(SKIN).drawOverlay(canvas, theme, this, x, y);
    }
}
