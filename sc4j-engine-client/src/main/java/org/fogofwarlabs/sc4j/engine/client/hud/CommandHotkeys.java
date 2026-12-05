package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Holds the hotkeys of the command card buttons that a {@link StandardCommandCardSource} creates: one {@link Hotkey} per content type (the train
 * or build button of a unit type, the research button of a tech or an upgrade) and the hotkeys of the rally and cancel buttons. The game fills
 * it from its key bindings, so the hotkeys follow the player's language and choice: a physical key, or the character a key types on the
 * player's keyboard layout. A button without a hotkey has none.
 */
public final class CommandHotkeys {
    private final @NotNull Map<@NotNull ContentType, @NotNull Hotkey> typeHotkeys;

    private @Nullable Hotkey rallyHotkey;
    private @Nullable Hotkey cancelHotkey;

    /**
     * Creates a {@link CommandHotkeys} instance without hotkeys.
     */
    public CommandHotkeys() {
        this.typeHotkeys = new HashMap<>();

        this.rallyHotkey  = null;
        this.cancelHotkey = null;
    }

    /**
     * Finds the hotkey of the button that makes a content type: trains or builds a unit type, researches a tech or an upgrade.
     *
     * @param type the content type
     * @return the hotkey, or {@code null} for none
     */
    public @Nullable Hotkey findHotkey(@NotNull ContentType type) {
        return this.typeHotkeys.get(type);
    }

    /**
     * Sets the hotkey of the button that makes a content type: trains or builds a unit type, researches a tech or an upgrade.
     *
     * @param type   the content type
     * @param hotkey the hotkey, or {@code null} for none
     */
    public void setHotkey(@NotNull ContentType type, @Nullable Hotkey hotkey) {
        if (hotkey != null) {
            this.typeHotkeys.put(type, hotkey);
        } else {
            this.typeHotkeys.remove(type);
        }
    }

    /**
     * @return the hotkey of the rally button, or {@code null} for none
     */
    public @Nullable Hotkey getRallyHotkey() {
        return this.rallyHotkey;
    }

    /**
     * Sets the hotkey of the rally button.
     *
     * @param rallyHotkey the hotkey, or {@code null} for none
     */
    public void setRallyHotkey(@Nullable Hotkey rallyHotkey) {
        this.rallyHotkey = rallyHotkey;
    }

    /**
     * @return the hotkey of the cancel button, or {@code null} for none
     */
    public @Nullable Hotkey getCancelHotkey() {
        return this.cancelHotkey;
    }

    /**
     * Sets the hotkey of the cancel button.
     *
     * @param cancelHotkey the hotkey, or {@code null} for none
     */
    public void setCancelHotkey(@Nullable Hotkey cancelHotkey) {
        this.cancelHotkey = cancelHotkey;
    }
}
