package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Holds one key with the modifiers it needs, the value of a binding in {@link KeyBindings}. The key is either a named key, the name of a
 * constant of the engine's key enumeration such as {@code A}, {@code F10} or {@code DIGIT_1} ({@link #of}), or the key of a character, any
 * printable Unicode character such as {@code q}, {@code ?} or a Hangul letter ({@link #ofCharacter}), for a game whose bindings name the typed
 * character. The modifier mask's bits follow the engine's key modifiers ({@link #SHIFT}, {@link #CONTROL}, {@link #ALT}, {@link #SUPER}), so a
 * client binds it as it is. Its text form names the modifiers in that order, then the key, joined by {@code +}: {@code control+alt+DELETE};
 * a character stands in single quotes: {@code 'q'}, {@code shift+'+'}.
 */
public final class KeyStroke {
    /**
     * The mask bit of either Shift key.
     */
    public static final int SHIFT = 1;
    /**
     * The mask bit of either Control key.
     */
    public static final int CONTROL = 1 << 1;
    /**
     * The mask bit of either Alt key.
     */
    public static final int ALT = 1 << 2;
    /**
     * The mask bit of either Super (Windows, Command) key.
     */
    public static final int SUPER = 1 << 3;

    /**
     * The character of a named key: none.
     */
    public static final int NO_CHARACTER = -1;

    private static final int ALL_MODIFIERS = SHIFT | CONTROL | ALT | SUPER;
    private static final @NotNull List<@NotNull String> MODIFIER_NAMES = List.of("shift", "control", "alt", "super");

    private static final @NotNull Pattern KEY_NAME_PATTERN = Pattern.compile("[A-Z][A-Z0-9_]*");
    private static final @NotNull String SEPARATOR = "+";
    private static final @NotNull String SEPARATOR_PATTERN = Pattern.quote(SEPARATOR);
    private static final char QUOTE = '\'';

    /**
     * Creates a {@link KeyStroke} instance of a named key.
     *
     * @param keyName   the name of the key, upper-case letters, digits and {@code _}, starting with a letter
     * @param modifiers the modifier mask of {@link #SHIFT}, {@link #CONTROL}, {@link #ALT} and {@link #SUPER} bits
     * @return the created {@link KeyStroke} instance
     * @throws IllegalArgumentException if the key name is not a key name, or the mask holds another bit
     */
    public static @NotNull KeyStroke of(@NotNull String keyName, int modifiers) {
        if (!KEY_NAME_PATTERN.matcher(keyName).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid key name: {0}", keyName);
        }

        checkModifiers(keyName, modifiers);

        return new KeyStroke(keyName, NO_CHARACTER, modifiers);
    }

    /**
     * Creates a {@link KeyStroke} instance of the key of a character.
     *
     * @param character the Unicode code point of the character, a printable one: no control character, surrogate or unassigned code point
     * @param modifiers the modifier mask of {@link #SHIFT}, {@link #CONTROL}, {@link #ALT} and {@link #SUPER} bits
     * @return the created {@link KeyStroke} instance
     * @throws IllegalArgumentException if the code point is no printable character, or the mask holds another bit
     */
    public static @NotNull KeyStroke ofCharacter(int character, int modifiers) {
        if (!isPrintable(character)) {
            throw Exceptions.newIllegalArgumentException("Invalid key character: {0}", character);
        }

        checkModifiers(Character.toString(character), modifiers);

        return new KeyStroke(null, character, modifiers);
    }

    /**
     * Parses the text form of a key stroke: modifier names in any order and case, then the key name or the quoted character, joined by {@code +}.
     *
     * @param text the text, such as {@code control+alt+DELETE} or {@code shift+'q'}
     * @return the key stroke, or {@code null} if the text is not a key stroke
     */
    public static @Nullable KeyStroke parse(@NotNull String text) {
        int characterStart = findCharacterStart(text);
        String modifierText = characterStart < 0 ? text : text.substring(0, characterStart) + QUOTE;
        String[] parts = modifierText.split(SEPARATOR_PATTERN, -1);
        String keyName = parts[parts.length - 1];
        int modifiers = 0;

        if (characterStart < 0 && !KEY_NAME_PATTERN.matcher(keyName).matches()) {
            return null;
        }

        for (int index = 0; index < parts.length - 1; index++) {
            int modifier = MODIFIER_NAMES.indexOf(parts[index].toLowerCase(Locale.ROOT));

            if (modifier < 0 || (modifiers & 1 << modifier) != 0) {
                return null;
            }

            modifiers |= 1 << modifier;
        }

        if (characterStart >= 0) {
            return new KeyStroke(null, text.codePointAt(characterStart + 1), modifiers);
        }

        return new KeyStroke(keyName, NO_CHARACTER, modifiers);
    }

    /**
     * Finds where the quoted character of a text form starts: a quote, one printable character and a quote that ends the text, at the start of
     * the text or after a separator.
     *
     * @param text the text form
     * @return the index of the opening quote, or {@code -1} if the text does not end with a quoted character
     */
    private static int findCharacterStart(@NotNull String text) {
        int closing = text.length() - 1;

        if (closing < 2 || text.charAt(closing) != QUOTE) {
            return -1;
        }

        int character = text.codePointBefore(closing);
        int opening = closing - Character.charCount(character) - 1;

        if (opening < 0 || text.charAt(opening) != QUOTE || !isPrintable(character)) {
            return -1;
        }

        return opening == 0 || text.startsWith(SEPARATOR, opening - 1) ? opening : -1;
    }

    private static boolean isPrintable(int character) {
        if (!Character.isValidCodePoint(character) || Character.isISOControl(character)) {
            return false;
        }

        int type = Character.getType(character);

        return type != Character.SURROGATE && type != Character.UNASSIGNED;
    }

    private static void checkModifiers(@NotNull String key, int modifiers) {
        if ((modifiers & ~ALL_MODIFIERS) != 0) {
            throw Exceptions.newIllegalArgumentException("Invalid modifier mask of the key {0}: {1}", key, modifiers);
        }
    }


    private final @Nullable String keyName;
    private final int character;
    private final int modifiers;

    private KeyStroke(@Nullable String keyName, int character, int modifiers) {
        this.keyName   = keyName;
        this.character = character;
        this.modifiers = modifiers;
    }

    /**
     * @return the name of a named key, the name of a constant of the engine's key enumeration, or {@code null} for the key of a character
     */
    public @Nullable String findKeyName() {
        return this.keyName;
    }

    /**
     * @return the Unicode code point of the character of the key, or {@link #NO_CHARACTER} for a named key
     */
    public int getCharacter() {
        return this.character;
    }

    /**
     * @return {@code true} if the key is the key of a character, {@code false} if it is a named key
     */
    public boolean isCharacter() {
        return this.character != NO_CHARACTER;
    }

    /**
     * @return the modifier mask the key needs, of {@link #SHIFT}, {@link #CONTROL}, {@link #ALT} and {@link #SUPER} bits
     */
    public int getModifiers() {
        return this.modifiers;
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two key strokes are equal when their key or character and their modifiers are equal.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof KeyStroke stroke && Objects.equals(stroke.keyName, this.keyName) && stroke.character == this.character &&
               stroke.modifiers == this.modifiers;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the key or character and the modifiers, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.keyName, this.character, this.modifiers);
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the text form: the modifier names in mask order, then the key name or the quoted character, joined by {@code +}.
     */
    @Override
    public @NotNull String toString() {
        StringBuilder text = new StringBuilder();

        for (int modifier = 0; modifier < MODIFIER_NAMES.size(); modifier++) {
            if ((this.modifiers & 1 << modifier) != 0) {
                text.append(MODIFIER_NAMES.get(modifier)).append(SEPARATOR);
            }
        }

        if (this.keyName != null) {
            return text.append(this.keyName).toString();
        }

        return text.append(QUOTE).appendCodePoint(this.character).append(QUOTE).toString();
    }
}
