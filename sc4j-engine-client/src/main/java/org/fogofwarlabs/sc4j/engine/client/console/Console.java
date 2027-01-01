package org.fogofwarlabs.sc4j.engine.client.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.fogofwarlabs.sc4j.engine.client.ui.FieldSkinUtils;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextClipboard;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Consumer;

/**
 * Shows the engine default console of a client: the Standard bundle of a {@link MessageLog} of the latest message lines and a {@link CommandLine}
 * the player types into. A submitted command line ({@link ConsoleCommandRegistry#isCommand}) runs in the registry and its paged reply joins the
 * message lines; any other line goes to the chat handler.
 * <p>
 * With line times ({@link #setLineTimes}) a message line shows fully for its shown time, then fades out over its fade time and is not drawn
 * after that; it stays in {@link #getLines}. {@link #update} passes the time. While the console is open every kept line shows fully. Each drawn
 * line stands on a translucent dark backing as wide as its text.
 */
public class Console {
    /**
     * The text drawn before the typed line.
     */
    public static final @NotNull String PROMPT = "> ";

    private static final int ALPHA_MASK = 0xFF;
    private static final int BACKING_COLOR = 0x00000000;
    private static final int BACKING_ALPHA = 0x90;
    private static final float BACKING_PADDING = 3;
    private static final int SELECTION_COLOR = 0x4060A0FF;

    private static void drawBacking(@NotNull Canvas canvas, @NotNull Font font, float left, float top, float width, int alpha) {
        canvas.fillRectangle(left - BACKING_PADDING, top, width + 2 * BACKING_PADDING, font.getLineHeight(), BACKING_COLOR | alpha);
    }


    private final @NotNull ConsoleCommandRegistry registry;
    private final @NotNull Consumer<@NotNull String> chat;

    private final @NotNull MessageLog messages;
    private final @NotNull CommandLine commandLine;

    private long shownMillis;
    private long fadeMillis;

    /**
     * Creates a closed {@link Console} instance without message lines, whose typed line has no length limit.
     *
     * @param registry     the commands
     * @param chat         the receiver of a submitted line that is no command
     * @param maximumLines the most message lines the console keeps; older lines drop out
     * @param clipboard    the clipboard the typed line cuts to, copies to and pastes from
     * @throws IllegalArgumentException if the console keeps no line
     */
    public Console(@NotNull ConsoleCommandRegistry registry, @NotNull Consumer<@NotNull String> chat, int maximumLines,
                   @NotNull TextClipboard clipboard) {
        this(registry, chat, new MessageLog(maximumLines), TextEditModel.UNLIMITED, clipboard);
    }

    /**
     * Creates a closed {@link Console} instance over a message log.
     *
     * @param registry      the commands
     * @param chat          the receiver of a submitted line that is no command
     * @param messages      the message lines the console shows and adds to
     * @param maximumLength the most code points of the typed line, or {@link TextEditModel#UNLIMITED}
     * @param clipboard     the clipboard the typed line cuts to, copies to and pastes from
     */
    // The command line calls back into the console only on input, after construction.
    @SuppressWarnings("this-escape")
    public Console(@NotNull ConsoleCommandRegistry registry, @NotNull Consumer<@NotNull String> chat, @NotNull MessageLog messages,
                   int maximumLength, @NotNull TextClipboard clipboard) {
        this.registry = registry;
        this.chat     = chat;

        this.messages    = messages;
        this.commandLine = new CommandLine(this::submit, maximumLength, clipboard);

        this.shownMillis = 0;
        this.fadeMillis  = 0;
    }

    /**
     * @return the commands
     */
    public @NotNull ConsoleCommandRegistry getRegistry() {
        return this.registry;
    }

    /**
     * @return the message lines
     */
    public @NotNull MessageLog getMessages() {
        return this.messages;
    }

    /**
     * @return the line the player types into
     */
    public @NotNull CommandLine getCommandLine() {
        return this.commandLine;
    }

    /**
     * @return the message lines, oldest first
     */
    public @NotNull List<@NotNull StyledText> getLines() {
        return this.messages.getLines();
    }

    /**
     * @return the typed line
     */
    public @NotNull String getInput() {
        return this.commandLine.getEditor().getText();
    }

    /**
     * @return {@code true} if the console takes typed input, {@code false} otherwise
     */
    public boolean isOpen() {
        return this.commandLine.isOpen();
    }

