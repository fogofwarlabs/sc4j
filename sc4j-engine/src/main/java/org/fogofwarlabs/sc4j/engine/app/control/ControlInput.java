package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.app.InjectedInput;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Implements the input operations that the domain {@code Input} and the script object {@code control} share, and the lookups of their key,
 * button and modifier names. Positions are framebuffer pixels. A pressed key or button stays down until an operation or {@link #releaseHeld()}
 * releases it.
 */
final class ControlInput {
    /**
     * The wheel distance of one notch in pixels.
     */
    private static final double WHEEL_NOTCH_PIXELS = 100.0;

    /**
     * The names of the modifier keys without a side. They select the left key.
     */
    private static final @NotNull Set<@NotNull String> SIDED_KEYS = Set.of("Shift", "Control", "Alt", "Meta");
    private static final @NotNull String LEFT_SIDE = "Left";

    /**
     * Finds a key by its {@code KeyboardEvent.code}, such as {@code KeyQ}, by the character it types, such as {@code q}, or by the name of a
     * modifier without a side, such as {@code Shift}, which selects the left key.
     *
     * @param name the code, the character or the name
     * @return the key, or {@code null} if there is none
     */
    static @Nullable Key findKey(@NotNull String name) {
        if (name.codePointCount(0, name.length()) == 1) {
            return Key.findOfCharacter(name.codePointAt(0));
        }

        return Key.findOfCode(SIDED_KEYS.contains(name) ? name + LEFT_SIDE : name);
    }

    /**
     * Finds a pointer button by its name.
     *
     * @param name {@code left}, {@code middle}, {@code right}, {@code back} or {@code forward}
     * @return the button, or {@code null} for another name
     */
    static @Nullable PointerButton findButton(@NotNull String name) {
        return switch (name) {
            case "left" -> PointerButton.LEFT;
            case "middle" -> PointerButton.MIDDLE;
            case "right" -> PointerButton.RIGHT;
            case "back" -> PointerButton.BUTTON_4;
            case "forward" -> PointerButton.BUTTON_5;
            default -> null;
        };
    }

    /**
     * Finds a modifier by its name.
     *
     * @param name {@code shift}, {@code control}, {@code alt}, {@code meta}, {@code capsLock} or {@code numLock}
     * @return the modifier, or {@code null} for another name
     */
    static @Nullable KeyModifier findModifier(@NotNull String name) {
        return switch (name) {
            case "shift" -> KeyModifier.SHIFT;
            case "control" -> KeyModifier.CONTROL;
            case "alt" -> KeyModifier.ALT;
            case "meta" -> KeyModifier.SUPER;
            case "capsLock" -> KeyModifier.CAPS_LOCK;
            case "numLock" -> KeyModifier.NUM_LOCK;
            default -> null;
        };
    }


    private final @NotNull InjectedInput input;

    private boolean pressed;

    /**
     * Creates a {@link ControlInput} instance.
     *
     * @param input the injected input that receives the events
     */
    ControlInput(@NotNull InjectedInput input) {
        this.input = input;

        this.pressed = false;
    }


    /**
     * Moves the pointer.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     */
    void movePointer(float x, float y) {
        this.input.movePointer(x, y);
    }

    /**
     * Moves the pointer and presses a button.
     *
     * @param x         the framebuffer column
     * @param y         the framebuffer row
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    void pressButton(float x, float y, @NotNull PointerButton button, int modifiers) {
        this.pressed = true;

        this.input.movePointer(x, y);
        this.input.pressButton(button, modifiers);
    }

    /**
     * Moves the pointer and releases a button.
     *
     * @param x         the framebuffer column
     * @param y         the framebuffer row
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    void releaseButton(float x, float y, @NotNull PointerButton button, int modifiers) {
        this.input.movePointer(x, y);
        this.input.releaseButton(button, modifiers);
    }

    /**
     * Releases a button at the current pointer position. Does nothing if the button is not down.
     *
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    void releaseHeldButton(@NotNull PointerButton button, int modifiers) {
        if (this.input.isButtonDown(button)) {
            this.input.releaseButton(button, modifiers);
        }
    }

    /**
     * Moves the pointer and scrolls the wheel. One notch of the wheel is 100 pixels.
     *
     * @param x      the framebuffer column
     * @param y      the framebuffer row
     * @param deltaX the horizontal distance in pixels, positive to the right
     * @param deltaY the vertical distance in pixels, positive downwards
     */
    void scroll(float x, float y, double deltaX, double deltaY) {
        this.input.movePointer(x, y);
        this.input.scrollWheel(deltaX / WHEEL_NOTCH_PIXELS, -deltaY / WHEEL_NOTCH_PIXELS);
    }

    /**
     * Presses a key. A key that is down already is repeated.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    void pressKey(@NotNull Key key, int modifiers) {
        if (this.input.isKeyDown(key)) {
            this.repeatKey(key, modifiers);

            return;
        }

        this.pressed = true;

        this.input.pressKey(key, modifiers);
    }

    /**
     * Sends a repeat event of a key.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    void repeatKey(@NotNull Key key, int modifiers) {
        this.input.repeatKey(key, modifiers);
    }

    /**
     * Presses a key and types its character ({@link Key#findTypedCharacter}). A key that is down already is repeated.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    void typeKey(@NotNull Key key, int modifiers) {
        int character = key.findTypedCharacter(modifiers);

        this.pressKey(key, modifiers);

        if (character != 0) {
            this.input.typeCharacter(character);
        }
    }

    /**
     * Releases a key.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    void releaseKey(@NotNull Key key, int modifiers) {
        this.input.releaseKey(key, modifiers);
    }

    /**
     * Releases a key. Does nothing if the key is not down.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    void releaseHeldKey(@NotNull Key key, int modifiers) {
        if (this.input.isKeyDown(key)) {
            this.input.releaseKey(key, modifiers);
        }
    }

    /**
     * Types the characters of a text except its control characters.
     *
     * @param text the text
     */
    void typeText(@NotNull String text) {
        text.codePoints().filter(codePoint -> !Character.isISOControl(codePoint)).forEach(this.input::typeCharacter);
    }

    /**
     * Releases all held keys and buttons if an operation pressed a key or button since the last call.
     */
    void releaseHeld() {
        if (!this.pressed) {
            return;
        }

        this.pressed = false;

        this.input.releaseAll();
    }
}
