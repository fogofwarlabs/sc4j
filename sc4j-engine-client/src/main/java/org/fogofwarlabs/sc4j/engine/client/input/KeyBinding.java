package org.fogofwarlabs.sc4j.engine.client.input;

import org.jetbrains.annotations.NotNull;

/**
 * Binds one {@link Hotkey}, a physical key or a character with its modifiers, to an action of a {@link KeyBindingTable}.
 *
 * @param <A> the action class
 */
public final class KeyBinding<A> {
    private final @NotNull Hotkey hotkey;
    private final @NotNull A action;
    private final boolean repeatable;

    /**
     * Creates a {@link KeyBinding} instance.
     *
     * @param hotkey     the hotkey with the modifiers it needs
     * @param action     the bound action
     * @param repeatable whether a key repeat also produces the action
     */
    KeyBinding(@NotNull Hotkey hotkey, @NotNull A action, boolean repeatable) {
        this.hotkey     = hotkey;
        this.action     = action;
        this.repeatable = repeatable;
    }

    /**
     * @return the hotkey with the modifiers it needs
     */
    public @NotNull Hotkey getHotkey() {
        return this.hotkey;
    }

    /**
     * @return the physical key, or {@link Key#UNKNOWN} for a binding of a character
     */
    public @NotNull Key getKey() {
        return this.hotkey.getKey();
    }

    /**
     * @return the modifier mask the key needs ({@link KeyModifier#getMask()} bits)
     */
    public int getModifiers() {
        return this.hotkey.getModifiers();
    }

    /**
     * @return the bound action
     */
    public @NotNull A getAction() {
        return this.action;
    }

    /**
     * @return {@code true} if a key repeat also produces the action, {@code false} otherwise
     */
    public boolean isRepeatable() {
        return this.repeatable;
    }
}
