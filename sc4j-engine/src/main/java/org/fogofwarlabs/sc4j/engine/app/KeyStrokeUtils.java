package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.manifest.settings.KeyBindings;
import org.fogofwarlabs.sc4j.manifest.settings.KeyStroke;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Maps the key strokes of a mod's key binding settings ({@link KeyStroke}, {@link KeyBindings}) onto the client's hotkeys ({@link Hotkey}) and
 * back: a named key becomes the physical {@link Key} of that name, the key of a character becomes a hotkey of that character, which a key
 * event matches when its key types the character on the player's keyboard layout. The modifier masks map bit for bit.
 */
public final class KeyStrokeUtils {
    /**
     * The modifiers a key stroke holds: Shift, Control, Alt and Super.
     */
    private static final int STROKE_MODIFIERS = KeyModifier.SHIFT.getMask() | KeyModifier.CONTROL.getMask() | KeyModifier.ALT.getMask() |
                                                KeyModifier.SUPER.getMask();

    /**
     * Converts a key stroke to a hotkey.
     *
     * @param stroke the key stroke
     * @return the hotkey of the named key or of the character with the stroke's modifiers, or {@code null} if the stroke names a key the client
     *         does not know
     */
    public static @Nullable Hotkey toHotkey(@NotNull KeyStroke stroke) {
        if (stroke.isCharacter()) {
            return Hotkey.ofCharacter(stroke.getCharacter(), stroke.getModifiers());
        }

        Key key = findKey(stroke.findKeyName());

        return key != null ? Hotkey.of(key, stroke.getModifiers()) : null;
    }

    /**
     * Converts a hotkey to a key stroke; modifiers a key stroke does not hold (the lock keys) are left out.
     *
     * @param hotkey the hotkey
     * @return the key stroke of the hotkey's key name or character with its modifiers
     */
    public static @NotNull KeyStroke toKeyStroke(@NotNull Hotkey hotkey) {
        int modifiers = hotkey.getModifiers() & STROKE_MODIFIERS;

        if (hotkey.isCharacter()) {
            return KeyStroke.ofCharacter(hotkey.getCharacter(), modifiers);
        }

        return KeyStroke.of(hotkey.getKey().name(), modifiers);
    }

    /**
     * Finds the hotkey bound to an action of a mod's key bindings.
     *
     * @param bindings the key bindings
     * @param action   the action's name, as the game names it
     * @return the hotkey, or {@code null} if the action is not bound or its key is unknown to the client
     */
    public static @Nullable Hotkey findHotkey(@NotNull KeyBindings bindings, @NotNull String action) {
        KeyStroke stroke = bindings.find(action);

        return stroke != null ? toHotkey(stroke) : null;
    }

    private static @Nullable Key findKey(@Nullable String keyName) {
        for (Key key : Key.values()) {
            if (key != Key.UNKNOWN && key.name().equals(keyName)) {
                return key;
            }
        }

        return null;
    }

    private KeyStrokeUtils() {
    }
}
