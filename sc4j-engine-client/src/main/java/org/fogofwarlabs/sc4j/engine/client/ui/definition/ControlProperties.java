package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Holds the engine's control properties. The common properties ({@link #COMMON}: hotkey, default, cancel, hidden, disabled) belong to every
 * control kind and the {@link DialogBuilder} applies them to every widget (the hotkey, default and cancel flags to a text widget only); the
 * others belong to the engine kinds that read them ({@link ControlKinds}).
 */
public final class ControlProperties {
    /**
     * The hotkey of a text widget, one letter or digit of the localized dialog ({@link org.fogofwarlabs.sc4j.engine.client.ui.TextWidget#setHotkey}).
     */
    public static final @NotNull ControlProperty<Key> HOTKEY = ControlProperty.ofHotkey("hotkey");
    /**
     * Whether Enter activates the widget when no focused widget takes it ({@link org.fogofwarlabs.sc4j.engine.client.ui.TextWidget#setDefault}).
     */
    public static final @NotNull ControlProperty<Boolean> DEFAULT = ControlProperty.ofBoolean("default");
    /**
     * Whether Escape activates the widget ({@link org.fogofwarlabs.sc4j.engine.client.ui.TextWidget#setCancel}).
     */
    public static final @NotNull ControlProperty<Boolean> CANCEL = ControlProperty.ofBoolean("cancel");
    /**
     * Whether the widget starts hidden.
     */
    public static final @NotNull ControlProperty<Boolean> HIDDEN = ControlProperty.ofBoolean("hidden");
    /**
     * Whether the widget starts disabled.
     */
    public static final @NotNull ControlProperty<Boolean> DISABLED = ControlProperty.ofBoolean("disabled");
    /**
     * The properties of every control kind, in the order the builder applies them.
     */
    public static final @NotNull List<@NotNull ControlProperty<?>> COMMON = List.of(HOTKEY, DEFAULT, CANCEL, HIDDEN, DISABLED);

    /**
     * Whether a button starts selected, for example the chosen tab ({@link org.fogofwarlabs.sc4j.engine.client.ui.Button#setSelected}).
     */
    public static final @NotNull ControlProperty<Boolean> SELECTED = ControlProperty.ofBoolean("selected");
    /**
     * The group of an option button ({@link org.fogofwarlabs.sc4j.engine.client.ui.CheckBox#setGroup}).
     */
    public static final @NotNull ControlProperty<String> GROUP = ControlProperty.ofText("group");
    /**
     * The most code points a text input takes.
     */
    public static final @NotNull ControlProperty<Integer> MAXIMUM_LENGTH = ControlProperty.ofInt("maximumLength");
    /**
     * The picture drawn over a panel's bounds, a resource id in files ({@link org.fogofwarlabs.sc4j.engine.client.ui.Panel#setImage}).
     */
    public static final @NotNull ControlProperty<ResourceKey> IMAGE = ControlProperty.of("image", ResourceKey.class, ControlProperties::readKey);

    private static @NotNull ResourceKey readKey(@NotNull Object value, @NotNull String location) throws IOException {
        String text = JsonObjectReader.toText(value, location);

        try {
            return ResourceKey.of(text);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid resource id {1}.", location, text);
        }
    }

    private ControlProperties() {
    }
}
