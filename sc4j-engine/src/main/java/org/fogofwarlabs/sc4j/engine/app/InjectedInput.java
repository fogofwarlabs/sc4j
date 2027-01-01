package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Creates the input events of an input script or a client control and passes them to an input listener. It stores the pointer position, which the
 * button and wheel events use, and the keys and buttons that were pressed and not released. Positions are framebuffer pixels and may lie outside the
 * framebuffer.
 * <p>
 * Double presses are detected with the detector of the window, or, after {@link #separateDoublePresses()}, with a separate detector that has the same
 * interval and distance and ignores the presses of the window.
 */
@ApiStatus.Internal
public final class InjectedInput implements StatePart {
    private final @NotNull InputListener listener;
    private final @NotNull DoublePressDetector windowPresses;
    private final @NotNull LongSupplier clock;

    private @NotNull DoublePressDetector doublePresses;

    private final @NotNull Set<@NotNull Key> heldKeys;
    private final @NotNull Set<@NotNull PointerButton> heldButtons;

    private float pointerX;
    private float pointerY;

    /**
     * Creates an {@link InjectedInput} instance with the pointer at (0, 0) and without pressed keys and buttons, which uses the double-press
     * detector of the window.
     *
     * @param listener      receives the events, their positions in framebuffer pixels
     * @param windowPresses the double-press detector of the window
     * @param clock         the clock of the button presses in milliseconds
     */
    InjectedInput(@NotNull InputListener listener, @NotNull DoublePressDetector windowPresses, @NotNull LongSupplier clock) {
        this.listener      = listener;
        this.windowPresses = windowPresses;
        this.clock         = clock;

        this.doublePresses = windowPresses;

        this.heldKeys    = EnumSet.noneOf(Key.class);
        this.heldButtons = EnumSet.noneOf(PointerButton.class);

        this.pointerX = 0;
        this.pointerY = 0;
    }

    /**
     * Returns whether a key is held down.
     *
     * @param key the key
     * @return {@code true} if the key was pressed and not released since, {@code false} otherwise
     */
    public boolean isKeyDown(@NotNull Key key) {
        return this.heldKeys.contains(key);
    }

    /**
     * Returns whether a button is held down.
     *
     * @param button the button
     * @return {@code true} if the button was pressed and not released since, {@code false} otherwise
     */
    public boolean isButtonDown(@NotNull PointerButton button) {
        return this.heldButtons.contains(button);
    }


    /**
     * Uses a separate double-press detector from the next press on. It has the interval and the distance of the detector of the window.
     */
    public void separateDoublePresses() {
        this.doublePresses = new DoublePressDetector();
    }

    /**
     * Presses a key and holds it down.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    public void pressKey(@NotNull Key key, int modifiers) {
        this.heldKeys.add(key);
        this.listener.onInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, modifiers));
    }

    /**
     * Sends a repeat event of a key.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    public void repeatKey(@NotNull Key key, int modifiers) {
        this.listener.onInput(InputEvent.createKey(InputEvent.Type.KEY_REPEATED, key, modifiers));
    }

    /**
     * Releases a key.
     *
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    public void releaseKey(@NotNull Key key, int modifiers) {
        this.heldKeys.remove(key);
        this.listener.onInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, modifiers));
    }

    /**
     * Types a character.
     *
     * @param codePoint the Unicode code point
     */
    public void typeCharacter(int codePoint) {
        this.listener.onInput(InputEvent.createCharacterTyped(codePoint));
    }

    /**
     * Moves the pointer.
     *
     * @param x the framebuffer column
     * @param y the framebuffer row
     */
    public void movePointer(float x, float y) {
        this.pointerX = x;
        this.pointerY = y;

        this.listener.onInput(InputEvent.createPointerMoved(x, y));
    }

    /**
     * Presses a pointer button at the pointer position and holds it down. The press is a double press if it is within the interval and distance of
     * the previous press ({@link DoublePressDetector#press}).
     *
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    public void pressButton(@NotNull PointerButton button, int modifiers) {
        this.doublePresses.setTimeLimit(this.windowPresses.getTimeLimit());
        this.doublePresses.setDistanceLimit(this.windowPresses.getDistanceLimit());

        boolean doublePress = this.doublePresses.press(button, this.clock.getAsLong(),
                                                       (int) Math.floor(this.pointerX), (int) Math.floor(this.pointerY));

        this.heldButtons.add(button);
        this.listener.onInput(InputEvent.createButtonPressed(button, modifiers, this.pointerX, this.pointerY, doublePress));
    }

    /**
     * Releases a pointer button at the pointer position.
     *
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     */
    public void releaseButton(@NotNull PointerButton button, int modifiers) {
        this.heldButtons.remove(button);
        this.listener.onInput(InputEvent.createButtonReleased(button, modifiers, this.pointerX, this.pointerY));
    }

    /**
     * Scrolls the wheel at the pointer position.
     *
     * @param horizontalOffset the horizontal wheel offset
     * @param verticalOffset   the vertical wheel offset
     */
    public void scrollWheel(double horizontalOffset, double verticalOffset) {
        this.listener.onInput(InputEvent.createWheelScrolled(horizontalOffset, verticalOffset, this.pointerX, this.pointerY));
    }

    /**
     * Releases the buttons and then the keys that are held down, without modifiers.
     */
    public void releaseAll() {
        for (PointerButton button : List.copyOf(this.heldButtons)) {
            this.releaseButton(button, 0);
        }

        for (Key key : List.copyOf(this.heldKeys)) {
            this.releaseKey(key, 0);
        }
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the last button presses, which the next one can pair with. The pointer and the held keys and buttons stay as they are.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        return this.doublePresses.savePresses(this.clock);
    }
}
