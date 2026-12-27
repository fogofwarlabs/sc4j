package org.fogofwarlabs.sc4j.engine.client.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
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

    private static void drawBacking(@NotNull Canvas canvas, @NotNull Font font, @NotNull String line, float left, float top, int alpha) {
        canvas.fillRectangle(left - BACKING_PADDING, top, font.measure(line) + 2 * BACKING_PADDING, font.getLineHeight(), BACKING_COLOR | alpha);
    }


    private final @NotNull ConsoleCommandRegistry registry;
    private final @NotNull Consumer<@NotNull String> chat;

    private final @NotNull MessageLog messages;
    private final @NotNull CommandLine commandLine;

    private long shownMilliseconds;
    private long fadeMilliseconds;

    /**
     * Creates a closed {@link Console} instance without message lines.
     *
     * @param registry     the commands
     * @param chat         the receiver of a submitted line that is no command
     * @param maximumLines the most message lines the console keeps; older lines drop out
     * @throws IllegalArgumentException if the console keeps no line
     */
    public Console(@NotNull ConsoleCommandRegistry registry, @NotNull Consumer<String> chat, int maximumLines) {
        this(registry, chat, new MessageLog(maximumLines));
    }

    /**
     * Creates a closed {@link Console} instance over a message log.
     *
     * @param registry the commands
     * @param chat     the receiver of a submitted line that is no command
     * @param messages the message lines the console shows and adds to
     */
    // The command line calls back into the console only on input, after construction.
    @SuppressWarnings("this-escape")
    public Console(@NotNull ConsoleCommandRegistry registry, @NotNull Consumer<String> chat, @NotNull MessageLog messages) {
        this.registry = registry;
        this.chat     = chat;

        this.messages    = messages;
        this.commandLine = new CommandLine(this::submit);

        this.shownMilliseconds = 0;
        this.fadeMilliseconds  = 0;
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
    public @NotNull List<String> getLines() {
        return this.messages.getLines();
    }

    /**
     * @return the typed line
     */
    public @NotNull String getInput() {
        return this.commandLine.getText();
    }

    /**
     * @return the composition of the input method shown after the typed line, not part of it; empty without one
     */
    public @NotNull String getComposition() {
        return this.commandLine.getComposition();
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
     * @param shownMilliseconds the time a line shows fully in milliseconds, {@code 0} for always
     * @param fadeMilliseconds  the time a line then fades out over in milliseconds
     * @throws IllegalArgumentException if a time is negative
     */
    public void setLineTimes(long shownMilliseconds, long fadeMilliseconds) {
        if (shownMilliseconds < 0 || fadeMilliseconds < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid console line times {0} and {1}", shownMilliseconds, fadeMilliseconds);
        }

        this.shownMilliseconds = shownMilliseconds;
        this.fadeMilliseconds  = fadeMilliseconds;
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
     * Adds a message line, dropping the oldest when the console holds its most lines.
     *
     * @param line the line
     */
    public void addLine(@NotNull String line) {
        this.messages.addLine(line);
    }

    /**
     * Lets time pass for the message lines' fading.
     *
     * @param milliseconds the time since the last update in milliseconds
     */
    public void update(long milliseconds) {
        this.messages.update(milliseconds);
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
     * Handles an input event while the console is open: typed characters and committed composed text join the line, a changed composition
     * shows after it, Backspace removes the last character, Enter submits a non-blank line and closes, Escape closes
     * ({@link CommandLine#handleInput}).
     *
     * @param event the event
     * @return {@code true} if the console is open and used the event, {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        return this.commandLine.handleInput(event);
    }

    /**
     * Draws the message lines that still show from the top, fading ones in less alpha, then the prompt and the typed line below them while
     * the console is open, each line on its backing.
     *
     * @param canvas the canvas, between its {@link Canvas#begin} and {@link Canvas#end}
     * @param font   the font
     * @param left   the left of the lines
     * @param top    the top of the first line
     * @param color  the packed {@code 0xRRGGBBAA} text colour
     */
    public void draw(@NotNull Canvas canvas, @NotNull Font font, float left, float top, int color) {
        MessageLog shown = this.messages;
        float y = top;

        for (int index = 0; index < shown.getLineCount(); index++) {
            String line = shown.getLine(index);
            int alpha = this.findAlpha(shown.getAge(index), color & ALPHA_MASK);

            if (alpha > 0) {
                drawBacking(canvas, font, line, left, y, alpha * BACKING_ALPHA / ALPHA_MASK);
                font.draw(canvas, line, left, y, color & ~ALPHA_MASK | alpha);
                y += font.getLineHeight();
            }
        }

        if (this.commandLine.isOpen()) {
            String typed = PROMPT + this.commandLine.getText() + this.commandLine.getComposition();

            drawBacking(canvas, font, typed, left, y, BACKING_ALPHA);
            font.draw(canvas, typed, left, y, color);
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
        if (this.commandLine.isOpen() || this.shownMilliseconds == 0 || age < this.shownMilliseconds) {
            return fullAlpha;
        }

        long faded = age - this.shownMilliseconds;

        if (faded >= this.fadeMilliseconds) {
            return 0;
        }

        return (int) (fullAlpha * (this.fadeMilliseconds - faded) / this.fadeMilliseconds);
    }
}
