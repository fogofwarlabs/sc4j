package org.fogofwarlabs.sc4j.engine.client.input;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Describes one input event of a window: a key press, repeat or release, a typed character, a pointer movement, a pointer button press or
 * release, a wheel movement, an update of the input method's composition, or files dropped onto the window. Pointer positions are in
 * framebuffer pixels; the source of the events converts window coordinates.
 * <p>
 * Each kind of event has its own factory; a getter that does not apply to the event's {@link Type} returns its neutral value
 * ({@link Key#UNKNOWN}, {@code null}, {@code 0}, {@code false}, an empty text or an empty list).
 */
public final class InputEvent {
    /**
     * Names the kind of an input event.
     */
    public enum Type {
        /**
         * A key went down.
         */
        KEY_PRESSED,
        /**
         * A held key repeats.
         */
        KEY_REPEATED,
        /**
         * A key went up.
         */
        KEY_RELEASED,
        /**
         * A character was typed (after the keyboard layout and input method).
         */
        CHARACTER_TYPED,
        /**
         * The pointer moved.
         */
        POINTER_MOVED,
        /**
         * A pointer button went down.
         */
        BUTTON_PRESSED,
        /**
         * A pointer button went up.
         */
        BUTTON_RELEASED,
        /**
         * The wheel moved.
         */
        WHEEL_SCROLLED,
        /**
         * The input method shows another composition in place of the previous one ({@link #findComposition}); an empty text ends it.
         */
        COMPOSITION_CHANGED,
        /**
         * The input method's composed text is final ({@link #getText}) and replaces the composition as typed text.
         */
        COMPOSITION_COMMITTED,
        /**
         * The input method dropped its composition without text.
         */
        COMPOSITION_CANCELLED,
        /**
         * Files and folders were dropped onto the window at the pointer ({@link #getFiles}, {@link #getFolders}).
         */
        FILES_DROPPED
    }

    /**
     * Creates an {@link InputEvent} instance of a key press, repeat or release, with the character the key types on a US layout
     * ({@link Key#getDefaultCharacter}).
     *
     * @param type      {@link Type#KEY_PRESSED}, {@link Type#KEY_REPEATED} or {@link Type#KEY_RELEASED}
     * @param key       the key
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return the created {@link InputEvent} instance
     * @throws IllegalArgumentException if the type is not a key type
     */
    public static @NotNull InputEvent createKey(@NotNull Type type, @NotNull Key key, int modifiers) {
        return createKey(type, key, key.getDefaultCharacter(), modifiers);
    }

    /**
     * Creates an {@link InputEvent} instance of a key press, repeat or release.
     *
     * @param type         {@link Type#KEY_PRESSED}, {@link Type#KEY_REPEATED} or {@link Type#KEY_RELEASED}
     * @param key          the key
     * @param keyCharacter the character the key types on the keyboard layout without modifiers, or {@code 0} for a key that types none
     * @param modifiers    the modifier mask ({@link KeyModifier#getMask()} bits)
     * @return the created {@link InputEvent} instance
     * @throws IllegalArgumentException if the type is not a key type
     */
    public static @NotNull InputEvent createKey(@NotNull Type type, @NotNull Key key, int keyCharacter, int modifiers) {
        if (type != Type.KEY_PRESSED && type != Type.KEY_REPEATED && type != Type.KEY_RELEASED) {
            throw Exceptions.newIllegalArgumentException("Not a key event type: {0}", type);
        }

        return new InputEvent(type,
                              key, keyCharacter, modifiers, 0,
                              null, 0, 0, false,
                              0, 0,
                              null, "", List.of(), List.of());
    }

    /**
     * Creates an {@link InputEvent} instance of a typed character.
     *
     * @param codePoint the Unicode code point
     * @return the created {@link InputEvent} instance
     */
    public static @NotNull InputEvent createCharacterTyped(int codePoint) {
        return new InputEvent(Type.CHARACTER_TYPED,
                              Key.UNKNOWN, 0, 0, codePoint,
                              null, 0, 0, false,
                              0, 0,
                              null, "", List.of(), List.of());
    }

    /**
     * Creates an {@link InputEvent} instance of a pointer movement.
     *
     * @param x the framebuffer column of the pointer
     * @param y the framebuffer row of the pointer
     * @return the created {@link InputEvent} instance
     */
    public static @NotNull InputEvent createPointerMoved(float x, float y) {
        return new InputEvent(Type.POINTER_MOVED,
                              Key.UNKNOWN, 0, 0, 0,
                              null, x, y, false,
                              0, 0,
                              null, "", List.of(), List.of());
    }

    /**
     * Creates an {@link InputEvent} instance of a pointer button press.
     *
     * @param button      the button
     * @param modifiers   the modifier mask ({@link KeyModifier#getMask()} bits)
     * @param x           the framebuffer column of the pointer
     * @param y           the framebuffer row of the pointer
     * @param doublePress whether the press completes a double press ({@link DoublePressDetector})
     * @return the created {@link InputEvent} instance
     */
    public static @NotNull InputEvent createButtonPressed(@NotNull PointerButton button, int modifiers, float x, float y, boolean doublePress) {
        return new InputEvent(Type.BUTTON_PRESSED,
                              Key.UNKNOWN, 0, modifiers, 0,
                              button, x, y, doublePress,
                              0, 0,
                              null, "", List.of(), List.of());
    }

    /**
     * Creates an {@link InputEvent} instance of a pointer button release.
     *
     * @param button    the button
     * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
     * @param x         the framebuffer column of the pointer
     * @param y         the framebuffer row of the pointer
     * @return the created {@link InputEvent} instance
     */
    public static @NotNull InputEvent createButtonReleased(@NotNull PointerButton button, int modifiers, float x, float y) {
        return new InputEvent(Type.BUTTON_RELEASED,
                              Key.UNKNOWN, 0, modifiers, 0,
                              button, x, y, false,
                              0, 0,
                              null, "", List.of(), List.of());
    }

    /**
     * Creates an {@link InputEvent} instance of a wheel movement.
     *
     * @param horizontalOffset the horizontal wheel offset, positive to the right
     * @param verticalOffset   the vertical wheel offset, positive away from the user
     * @param x                the framebuffer column of the pointer
     * @param y                the framebuffer row of the pointer
     * @return the created {@link InputEvent} instance
     */
    public static @NotNull InputEvent createWheelScrolled(double horizontalOffset, double verticalOffset, float x, float y) {
        return new InputEvent(Type.WHEEL_SCROLLED,
                              Key.UNKNOWN, 0, 0, 0,
                              null, x, y, false,
                              horizontalOffset, verticalOffset,
                              null, "", List.of(), List.of());
    }

    /**
     * Creates an {@link InputEvent} instance of a changed composition of the input method.
     *
     * @param composition the composition; an empty text ends it
     * @return the created {@link InputEvent} instance
     */
    public static @NotNull InputEvent createCompositionChanged(@NotNull TextComposition composition) {
        return new InputEvent(Type.COMPOSITION_CHANGED,
                              Key.UNKNOWN, 0, 0, 0,
                              null, 0, 0, false,
                              0, 0,
                              composition, "", List.of(), List.of());
    }

    /**
     * Creates an {@link InputEvent} instance of composed text that is final.
     *
     * @param text the result text, possibly empty
     * @return the created {@link InputEvent} instance
     */
    public static @NotNull InputEvent createCompositionCommitted(@NotNull String text) {
        return new InputEvent(Type.COMPOSITION_COMMITTED,
                              Key.UNKNOWN, 0, 0, 0,
                              null, 0, 0, false,
                              0, 0,
                              null, text, List.of(), List.of());
    }

    /**
     * Creates an {@link InputEvent} instance of a composition the input method dropped.
     *
     * @return the created {@link InputEvent} instance
     */
    public static @NotNull InputEvent createCompositionCancelled() {
        return new InputEvent(Type.COMPOSITION_CANCELLED,
                              Key.UNKNOWN, 0, 0, 0,
                              null, 0, 0, false,
                              0, 0,
                              null, "", List.of(), List.of());
    }

    /**
     * Creates an {@link InputEvent} instance of files and folders dropped onto the window.
     *
     * @param files   the dropped files in the platform's order
     * @param folders the dropped folders in the platform's order
     * @param x       the framebuffer column of the pointer
     * @param y       the framebuffer row of the pointer
     * @return the created {@link InputEvent} instance
     * @throws IllegalArgumentException if no file and no folder is given
     */
    public static @NotNull InputEvent createFilesDropped(@NotNull List<@NotNull LocalFile> files, @NotNull List<@NotNull LocalFolder> folders,
                                                         float x, float y) {
        if (files.isEmpty() && folders.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("A drop holds no file and no folder");
        }

        return new InputEvent(Type.FILES_DROPPED,
                              Key.UNKNOWN, 0, 0, 0,
                              null, x, y, false,
                              0, 0,
                              null, "", List.copyOf(files), List.copyOf(folders));
    }


    private final @NotNull Type type;

    private final @NotNull Key key;
    private final int keyCharacter;
    private final int modifiers;
    private final int codePoint;

    private final @Nullable PointerButton button;
    private final float x;
    private final float y;
    private final boolean doublePress;

    private final double horizontalOffset;
    private final double verticalOffset;

    private final @Nullable TextComposition composition;
    private final @NotNull String text;
    private final @NotNull List<@NotNull LocalFile> files;
    private final @NotNull List<@NotNull LocalFolder> folders;

    private InputEvent(@NotNull Type type,
                       @NotNull Key key, int keyCharacter, int modifiers, int codePoint,
                       @Nullable PointerButton button, float x, float y, boolean doublePress,
                       double horizontalOffset, double verticalOffset,
                       @Nullable TextComposition composition, @NotNull String text,
                       @NotNull List<@NotNull LocalFile> files, @NotNull List<@NotNull LocalFolder> folders) {
        this.type = type;

        this.key          = key;
        this.keyCharacter = keyCharacter;
        this.modifiers    = modifiers;
        this.codePoint    = codePoint;

        this.button      = button;
        this.x           = x;
        this.y           = y;
        this.doublePress = doublePress;

        this.horizontalOffset = horizontalOffset;
        this.verticalOffset   = verticalOffset;

        this.composition = composition;
        this.text        = text;
        this.files       = files;
        this.folders     = folders;
    }

    /**
     * @return the kind of the event
     */
    public @NotNull Type getType() {
        return this.type;
    }

    /**
     * @return the key of a key event, otherwise {@link Key#UNKNOWN}
     */
    public @NotNull Key getKey() {
        return this.key;
    }

    /**
     * Returns the character the key of a key event types on the keyboard layout without modifiers, for example {@code a} for {@link Key#Q} on a
     * French layout. A character hotkey ({@link Hotkey#ofCharacter}) matches it.
     *
     * @return the Unicode code point, or {@code 0} for a key that types no character and for another event
     */
    public int getKeyCharacter() {
        return this.keyCharacter;
    }

    /**
     * @return the modifier mask of a key or button event ({@link KeyModifier#getMask()} bits), otherwise {@code 0}
     */
    public int getModifiers() {
        return this.modifiers;
    }

    /**
     * @return the Unicode code point of a typed character, otherwise {@code 0}
     */
    public int getCodePoint() {
        return this.codePoint;
    }

    /**
     * @return the button of a button event, otherwise {@code null}
     */
    public @Nullable PointerButton findButton() {
        return this.button;
    }

    /**
     * @return the framebuffer column of the pointer of a pointer, button, wheel or file drop event, otherwise {@code 0}
     */
    public float getX() {
        return this.x;
    }

    /**
     * @return the framebuffer row of the pointer of a pointer, button, wheel or file drop event, otherwise {@code 0}
     */
    public float getY() {
        return this.y;
    }

    /**
     * @return {@code true} if a button press completes a double press, {@code false} otherwise
     */
    public boolean isDoublePress() {
        return this.doublePress;
    }

    /**
     * @return the horizontal offset of a wheel event, positive to the right, otherwise {@code 0}
     */
    public double getHorizontalOffset() {
        return this.horizontalOffset;
    }

    /**
     * @return the vertical offset of a wheel event, positive away from the user, otherwise {@code 0}
     */
    public double getVerticalOffset() {
        return this.verticalOffset;
    }

    /**
     * @return the composition of a {@link Type#COMPOSITION_CHANGED} event, otherwise {@code null}
     */
    public @Nullable TextComposition findComposition() {
        return this.composition;
    }

    /**
     * @return the final text of a {@link Type#COMPOSITION_COMMITTED} event, otherwise an empty text
     */
    public @NotNull String getText() {
        return this.text;
    }

    /**
     * Returns the dropped files, which may be read for the rest of the run.
     *
     * @return the files of a {@link Type#FILES_DROPPED} event in the platform's order, unmodifiable, otherwise an empty list
     */
    public @NotNull List<@NotNull LocalFile> getFiles() {
        return this.files;
    }

    /**
     * Returns the dropped folders, which may be read with everything in them for the rest of the run.
     *
     * @return the folders of a {@link Type#FILES_DROPPED} event in the platform's order, unmodifiable, otherwise an empty list
     */
    public @NotNull List<@NotNull LocalFolder> getFolders() {
        return this.folders;
    }


    /**
     * Checks whether a modifier is held during a key or button event.
     *
     * @param modifier the modifier
     * @return {@code true} if the event's modifier mask holds the modifier, {@code false} otherwise
     */
    public boolean isModifierDown(@NotNull KeyModifier modifier) {
        return modifier.isIn(this.modifiers);
    }

    /**
     * @return {@code true} if the event is a pointer movement or a button press or release, {@code false} otherwise
     */
    public boolean isPointerEvent() {
        return this.type == Type.POINTER_MOVED || this.type == Type.BUTTON_PRESSED || this.type == Type.BUTTON_RELEASED;
    }

    /**
     * @return {@code true} if the event carries a pointer position (a pointer, button, wheel or file drop event), {@code false} otherwise
     */
    public boolean hasPosition() {
        return this.isPointerEvent() || this.type == Type.WHEEL_SCROLLED || this.type == Type.FILES_DROPPED;
    }

    /**
     * @return {@code true} if the event is a key press, repeat or release, {@code false} otherwise
     */
    public boolean isKeyEvent() {
        return this.type == Type.KEY_PRESSED || this.type == Type.KEY_REPEATED || this.type == Type.KEY_RELEASED;
    }

    /**
     * @return {@code true} if the event is a key press or repeat, {@code false} otherwise
     */
    public boolean isKeyDown() {
        return this.type == Type.KEY_PRESSED || this.type == Type.KEY_REPEATED;
    }

    /**
     * @return {@code true} if the event is a change, commit or cancel of the input method's composition, {@code false} otherwise
     */
    public boolean isCompositionEvent() {
        return this.type == Type.COMPOSITION_CHANGED || this.type == Type.COMPOSITION_COMMITTED || this.type == Type.COMPOSITION_CANCELLED;
    }

    /**
     * Creates a copy of the event at another pointer position.
     *
     * @param x the column of the copy
     * @param y the row of the copy
     * @return the created {@link InputEvent} instance
     */
    public @NotNull InputEvent createAt(float x, float y) {
        return new InputEvent(this.type,
                              this.key, this.keyCharacter, this.modifiers, this.codePoint,
                              this.button, x, y, this.doublePress,
                              this.horizontalOffset, this.verticalOffset,
                              this.composition, this.text, this.files, this.folders);
    }
}
