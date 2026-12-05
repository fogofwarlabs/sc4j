package org.fogofwarlabs.sc4j.engine.client.input;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Holds the key of a binding with the modifiers it needs: either a physical {@link Key} ({@link #of}), which a key event of that key matches
 * on every layout, or a character ({@link #ofCharacter}), which a key event matches whose key types that character on the keyboard layout
 * ({@link InputEvent#getKeyCharacter}), for a game whose bindings name the typed character. Letters of a character hotkey match in either case.
 * The modifier mask's bits are those of {@link KeyModifier}; a mod's key stroke setting maps onto a hotkey bit for bit.
 */
public final class Hotkey {
    /**
     * The character of a hotkey of a physical key: none.
     */
    public static final int NO_CHARACTER = 0;

    /**
     * Creates a {@link Hotkey} instance of a physical key without modifiers.
     *
     * @param key the key
     * @return the created {@link Hotkey} instance
     * @throws IllegalArgumentException if the key is {@link Key#UNKNOWN}
     */
    public static @NotNull Hotkey of(@NotNull Key key) {
        return of(key, 0);
    }

    /**
     * Creates a {@link Hotkey} instance of a physical key.
     *
     * @param key       the key
     * @param modifiers the modifier mask the key needs ({@link KeyModifier#getMask()} bits)
     * @return the created {@link Hotkey} instance
     * @throws IllegalArgumentException if the key is {@link Key#UNKNOWN}
     */
    public static @NotNull Hotkey of(@NotNull Key key, int modifiers) {
        if (key == Key.UNKNOWN) {
            throw Exceptions.newIllegalArgumentException("An unknown key is no hotkey");
        }

        return new Hotkey(key, NO_CHARACTER, modifiers & KeyModifier.ALL_MASK);
    }

    /**
     * Creates a {@link Hotkey} instance of a character.
     *
     * @param character the Unicode code point the key types, a printable character
     * @param modifiers the modifier mask the key needs ({@link KeyModifier#getMask()} bits)
     * @return the created {@link Hotkey} instance
     * @throws IllegalArgumentException if the code point is no printable character
     */
    public static @NotNull Hotkey ofCharacter(int character, int modifiers) {
        if (!Character.isValidCodePoint(character) || Character.isISOControl(character) || Character.getType(character) == Character.SURROGATE) {
            throw Exceptions.newIllegalArgumentException("Invalid hotkey character: {0}", character);
        }

        return new Hotkey(Key.UNKNOWN, character, modifiers & KeyModifier.ALL_MASK);
    }

    /**
     * Folds the case of a character the way a character hotkey compares it: a letter of either case gives the same value.
     *
     * @param character the Unicode code point
     * @return the folded code point
     */
    static int foldCase(int character) {
        return Character.toLowerCase(Character.toUpperCase(character));
    }


    private final @NotNull Key key;
    private final int character;
    private final int modifiers;

    private Hotkey(@NotNull Key key, int character, int modifiers) {
        this.key       = key;
        this.character = character;
        this.modifiers = modifiers;
    }

    /**
     * @return the physical key, or {@link Key#UNKNOWN} for a hotkey of a character
     */
    public @NotNull Key getKey() {
        return this.key;
    }

    /**
     * @return the Unicode code point of the character, or {@link #NO_CHARACTER} for a hotkey of a physical key
     */
    public int getCharacter() {
        return this.character;
    }

    /**
     * @return {@code true} if the hotkey is a character, {@code false} if it is a physical key
     */
    public boolean isCharacter() {
        return this.character != NO_CHARACTER;
    }

    /**
     * @return the modifier mask the key needs ({@link KeyModifier#getMask()} bits)
     */
    public int getModifiers() {
        return this.modifiers;
    }

    /**
     * Finds the physical key of the hotkey on a US layout, for example to press it in a script or to name it.
     *
     * @return the physical key, or the key that types the character on a US layout ({@link Key#findOfCharacter}); {@code null} if no key types it
     */
    public @Nullable Key findDefaultKey() {
        return this.isCharacter() ? Key.findOfCharacter(this.character) : this.key;
    }


    /**
     * Creates a {@link Hotkey} instance of the same key or character with other modifiers.
     *
     * @param modifiers the modifier mask the key needs ({@link KeyModifier#getMask()} bits)
     * @return the created {@link Hotkey} instance
     */
    public @NotNull Hotkey withModifiers(int modifiers) {
        return new Hotkey(this.key, this.character, modifiers & KeyModifier.ALL_MASK);
    }

    /**
     * Returns whether a key press or repeat is the key of the hotkey, its modifiers aside: the same physical key, or a key that types the
     * character on the keyboard layout (a letter in either case).
     *
     * @param event the event
     * @return {@code true} if the event is a key press or repeat of the hotkey's key, {@code false} otherwise
     */
    public boolean isKeyOf(@NotNull InputEvent event) {
        if (!event.isKeyDown()) {
            return false;
        }

        if (!this.isCharacter()) {
            return event.getKey() == this.key;
        }

        return event.getKeyCharacter() != NO_CHARACTER && foldCase(event.getKeyCharacter()) == foldCase(this.character);
    }


    /**
     * Compares this hotkey with another object.
     *
     * @param other the object
     * @return {@code true} if the object is a hotkey of the same key or character (a letter in either case) and modifiers, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof Hotkey hotkey && hotkey.key == this.key && foldCase(hotkey.character) == foldCase(this.character) &&
               hotkey.modifiers == this.modifiers;
    }

    /**
     * @return the hash code of the key or folded character and modifiers
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.key, foldCase(this.character), this.modifiers);
    }

    /**
     * @return the modifier names in mask order and the key name or quoted character, joined by {@code +}, for example {@code SHIFT+Q} or {@code 'q'}
     */
    @Override
    public @NotNull String toString() {
        StringBuilder text = new StringBuilder();

        for (KeyModifier modifier : KeyModifier.values()) {
            if (modifier.isIn(this.modifiers)) {
                text.append(modifier.name()).append('+');
            }
        }

        if (!this.isCharacter()) {
            return text.append(this.key.name()).toString();
        }

        return text.append('\'').appendCodePoint(this.character).append('\'').toString();
    }
}
