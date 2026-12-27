package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.*;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Shows a row of tabs of equal width to select one: a press selects the tab under it, Left and Right move the selection by one, Home and End to
 * the ends. User changes of the selection are reported ({@link #reportChanged}), and every change of the selection is told to the bar
 * ({@link #onSelectionChanged}).
 * <p>
 * Its look is the theme's {@link #SKIN}; the plain skin draws each tab as the boxes of {@link #STYLE} in the tab's state (the selected box for
 * the selected tab), else in the fill, selection and frame colours, with its title centered, and the focus outline when focused.
 */
public class TabBar extends Widget {
    /**
     * The selection of a bar without a selected tab.
     */
    public static final int NO_SELECTION = -1;

    /**
     * The boxes of tabs in their states, or none for the fill, selection and frame colours.
     */
    public static final @NotNull StyleKey<ButtonStyle> STYLE = StyleKey.of("tab", null);
    /**
     * The look of tab bars.
     */
    public static final @NotNull StyleKey<WidgetSkin<TabBar>> SKIN = StyleKey.of("tab-bar-skin", TabBar::drawPlain);

    private static final float HALF = 2;

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull TabBar bar, float x, float y) {
        ButtonStyle style = theme.find(STYLE);
        Font font = theme.get(FONT);
        float tabWidth = bar.getTabWidth();
        float height = bar.getHeight();

        for (int index = 0; index < bar.tabs.size(); index++) {
            String title = bar.tabs.get(index);
            float left = x + index * tabWidth;
            boolean selected = index == bar.selection;
            boolean hovered = bar.isHovered() && index == bar.hoveredTab;
            int color;

            if (style != null) {
                BoxStyle box = selected ? style.getSelected() : style.findStyle(bar.isEnabled(), false, hovered);

                box.draw(canvas, left, y, tabWidth, height);
            } else {
                canvas.fillRectangle(left, y, tabWidth, height, theme.getColor(selected ? SELECTION_COLOR : FILL_COLOR));
                FieldSkinUtils.drawFrame(canvas, left, y, tabWidth, height, theme.getSize(FRAME_THICKNESS), theme.getColor(FRAME_COLOR));
            }

            if (!bar.isEnabled()) {
                color = theme.getColor(DISABLED_TEXT_COLOR);
            } else {
                color = theme.getColor(selected || hovered ? HIGHLIGHT_TEXT_COLOR : TEXT_COLOR);
            }

            canvas.setClip((int) left, (int) y, (int) tabWidth, (int) height);
            font.draw(canvas, title, left + (tabWidth - font.measure(title)) / HALF, y + (height - font.getLineHeight()) / HALF, color);
            canvas.setClip(0, 0, -1, -1);
        }

        if (bar.isFocused()) {
            FieldSkinUtils.drawFrame(canvas, x, y, bar.getWidth(), height, theme.getSize(FRAME_THICKNESS), theme.getColor(FOCUS_COLOR));
        }
    }


    private @NotNull List<@NotNull String> tabs;
    private int selection;

    private int hoveredTab;

    /**
     * Creates a {@link TabBar} instance without tabs.
     */
    public TabBar() {
        this.tabs      = List.of();
        this.selection = NO_SELECTION;

        this.hoveredTab = NO_SELECTION;
    }

    /**
     * @return the titles of the tabs in order, unmodifiable
     */
    public final @NotNull List<@NotNull String> getTabs() {
        return this.tabs;
    }

    /**
     * Sets the tabs and selects the first, or none without tabs.
     *
     * @param tabs the titles of the tabs in order, copied
     */
    public final void setTabs(@NotNull List<@NotNull String> tabs) {
        this.tabs       = List.copyOf(tabs);
        this.hoveredTab = NO_SELECTION;

        this.select(tabs.isEmpty() ? NO_SELECTION : 0);
    }

    /**
     * @return the index of the selected tab, or {@link #NO_SELECTION}
     */
    public final int getSelection() {
        return this.selection;
    }

    /**
     * Sets the selected tab.
     *
     * @param selection the tab index, or {@link #NO_SELECTION}; an index that is not a tab's clears the selection
     */
    public final void setSelection(int selection) {
        this.select(selection >= 0 && selection < this.tabs.size() ? selection : NO_SELECTION);
    }

    /**
     * @return the width of each tab: the bar's width shared by the tabs
     */
    public final float getTabWidth() {
        return this.tabs.isEmpty() ? 0 : this.getWidth() / this.tabs.size();
    }

    /**
     * @return the index of the tab under the pointer while the bar is hovered, or {@link #NO_SELECTION}
     */
    public final int getHoveredTab() {
        return this.isHovered() ? this.hoveredTab : NO_SELECTION;
    }

    /**
     * @return {@code true} always: a tab bar takes presses
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    /**
     * @return {@code true} always: a tab bar takes the focus
     */
    @Override
    public boolean isFocusable() {
        return true;
    }


    /**
     * Called after the selected tab changed, by the user or through {@link #setSelection} or {@link #setTabs}. The default does nothing.
     */
    protected void onSelectionChanged() {
    }

    /**
     * Called when a left press goes to the widget: selects the tab under the pointer.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always: the release reports what the press changed
     */
    @Override
    protected boolean onPressed(float x, float y) {
        int previousSelection = this.selection;
        int pressed = this.findTabAt(x);

        if (pressed != NO_SELECTION) {
            this.select(pressed);
        }

        this.reportChange(previousSelection);

        return false;
    }

    /**
     * Called when the press of the widget is released, on the widget or elsewhere: the press selected already.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the widget (a press there would go to it), {@code false} if it lies elsewhere
     * @return {@code true} if a tab is selected, {@code false} otherwise
     */
    @Override
    protected boolean onReleased(float x, float y, boolean inside) {
        return this.selection != NO_SELECTION;
    }

    /**
     * Called when the pointer moves over the widget while it is hovered and holds no press: notes the tab under the pointer.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     */
    @Override
    protected void onPointerMoved(float x, float y) {
        this.hoveredTab = this.findTabAt(x);
    }

    /**
     * Activates the widget: a tab bar reports no activation.
     *
     * @return {@code false} always
     */
    @Override
    public boolean activate() {
        return false;
    }

    /**
     * Takes a key while the widget has the focus: Left and Right move the selection by one, from the first tab without a selection; Home and
     * End move it to the ends.
     *
     * @param key the key
     * @return {@code true} if the widget used the key, {@code false} to let the layer handle it
     */
    @Override
    public boolean handleKey(@NotNull UiKey key) {
        int previousSelection = this.selection;
        int last = this.tabs.size() - 1;

        if (last < 0) {
            return false;
        }

        switch (key) {
            case LEFT -> this.select(Math.max(previousSelection - 1, 0));
            case RIGHT -> this.select(Math.min(previousSelection + 1, last));
            case HOME -> this.select(0);
            case END -> this.select(last);
            default -> {
                return false;
            }
        }

        this.reportChange(previousSelection);

        return true;
    }

    private int findTabAt(float x) {
        float tabWidth = this.getTabWidth();

        if (tabWidth <= 0 || x < 0) {
            return NO_SELECTION;
        }

        return Math.min((int) (x / tabWidth), this.tabs.size() - 1);
    }

    private void select(int selection) {
        int previousSelection = this.selection;

        this.selection = selection;

        if (selection != previousSelection) {
            this.onSelectionChanged();
        }
    }

    private void reportChange(int previousSelection) {
        if (this.selection != previousSelection) {
            this.reportChanged();
        }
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
