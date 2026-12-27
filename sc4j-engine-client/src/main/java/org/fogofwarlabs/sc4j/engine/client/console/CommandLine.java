package org.fogofwarlabs.sc4j.engine.client.console;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

/**
 * Holds the line a player types, without drawing it: the input model of the {@link Console}. While open it takes typed characters and the text
 * an input method commits, shows the input method's composition after the line, and hands a submitted non-blank line to its receiver.
 */
public class CommandLine {
    private final @NotNull Consumer<@NotNull String> receiver;

    private final @NotNull StringBuilder text;
    private @NotNull String composition;
    private boolean open;

    /**
     * Creates a closed {@link CommandLine} instance with an empty line.
     *
     * @param receiver the receiver of a submitted line
     */
    public CommandLine(@NotNull Consumer<@NotNull String> receiver) {
        this.receiver = receiver;

        this.text        = new StringBuilder();
        this.composition = "";
        this.open        = false;
    }

    /**
     * @return the typed line
     */
    public @NotNull String getText() {
        return this.text.toString();
    }

    /**
     * @return the composition of the input method shown after the typed line, not part of it; empty without one
     */
    public @NotNull String getComposition() {
        return this.composition;
    }

    /**
     * @return {@code true} if the line takes typed input, {@code false} otherwise
     */
    public boolean isOpen() {
        return this.open;
    }


    /**
     * Opens the line empty.
     */
    public void open() {
        this.text.setLength(0);

        this.composition = "";
        this.open        = true;
    }

    /**
     * Closes the line and drops the typed text.
     */
    public void close() {
        this.text.setLength(0);

        this.composition = "";
        this.open        = false;
    }

    /**
     * Closes the line and hands the typed text to the receiver unless it is blank.
     */
    public void submit() {
        String line = this.text.toString();

        this.close();

        if (!line.isBlank()) {
            this.receiver.accept(line);
        }
    }

    /**
     * Handles an input event while the line is open: typed characters and committed composed text join the line, a changed composition
     * shows after it, Backspace removes the last character, Enter submits ({@link #submit}), Escape closes.
     *
     * @param event the event
     * @return {@code true} if the line is open and used the event, {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        if (!this.open) {
            return false;
        }

        switch (event.getType()) {
            case CHARACTER_TYPED -> {
                this.text.appendCodePoint(event.getCodePoint());

                return true;
            }
            case COMPOSITION_CHANGED -> {
                TextComposition changed = event.getComposition();

                this.composition = changed != null ? changed.getText() : "";

                return true;
            }
            case COMPOSITION_COMMITTED -> {
                this.composition = "";
                this.text.append(event.getText());

                return true;
            }
            case COMPOSITION_CANCELED -> {
                this.composition = "";

                return true;
            }
            default -> {
            }
        }

        if (!event.isKeyDown()) {
            return false;
        }

        switch (event.getKey()) {
            case BACKSPACE -> {
                if (!this.text.isEmpty()) {
                    this.text.setLength(this.text.offsetByCodePoints(this.text.length(), -1));
                }
            }
            case ENTER, KEYPAD_ENTER -> this.submit();
            case ESCAPE -> this.close();
            default -> {
                return false;
            }
        }

        return true;
    }
}
