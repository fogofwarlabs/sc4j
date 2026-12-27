package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.model.ListModel;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Lists texts to select one from ({@link ListWidget}), one entry per row.
 * <p>
 * Its look is the theme's {@link #SKIN}.
 */
public class ListBox extends ListWidget<String> {
    /**
     * The look of lists.
     */
    public static final @NotNull StyleKey<WidgetSkin<ListBox>> SKIN = StyleKey.of("list-box-skin", ListBox::drawPlain);
    /**
     * The least distance of a list's texts from its edges; a larger field padding wins.
     */
    public static final @NotNull StyleKey<Float> TEXT_INSET = StyleKey.of("list-box-text-inset", 3f);

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull ListBox list, float x, float y) {
        Font font = theme.get(FONT);
        ListModel<String> model = list.getModel();
        int color = theme.getColor(list.isEnabled() ? TEXT_COLOR : DISABLED_TEXT_COLOR);
        float inset = FieldSkinUtils.getInset(theme, theme.getSize(TEXT_INSET));
        int firstRow = model.getFirstRow();
        int lastRow = Math.min(model.getCount(), firstRow + list.getVisibleRowCount());
        float rowHeight = FieldSkinUtils.getRowHeight(theme);

        FieldSkinUtils.drawBackground(canvas, theme, x, y, list.getWidth(), list.getHeight());

        for (int row = firstRow; row < lastRow; row++) {
            float rowTop = y + (row - firstRow) * rowHeight;

            if (row == model.getSelection()) {
                FieldSkinUtils.drawSelection(canvas, theme, x, rowTop, list.getWidth(), rowHeight);
            }

            font.draw(canvas, model.getItem(row), x + inset, rowTop, color);
        }

        FieldSkinUtils.drawOutline(canvas, theme, x, y, list.getWidth(), list.getHeight(), list.isFocused());
    }


    /**
     * Creates an empty {@link ListBox} instance.
     */
    public ListBox() {
    }

    /**
     * @return the height of one row in the list's theme ({@link FieldSkinUtils#getRowHeight(Theme)})
     */
    @Override
    public final float getRowHeight() {
        return FieldSkinUtils.getRowHeight(this.getTheme());
    }

    /**
     * @return the entries in order, unmodifiable
     */
    public final @NotNull List<String> getEntries() {
        return this.getModel().getItems();
    }

    /**
     * Sets the entries and clears the selection.
     *
     * @param entries the entries in order, copied
     */
    public final void setEntries(@NotNull List<String> entries) {
        this.getModel().setItems(entries);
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
}
