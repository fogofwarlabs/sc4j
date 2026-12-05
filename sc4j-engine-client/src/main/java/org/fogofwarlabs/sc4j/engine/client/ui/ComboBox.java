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
 * Shows the selected entry and opens a list below itself to select another, on a {@link ComboBoxModel}: a press on the closed box opens the
 * list. While the list is open it takes the next press first, wherever it lands: a press on a row selects it, and the press's release closes
 * the list. Up and Down move the selection; Enter opens or closes the list, and losing the focus closes it. A selection the user moves is
 * reported ({@link #reportChanged}). Its look is the theme's {@link #SKIN}, the open list its overlay.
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

    private static final float TEXT_INSET = 3;

    /**
     * The half width of the drop-down arrow as a share of the box's height, the room the arrow takes in arrow half widths, and its line
     * thickness.
     */
    private static final float ARROW_SHARE = 0.16f;
    private static final float ARROW_ROOM = 3;
    private static final float ARROW_THICKNESS = 2;
    private static final float HALF = 2;

    /**
     * Draws combo boxes in the engine's plain look: a field with the selected entry and an arrow, and the open list below it.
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
            float inset = FieldSkinUtils.getInset(theme, TEXT_INSET);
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
         * Draws the open list below the box.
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
            float listTop = y + box.getHeight();
            float listHeight = model.getItemCount() * rowHeight;
            float inset = FieldSkinUtils.getInset(theme, TEXT_INSET);

            canvas.fillRectangle(x, listTop, box.getWidth(), listHeight, theme.getColor(FILL_COLOR));
            FieldSkinUtils.drawBackground(canvas, theme, x, listTop, box.getWidth(), listHeight);

            for (int row = 0; row < model.getItemCount(); row++) {
                float rowTop = listTop + row * rowHeight;

                if (row == model.getSelection()) {
                    FieldSkinUtils.drawSelection(canvas, theme, x, rowTop, box.getWidth(), rowHeight);
                }

                font.draw(canvas, model.getItem(row), x + inset, rowTop, theme.getColor(TEXT_COLOR));
            }

            canvas.drawRectangle(x, listTop, box.getWidth(), listHeight, theme.getSize(FRAME_THICKNESS), theme.getColor(FRAME_COLOR));
        }
    }


    private final @NotNull ComboBoxModel<String> model;

    private boolean listPressed;
    private boolean selectionChanged;

    /**
     * Creates an empty, closed {@link ComboBox} instance, the row height of its open list from its theme ({@link Widget#ROW_HEIGHT}).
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
     * Checks whether a point is on the widget: on the box, or anywhere while the list is open, which takes the next press first.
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
            int item = this.model.findItem(x, y - this.getHeight(), this.getWidth(), FieldSkinUtils.getRowHeight(this.getTheme()));

            this.selectionChanged = this.model.chooseItem(item);

            if (this.selectionChanged) {
                this.reportChanged();
            }
        } else {
            this.model.setOpen(true);
        }

        return false;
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
     * Called when the layer drops the press of the widget without a release: the press of an open list closes it, as its release would.
     */
    @Override
    protected void onPressCanceled() {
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
        this.model.setOpen(!this.model.isOpen());

        return false;
    }

    /**
     * Takes a key while the widget has the focus: Up and Down move the selection by one, from the first entry without a selection.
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

        this.model.step(key == UiKey.DOWN);

        if (this.model.getSelection() != selection) {
            this.reportChanged();
        }

        return true;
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
