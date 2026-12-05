package org.fogofwarlabs.sc4j.engine.client.input;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds the key bindings of one input mode: each {@link Hotkey}, a physical key or a character, with an exact set of the compared modifiers
 * binds at most one action. A key event matches the binding of its key and of its modifiers within the compared mask (the other modifiers, for
 * example Caps Lock, do not matter), else the binding of the character its key types on the keyboard layout ({@link InputEvent#getKeyCharacter},
 * a letter in either case) and of its modifiers; a repeat matches only a repeatable binding.
 * <p>
 * A lookup of a physical key is an array read; a lookup of a character goes through the few character bindings. Neither allocates.
 *
 * @param <A> the action class
 */
public final class KeyBindingTable<A> {
    /**
     * The modifiers a table compares by default: Shift, Control, Alt and Super.
     */
    public static final int DEFAULT_COMPARED_MODIFIERS = KeyModifier.SHIFT.getMask() | KeyModifier.CONTROL.getMask() | KeyModifier.ALT.getMask() |
                                                         KeyModifier.SUPER.getMask();

    private static final int MODIFIER_SLOTS = KeyModifier.ALL_MASK + 1;

    private final int comparedModifiers;

    private final @Nullable KeyBinding<A> @NotNull [] slots;
    private final @NotNull List<KeyBinding<A>> characterBindings;
    private final @NotNull List<KeyBinding<A>> bindings;

    /**
     * Creates an empty {@link KeyBindingTable} instance that compares {@link #DEFAULT_COMPARED_MODIFIERS}.
     */
    public KeyBindingTable() {
        this(DEFAULT_COMPARED_MODIFIERS);
    }

    /**
     * Creates an empty {@link KeyBindingTable} instance.
     *
     * @param comparedModifiers the modifier mask a key event and a binding must agree on ({@link KeyModifier#getMask()} bits)
     */
    @SuppressWarnings("unchecked")
    public KeyBindingTable(int comparedModifiers) {
        this.comparedModifiers = comparedModifiers & KeyModifier.ALL_MASK;

        this.slots             = (KeyBinding<A>[]) new KeyBinding<?>[Key.values().length * MODIFIER_SLOTS];
        this.characterBindings = new ArrayList<>();
        this.bindings          = new ArrayList<>();
    }

    /**
     * @return the modifier mask a key event and a binding must agree on
     */
    public int getComparedModifiers() {
        return this.comparedModifiers;
    }

    /**
     * @return the bindings in the order they were bound, without the replaced ones
     */
    public @NotNull List<KeyBinding<A>> getBindings() {
        return Collections.unmodifiableList(this.bindings);
    }


    /**
     * Binds a physical key with modifiers to an action, replacing an earlier binding of the same key and compared modifiers.
     *
     * @param key        the key
     * @param modifiers  the modifier mask the key needs; only the compared modifiers count
     * @param action     the action
     * @param repeatable whether a key repeat also produces the action
     * @return the created binding
     * @throws IllegalArgumentException if the key is {@link Key#UNKNOWN}
     */
    public @NotNull KeyBinding<A> bind(@NotNull Key key, int modifiers, @NotNull A action, boolean repeatable) {
        return this.bind(Hotkey.of(key, modifiers), action, repeatable);
    }

    /**
     * Binds a hotkey, a physical key or a character, to an action, replacing an earlier binding of the same key or character and compared
     * modifiers.
     *
     * @param hotkey     the hotkey; only its compared modifiers count
     * @param action     the action
     * @param repeatable whether a key repeat also produces the action
     * @return the created binding
     */
    public @NotNull KeyBinding<A> bind(@NotNull Hotkey hotkey, @NotNull A action, boolean repeatable) {
        Hotkey compared = hotkey.withModifiers(hotkey.getModifiers() & this.comparedModifiers);
        KeyBinding<A> binding = new KeyBinding<>(compared, action, repeatable);

        this.unbind(compared);

        if (compared.isCharacter()) {
            this.characterBindings.add(binding);
        } else {
            this.slots[this.getSlot(compared.getKey(), compared.getModifiers())] = binding;
        }

        this.bindings.add(binding);

        return binding;
    }

    /**
     * Removes the binding of a physical key with modifiers.
     *
     * @param key       the key
     * @param modifiers the modifier mask the key needs; only the compared modifiers count
     * @return the removed binding, or {@code null} if the key with these modifiers was not bound
     */
    public @Nullable KeyBinding<A> unbind(@NotNull Key key, int modifiers) {
        return key != Key.UNKNOWN ? this.unbind(Hotkey.of(key, modifiers)) : null;
    }

    /**
     * Removes the binding of a hotkey.
     *
     * @param hotkey the hotkey; only its compared modifiers count
     * @return the removed binding, or {@code null} if the hotkey was not bound
     */
    public @Nullable KeyBinding<A> unbind(@NotNull Hotkey hotkey) {
        KeyBinding<A> removed = this.find(hotkey);

        if (removed == null) {
            return null;
        }

        if (hotkey.isCharacter()) {
            this.characterBindings.remove(removed);
        } else {
            this.slots[this.getSlot(hotkey.getKey(), hotkey.getModifiers())] = null;
        }

        this.bindings.remove(removed);

        return removed;
    }

    /**
     * Finds the binding of a hotkey.
     *
     * @param hotkey the hotkey; only its compared modifiers count
     * @return the binding of the same key or character and compared modifiers, or {@code null} if the hotkey is not bound
     */
    public @Nullable KeyBinding<A> find(@NotNull Hotkey hotkey) {
        int modifiers = hotkey.getModifiers() & this.comparedModifiers;

        if (!hotkey.isCharacter()) {
            return this.slots[this.getSlot(hotkey.getKey(), modifiers)];
        }

        int character = Hotkey.foldCase(hotkey.getCharacter());

        for (int index = 0; index < this.characterBindings.size(); index++) {
            KeyBinding<A> binding = this.characterBindings.get(index);
            Hotkey bound = binding.getHotkey();

            if (Hotkey.foldCase(bound.getCharacter()) == character && bound.getModifiers() == modifiers) {
                return binding;
            }
        }

        return null;
    }

    /**
     * Finds the binding a key event produces: the binding of its physical key, else the binding of the character its key types on the keyboard
     * layout.
     *
     * @param event the event
     * @return the binding of a key press or repeat, or {@code null} for a release, another event or no binding
     */
    public @Nullable KeyBinding<A> find(@NotNull InputEvent event) {
        if (!event.isKeyDown()) {
            return null;
        }

        int modifiers = event.getModifiers() & this.comparedModifiers;
        KeyBinding<A> binding = this.slots[this.getSlot(event.getKey(), modifiers)];

        if (binding == null && event.getKeyCharacter() != Hotkey.NO_CHARACTER) {
            binding = this.findCharacterBinding(event, modifiers);
        }

        if (binding == null || event.getType() == InputEvent.Type.KEY_REPEATED && !binding.isRepeatable()) {
            return null;
        }

        return binding;
    }

    /**
     * Finds the binding a press or repeat of a physical key produces.
     *
     * @param key       the key
     * @param modifiers the modifier mask of the event
     * @param repeat    whether the event is a key repeat
     * @return the binding, or {@code null} if the key with these modifiers is not bound or the event is a repeat of a binding that does not repeat
     */
    public @Nullable KeyBinding<A> find(@NotNull Key key, int modifiers, boolean repeat) {
        KeyBinding<A> binding = this.slots[this.getSlot(key, modifiers)];

        if (binding == null || repeat && !binding.isRepeatable()) {
            return null;
        }

        return binding;
    }

    private @Nullable KeyBinding<A> findCharacterBinding(@NotNull InputEvent event, int modifiers) {
        for (int index = 0; index < this.characterBindings.size(); index++) {
            KeyBinding<A> binding = this.characterBindings.get(index);

            if (binding.getModifiers() == modifiers && binding.getHotkey().isKeyOf(event)) {
                return binding;
            }
        }

        return null;
    }

    private int getSlot(@NotNull Key key, int modifiers) {
        return key.ordinal() * MODIFIER_SLOTS + (modifiers & this.comparedModifiers);
    }
}
