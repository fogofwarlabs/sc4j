package org.fogofwarlabs.sc4j.engine.client.input;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Runs an input script: a list of window input events for the frames of a client. The client passes its input entry points to the script as a
 * {@link Sink}, so the scripted events use the same paths as real input. A client loop loads the script once ({@link #load(Path)}) and calls
 * {@link #advance(long, Sink)} once per frame.
 * <p>
 * One step per line; blank lines and lines starting with {@code #} are ignored:
 * <ul>
 * <li>{@code wait N}: the next steps run after {@code N} more drawn client frames;</li>
 * <li>{@code pause MS}: the next steps run {@code MS} milliseconds later;</li>
 * <li>{@code key NAME [mods]}: press and release a key by its name ({@link Key#findOfName}); {@code mods} is a {@code +}-separated list of
 * modifiers ({@link KeyModifier#findOfName}) such as {@code shift}, {@code ctrl} and {@code alt}. The character of the key
 * ({@link Key#findTypedCharacter}), if it types one, is typed between the press and the release;</li>
 * <li>{@code keydown NAME [mods]}, {@code keyup NAME [mods]}: only the press or only the release of a key;</li>
 * <li>{@code keyrepeat NAME [mods]}: one key repeat of a held key;</li>
 * <li>{@code type TEXT}: the characters of the rest of the line;</li>
 * <li>{@code move X,Y}: the pointer moves to a point given as fractions ({@code 0..1}) of the framebuffer;</li>
 * <li>{@code click X,Y [left|right|middle] [mods]}, {@code press X,Y [button] [mods]}, {@code release X,Y [button] [mods]}: a button at a point
 * with the modifiers as for {@code key}; a click is a press and a release on the same frame;</li>
 * <li>{@code scroll N}: the mouse wheel turns by {@code N} steps, positive away from the user, at the pointer;</li>
 * <li>{@code shot FILE}: the next drawn frame is saved as a PNG; the following steps run on a later frame, once the frame is saved
 * ({@link Sink#isCapturePending});</li>
 * <li>{@code exit}: the client closes without a question to the player.</li>
 * </ul>
 */
public final class InputScript {
    private static final int STEP_PART_COUNT = 2;
    private static final int POINT_COORDINATE_COUNT = 2;
    private static final int MODIFIERS_PART_INDEX = 2;

    private static final long NANOS_PER_MILLI = 1_000_000L;

    private static final @NotNull String COMMENT_PREFIX = "#";
    private static final @NotNull String WORD_SEPARATOR_PATTERN = "\\s+";
    private static final @NotNull String MODIFIER_SEPARATOR_PATTERN = "\\+";
    private static final @NotNull String COORDINATE_SEPARATOR = ",";

    private static final @NotNull String WAIT_STEP = "wait";
    private static final @NotNull String PAUSE_STEP = "pause";
    private static final @NotNull String KEY_STEP = "key";
    private static final @NotNull String KEY_DOWN_STEP = "keydown";
    private static final @NotNull String KEY_UP_STEP = "keyup";
    private static final @NotNull String KEY_REPEAT_STEP = "keyrepeat";
    private static final @NotNull String TYPE_STEP = "type";
    private static final @NotNull String MOVE_STEP = "move";
    private static final @NotNull String CLICK_STEP = "click";
    private static final @NotNull String PRESS_STEP = "press";
    private static final @NotNull String RELEASE_STEP = "release";
    private static final @NotNull String SCROLL_STEP = "scroll";
    private static final @NotNull String SHOT_STEP = "shot";
    private static final @NotNull String EXIT_STEP = "exit";

    private static final @NotNull String LEFT_BUTTON = "left";
    private static final @NotNull String RIGHT_BUTTON = "right";
    private static final @NotNull String MIDDLE_BUTTON = "middle";

    /**
     * Receives the scripted events in the window input's terms.
     */
    public interface Sink {
        /**
         * @return the framebuffer width
         */
        int getFramebufferWidth();

        /**
         * @return the framebuffer height
         */
        int getFramebufferHeight();

        /**
         * Handles a scripted key event.
         *
         * @param event the key press, repeat or release
         */
        void onKeyEvent(@NotNull InputEvent event);

        /**
         * Handles a scripted character input.
         *
         * @param codePoint the typed code point
         */
        void onCharacterTyped(int codePoint);

        /**
         * Moves the pointer to the scripted framebuffer position.
         *
         * @param horizontal the framebuffer column
         * @param vertical   the framebuffer row
         */
        void onPointerMoved(float horizontal, float vertical);

        /**
         * Handles a scripted pointer button event.
         *
         * @param button    the button
         * @param pressed   whether the button goes down, else up
         * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
         */
        void onPointerButton(@NotNull PointerButton button, boolean pressed, int modifiers);

        /**
         * Handles a scripted vertical wheel movement.
         *
         * @param offset the vertical wheel offset
         */
        void onWheelScrolled(double offset);

        /**
         * Saves the next drawn frame to the requested PNG file.
         *
         * @param file the PNG file the next drawn frame is saved to, as the script names it
         */
        void captureNext(@NotNull String file);

        /**
         * Returns whether the frame of the last {@link #captureNext} call is not saved yet. The default is a sink that saves no later than the
         * next frame.
         *
         * @return {@code true} if the requested frame is not saved yet, {@code false} otherwise
         */
        default boolean isCapturePending() {
            return false;
        }

        /**
         * Closes the client without a question to the player.
         */
        void exit();
    }


    /**
     * Creates an {@link InputScript} instance from a script file.
     *
     * @param file the script
     * @return the created {@link InputScript} instance
     * @throws IOException              if the file cannot be read
     * @throws IllegalArgumentException if a step is malformed
     */
    public static @NotNull InputScript load(@NotNull Path file) throws IOException {
        return parse(Files.readAllLines(file));
    }

    /**
     * Creates an {@link InputScript} instance from script lines; every step is checked before anything runs.
     *
     * @param lines the lines
     * @return the created {@link InputScript} instance
     * @throws IllegalArgumentException if a step is malformed
     */
    public static @NotNull InputScript parse(@NotNull List<String> lines) {
        List<String> steps = new ArrayList<>();

        for (String line : lines) {
            String step = line.strip();

            if (step.isEmpty() || step.startsWith(COMMENT_PREFIX)) {
                continue;
            }

            validateStep(step);
            steps.add(step);
        }

        return new InputScript(steps);
    }

    private static void validateStep(@NotNull String step) {
        String[] words = step.split(WORD_SEPARATOR_PATTERN, STEP_PART_COUNT);
        String argument = words.length > 1 ? words[1] : "";

        switch (words[0].toLowerCase(Locale.ROOT)) {
            case SCROLL_STEP -> Double.parseDouble(argument);
            case WAIT_STEP, PAUSE_STEP -> {
                if (Long.parseLong(argument) < 0) {
                    throw Exceptions.newIllegalArgumentException("{0} needs a count: {1}", words[0], step);
                }
            }
            case KEY_STEP, KEY_DOWN_STEP, KEY_UP_STEP, KEY_REPEAT_STEP -> {
                String[] parts = argument.split(WORD_SEPARATOR_PATTERN);

                parseKey(parts[0]);

                if (parts.length > 1) {
                    parseModifiers(parts[1]);
                }
            }
            case EXIT_STEP -> {
            }
            case TYPE_STEP, SHOT_STEP -> {
                if (argument.isEmpty()) {
                    throw Exceptions.newIllegalArgumentException("{0} needs an argument: {1}", words[0], step);
                }
            }
            case MOVE_STEP, CLICK_STEP, PRESS_STEP, RELEASE_STEP -> {
                String[] parts = argument.split(WORD_SEPARATOR_PATTERN);

                parsePointFractions(parts[0]);

                if (parts.length > 1) {
                    parsePointerButton(parts[1]);
                }

                if (parts.length > MODIFIERS_PART_INDEX) {
                    parseModifiers(parts[MODIFIERS_PART_INDEX]);
                }
            }
            default -> throw Exceptions.newIllegalArgumentException("Unknown input script step: {0}", step);
        }
    }

    private static @NotNull Key parseKey(@NotNull String name) {
        Key key = Key.findOfName(name);

        if (key == null) {
            throw Exceptions.newIllegalArgumentException("Unknown key: {0}", name);
        }

        return key;
    }

    private static int parseModifiers(@NotNull String names) {
        int modifiers = 0;

        for (String name : names.split(MODIFIER_SEPARATOR_PATTERN)) {
            KeyModifier modifier = KeyModifier.findOfName(name);

            if (modifier == null) {
                throw Exceptions.newIllegalArgumentException("Unknown modifier: {0}", name);
            }

            modifiers |= modifier.getMask();
        }

        return modifiers;
    }

    private static @NotNull PointerButton parsePointerButton(@NotNull String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case LEFT_BUTTON -> PointerButton.LEFT;
            case RIGHT_BUTTON -> PointerButton.RIGHT;
            case MIDDLE_BUTTON -> PointerButton.MIDDLE;
            default -> throw Exceptions.newIllegalArgumentException("Unknown button: {0}", name);
        };
    }

    private static float @NotNull [] parsePointFractions(@NotNull String text) {
        String[] parts = text.split(COORDINATE_SEPARATOR);

        if (parts.length != POINT_COORDINATE_COUNT) {
            throw Exceptions.newIllegalArgumentException("A point is X,Y: {0}", text);
        }

        float horizontal = Float.parseFloat(parts[0]);
        float vertical = Float.parseFloat(parts[1]);

        if (horizontal < 0 || horizontal > 1 || vertical < 0 || vertical > 1) {
            throw Exceptions.newIllegalArgumentException("A point is two fractions from 0 to 1: {0}", text);
        }

        return new float[]{horizontal, vertical};
    }

    private static float @NotNull [] parseFramebufferPoint(@NotNull String text, @NotNull Sink sink) {
        float[] fractions = parsePointFractions(text);

        return new float[]{fractions[0] * sink.getFramebufferWidth(), fractions[1] * sink.getFramebufferHeight()};
    }


    private final @NotNull List<String> steps;

    private int nextStepIndex;
    private long resumeFrame;
    private long resumeNanos;

    /**
     * Creates an {@link InputScript} instance that runs the checked steps from the first one.
     *
     * @param steps the checked steps in order
     */
    private InputScript(@NotNull List<String> steps) {
        this.steps = steps;

        this.nextStepIndex = 0;
        this.resumeFrame   = 0;
        this.resumeNanos   = System.nanoTime();
    }


    /**
     * @return {@code true} if every step ran, {@code false} otherwise
     */
    public boolean isFinished() {
        return this.nextStepIndex >= this.steps.size();
    }

    /**
     * Runs the steps due at a client frame, in order until a {@code wait} or {@code pause} holds the rest. A {@code shot} holds the rest until a
     * later frame on which the sink saved the requested frame ({@link Sink#isCapturePending}).
     *
     * @param frame the number of client frames drawn so far
     * @param sink  the receiver of the events
     * @throws IllegalStateException if a step is not one of the known step kinds
     */
    public void advance(long frame, @NotNull Sink sink) {
        if (sink.isCapturePending()) {
            return;
        }

        while (this.nextStepIndex < this.steps.size() && frame >= this.resumeFrame && System.nanoTime() - this.resumeNanos >= 0) {
            String step = this.steps.get(this.nextStepIndex++);
            String[] words = step.split(WORD_SEPARATOR_PATTERN, STEP_PART_COUNT);
            String argument = words.length > 1 ? words[1] : "";

            switch (words[0].toLowerCase(Locale.ROOT)) {
                case WAIT_STEP -> this.resumeFrame = frame + Long.parseLong(argument);
                case PAUSE_STEP -> this.resumeNanos = System.nanoTime() + Long.parseLong(argument) * NANOS_PER_MILLI;
                case KEY_STEP -> {
                    String[] parts = argument.split(WORD_SEPARATOR_PATTERN);
                    Key key = parseKey(parts[0]);
                    int modifiers = parts.length > 1 ? parseModifiers(parts[1]) : 0;
                    int character = key.findTypedCharacter(modifiers);

                    sink.onKeyEvent(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, modifiers));

                    if (character != 0) {
                        sink.onCharacterTyped(character);
                    }

                    sink.onKeyEvent(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, modifiers));
                }
                case KEY_DOWN_STEP, KEY_UP_STEP, KEY_REPEAT_STEP -> {
                    String[] parts = argument.split(WORD_SEPARATOR_PATTERN);
                    InputEvent.Type type = switch (words[0].toLowerCase(Locale.ROOT)) {
                        case KEY_DOWN_STEP -> InputEvent.Type.KEY_PRESSED;
                        case KEY_UP_STEP -> InputEvent.Type.KEY_RELEASED;
                        default -> InputEvent.Type.KEY_REPEATED;
                    };

                    sink.onKeyEvent(InputEvent.createKey(type, parseKey(parts[0]), parts.length > 1 ? parseModifiers(parts[1]) : 0));
                }
                case TYPE_STEP -> argument.codePoints().forEach(sink::onCharacterTyped);
                case MOVE_STEP -> {
                    float[] point = parseFramebufferPoint(argument.split(WORD_SEPARATOR_PATTERN)[0], sink);

                    sink.onPointerMoved(point[0], point[1]);
                }
                case CLICK_STEP, PRESS_STEP, RELEASE_STEP -> {
                    String[] parts = argument.split(WORD_SEPARATOR_PATTERN);
                    float[] point = parseFramebufferPoint(parts[0], sink);
                    PointerButton button = parts.length > 1 ? parsePointerButton(parts[1]) : PointerButton.LEFT;
                    int modifiers = parts.length > MODIFIERS_PART_INDEX ? parseModifiers(parts[MODIFIERS_PART_INDEX]) : 0;

                    sink.onPointerMoved(point[0], point[1]);

                    if (!words[0].equalsIgnoreCase(RELEASE_STEP)) {
                        sink.onPointerButton(button, true, modifiers);
                    }

                    if (!words[0].equalsIgnoreCase(PRESS_STEP)) {
                        sink.onPointerButton(button, false, modifiers);
                    }
                }
                case SCROLL_STEP -> sink.onWheelScrolled(Double.parseDouble(argument));
                case SHOT_STEP -> {
                    sink.captureNext(argument);

                    return;
                }
                case EXIT_STEP -> sink.exit();
                default -> throw Exceptions.newIllegalStateException("Unchecked input script step: {0}", step);
            }
        }
    }
}