    /**
     * Sets how long a message line shows: fully for a time after it was added, then fading out over another; a shown time of {@code 0} keeps
     * the lines shown.
     *
     * @param shownMillis the time a line shows fully in milliseconds, {@code 0} for always
     * @param fadeMillis  the time a line then fades out over in milliseconds
     * @throws IllegalArgumentException if a time is negative
     */
    public void setLineTimes(long shownMillis, long fadeMillis) {
        if (shownMillis < 0 || fadeMillis < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid console line times {0} and {1}", shownMillis, fadeMillis);
        }

        this.shownMillis = shownMillis;
        this.fadeMillis  = fadeMillis;
    }


    /**
     * Opens the console with an empty line.
     */
    public void open() {
        this.commandLine.open();
    }

    /**
     * Closes the console and drops the typed line.
     */
    public void close() {
        this.commandLine.close();
    }

    /**
     * Adds a message line in one colour ({@link #addLine(StyledText)}).
     *
     * @param line the line
     */
    public void addLine(@NotNull String line) {
        this.messages.addLine(line);
    }

    /**
     * Adds a message line whose spans show in colours of their own, dropping the oldest when the console holds its most lines.
     *
     * @param line the line
     */
    public void addLine(@NotNull StyledText line) {
        this.messages.addLine(line);
    }

    /**
     * Lets time pass for the message lines' fading.
     *
     * @param millis the time since the last update in milliseconds
     */
    public void update(long millis) {
        this.messages.update(millis);
    }

    /**
     * Submits a line: a command line runs ({@link ConsoleCommandRegistry#runPaged}) and its reply joins the message lines; any other line goes
     * to the chat handler.
     *
     * @param line the line
     */
    public void submit(@NotNull String line) {
        if (!ConsoleCommandRegistry.isCommand(line)) {
            this.chat.accept(line);

            return;
        }

        for (String reply : this.registry.runPaged(line)) {
            this.messages.addLine(reply);
        }
    }

    /**
     * Handles an input event while the console is open: the typed line is edited, Enter submits a non-blank line and closes, Escape closes
     * ({@link CommandLine#handleInput}).
     *
     * @param event the event
     * @return {@code true} if the console is open and used the event, {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        return this.commandLine.handleInput(event);
    }

    /**
     * Draws the message lines that still show from the top, fading ones in less alpha, then the prompt and the typed line with its caret, its
     * selection and its composition below them while the console is open, each line on its backing.
     *
     * @param canvas the canvas, between its {@link Canvas#begin} and {@link Canvas#end}
     * @param font   the font
     * @param left   the left of the lines
     * @param top    the top of the first line
     * @param color  the packed {@code 0xRRGGBBAA} colour of the text outside the spans of a line
     */
    public void draw(@NotNull Canvas canvas, @NotNull Font font, float left, float top, int color) {
        MessageLog shown = this.messages;
        float y = top;

        for (int index = 0; index < shown.getLineCount(); index++) {
            StyledText line = shown.getLine(index);
            int alpha = this.findAlpha(shown.getAge(index), color & ALPHA_MASK);

            if (alpha > 0) {
                drawBacking(canvas, font, left, y, line.measure(font), alpha * BACKING_ALPHA / ALPHA_MASK);
                line.draw(canvas, font, left, y, color & ~ALPHA_MASK | alpha);
                y += font.getLineHeight();
            }
        }

        if (this.commandLine.isOpen()) {
            TextEditModel editor = this.commandLine.getEditor();
            float typedLeft = left + font.measure(PROMPT);

            drawBacking(canvas, font, left, y, font.measure(PROMPT + editor.getShownText()), BACKING_ALPHA);
            font.draw(canvas, PROMPT, left, y, color);

            float caretLeft = FieldSkinUtils.drawEditedText(canvas, font, editor, 0, typedLeft, y, color, SELECTION_COLOR);

            canvas.fillRectangle(caretLeft, y, FieldSkinUtils.CARET_WIDTH, font.getLineHeight(), color);
        }
    }

    /**
     * Finds the alpha of a line of an age: the full alpha while the console is open, without line times or within the shown time, then
     * falling to {@code 0} over the fade time.
     *
     * @param age       the age of the line in milliseconds
     * @param fullAlpha the alpha of a fully shown line
     * @return the alpha of the line
     */
    private int findAlpha(long age, int fullAlpha) {
        if (this.commandLine.isOpen() || this.shownMillis == 0 || age < this.shownMillis) {
            return fullAlpha;
        }

        long faded = age - this.shownMillis;

        if (faded >= this.fadeMillis) {
            return 0;
        }

        return (int) (fullAlpha * (this.fadeMillis - faded) / this.fadeMillis);
    }
}
