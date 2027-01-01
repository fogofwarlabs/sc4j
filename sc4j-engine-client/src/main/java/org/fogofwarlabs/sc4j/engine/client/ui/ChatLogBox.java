package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.fogofwarlabs.sc4j.engine.client.text.TextLayout;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows a chat log: lines of text, each in its own colour and with spans in further colours, wrapped to the widget's width, the newest at the
 * bottom, on the theme's field box. The wheel scrolls back; a new line scrolls to the bottom. The log keeps its newest lines up to a limit.
 */
public final class ChatLogBox extends Widget {
    /**
     * The least distance of a chat log's lines from its edges; a larger field padding wins.
     */
    public static final @NotNull StyleKey<Float> TEXT_INSET = StyleKey.of("chat-log-box-text-inset", 3f);

    private static final int BOTH_SIDES = 2;

    /**
     * One line of the log, or one wrapped row of it: the text and its colour.
     */
    private static final class Line {
        private final @NotNull StyledText text;
        private final int color;

        private Line(@NotNull StyledText text, int color) {
            this.text  = text;
            this.color = color;
        }
    }

    private final int maximumLines;

    private final @NotNull List<Line> lines;

    /**
     * The rows of the lines wrapped in the font and width of the last drawing, or empty when a line changed since.
     */
    private final @NotNull List<Line> rows;
    private @Nullable Font wrappedFont;
    private float wrappedWidth;

    private int visibleRows;
    /**
     * The rows the view is scrolled back from the newest row.
     */
    private int scrolledRows;

    /**
     * Creates an empty {@link ChatLogBox} instance.
     *
     * @param maximumLines the most lines the log keeps, at least {@code 1}; the oldest go first
     */
    public ChatLogBox(int maximumLines) {
        this.maximumLines = maximumLines;

        this.lines = new ArrayList<>();

        this.rows         = new ArrayList<>();
        this.wrappedFont  = null;
        this.wrappedWidth = 0;

        this.visibleRows  = 1;
        this.scrolledRows = 0;
    }

    /**
     * @return the texts of the kept lines, oldest first
     */
    public @NotNull List<@NotNull String> getTexts() {
        List<String> texts = new ArrayList<>(this.lines.size());

        for (Line line : this.lines) {
            texts.add(line.text.getText());
        }

        return texts;
    }

    /**
     * @return the rows the view is scrolled back from the newest row, {@code 0} at the bottom
     */
    public int getScrolledRows() {
        return this.scrolledRows;
    }

    /**
     * @return {@code true} always: the log takes presses
     */
    @Override
    public boolean isPressable() {
        return true;
    }


    /**
     * Adds a line in one colour ({@link #addLine(StyledText, int)}).
     *
     * @param text  the line, wrapped when it is wider than the log
     * @param color the packed {@code 0xRRGGBBAA} colour of the line
     */
    public void addLine(@NotNull String text, int color) {
        this.addLine(StyledText.of(text), color);
    }

    /**
     * Adds a line whose spans show in colours of their own at the bottom and scrolls to it. The oldest line is removed when
     * the log is full.
     *
     * @param text  the line, wrapped when it is wider than the log
     * @param color the packed {@code 0xRRGGBBAA} colour of the text outside the spans
     */
    public void addLine(@NotNull StyledText text, int color) {
        this.lines.add(new Line(text, color));

        while (this.lines.size() > this.maximumLines) {
            this.lines.removeFirst();
        }

        this.rows.clear();
        this.scrolledRows = 0;
    }

    /**
     * Removes every line.
     */
    public void clear() {
        this.lines.clear();
        this.rows.clear();
        this.scrolledRows = 0;
    }

    /**
     * Activates the widget: the log reports no activation.
     *
     * @return {@code false} always
     */
    @Override
    public boolean activate() {
        return false;
    }

    /**
     * Takes wheel steps while the widget is hovered or focused: scrolls the rows back or toward the newest.
     *
     * @param steps the steps, positive toward the end
     * @return {@code true} always
     */
    @Override
    public boolean handleWheel(int steps) {
        int lastScroll = Math.max(0, this.rows.size() - this.visibleRows);

        this.scrolledRows = Math.clamp(this.scrolledRows - steps, 0, lastScroll);

        return true;
    }

    /**
     * Draws the widget itself, without its children.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        float width = this.getWidth();
        float height = this.getHeight();
        Font font = theme.get(FONT);
        float inset = FieldSkinUtils.getInset(theme, theme.getSize(TEXT_INSET));
        float textWidth = width - inset * BOTH_SIDES;

        if (this.rows.isEmpty() || this.wrappedFont != font || this.wrappedWidth != textWidth) {
            this.wrap(font, textWidth);
        }

        this.visibleRows  = Math.max(1, (int) ((height - inset * BOTH_SIDES) / font.getLineHeight()));
        this.scrolledRows = Math.min(this.scrolledRows, Math.max(0, this.rows.size() - this.visibleRows));

        int lastRow = this.rows.size() - this.scrolledRows;
        int firstRow = Math.max(0, lastRow - this.visibleRows);

        FieldSkinUtils.drawBackground(canvas, theme, x, y, width, height);
        FieldSkinUtils.drawOutline(canvas, theme, x, y, width, height, false);
        canvas.setClip((int) x, (int) y, (int) width, (int) height);

        for (int row = firstRow; row < lastRow; row++) {
            Line shown = this.rows.get(row);

            shown.text.draw(canvas, font, x + inset, y + inset + (row - firstRow) * font.getLineHeight(), shown.color);
        }

        canvas.setClip(0, 0, -1, -1);
    }

    private void wrap(@NotNull Font font, float textWidth) {
        TextLayout layout = new TextLayout(font, textWidth);

        this.rows.clear();

        for (Line line : this.lines) {
            for (StyledText row : layout.wrap(line.text)) {
                this.rows.add(new Line(row, line.color));
            }
        }

        this.wrappedFont  = font;
        this.wrappedWidth = textWidth;
    }
}
