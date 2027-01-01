package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.model.CheckModel;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Holds a checked state on a {@link CheckModel}. When activated, a check box toggles; an option button ({@link #isOption}) checks itself and
 * clears the other option buttons of its layer in the same group ({@link #findGroup}). Both report a change of the checked state
 * ({@link #reportChanged}).
 * <p>
 * Its look is the theme's {@link #SKIN}; the plain skin draws the box at the left edge, a square of the widget's height, with the text right
 * of it.
 */
public class CheckBox extends TextWidget {
    /**
     * The look of check boxes and option buttons.
     */
    public static final @NotNull StyleKey<WidgetSkin<CheckBox>> SKIN = StyleKey.of("check-box-skin", CheckBox::drawPlain);
    /**
     * The distance of the plain skin's check mark from the box's edges.
     */
    public static final @NotNull StyleKey<Float> MARK_INSET = StyleKey.of("check-box-mark-inset", 3f);

    private static final float TEXT_GAP = 4;
    private static final float TWICE = 2;

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull CheckBox box, float x, float y) {
        float size = box.getHeight();
        int frame = theme.getColor(box.isFocused() ? FOCUS_COLOR : FRAME_COLOR);

        canvas.fillRectangle(x, y, size, size, theme.getColor(FILL_COLOR));
        FieldSkinUtils.drawFrame(canvas, x, y, size, size, theme.getSize(FRAME_THICKNESS), frame);

        if (box.isChecked()) {
            float inset = theme.getSize(MARK_INSET);
            float mark = size - TWICE * inset;

            canvas.fillRectangle(x + inset, y + inset, mark, mark, theme.getColor(SELECTION_COLOR));
        }

        box.drawText(canvas, theme, box.getText(), x + size + TEXT_GAP, y, box.getWidth() - size - TEXT_GAP, size, box.getTextColor(theme));
    }


    private final @NotNull CheckModel model;

    private @Nullable String group;

    /**
     * Creates an unchecked {@link CheckBox} instance in no option group.
     *
     * @param text   the text
     * @param option {@code true} for an option button of a group, {@code false} for a check box
     */
    public CheckBox(@NotNull String text, boolean option) {
        super(text);

        this.model = new CheckModel(option);

        this.group = null;
    }

    /**
     * @return {@code true} for an option button of a group, {@code false} for a check box
     */
    public final boolean isOption() {
        return this.model.isOption();
    }

    /**
     * @return the option group, or {@code null} for the layer's unnamed group
     */
    public final @Nullable String findGroup() {
        return this.group;
    }

    /**
     * Sets the option group.
     *
     * @param group the group, or {@code null} for the layer's unnamed group
     */
    public final void setGroup(@Nullable String group) {
        this.group = group;
    }

    /**
     * @return {@code true} if the box is checked, {@code false} otherwise
     */
    public final boolean isChecked() {
        return this.model.isChecked();
    }

    /**
     * Sets the checked state without clearing an option group.
     *
     * @param checked {@code true} to check the box
     */
    public final void setChecked(boolean checked) {
        this.model.setChecked(checked);
    }

    /**
     * @return {@code true} always: a check box takes presses
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    /**
     * @return {@code true} always: a check box takes the focus
     */
    @Override
    public boolean isFocusable() {
        return true;
    }


    /**
     * Activates the widget: a check box toggles; an option button checks itself and clears the rest of its group in its layer. A change of the
     * checked state is reported.
     *
     * @return {@code true} always: the layer reports the activation
     */
    @Override
    public boolean activate() {
        UiLayer layer = this.findLayer();

        if (this.model.isOption() && layer != null) {
            for (Widget widget : layer.getAllWidgets()) {
                if (widget instanceof CheckBox other && other != this && other.isOption() && Objects.equals(this.group, other.group)) {
                    other.model.setChecked(false);
                }
            }
        }

        boolean checked = this.model.isChecked();

        this.model.activate();

        if (this.model.isChecked() != checked) {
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
}
