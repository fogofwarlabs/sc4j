package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Defines a {@code keyBindings} setting, declared in code: the keys bound to actions ({@link KeyBindings}). The JSON value is an object of the
 * bound actions' names and the text forms of their key strokes ({@link KeyStroke#toString()}), such as
 * {@code {"scrollLeft": "LEFT", "save": "control+S", "attack": "'a'"}}. Every bound action must be one the setting declares. Unless the setting
 * shares strokes ({@link #isSharingStrokes}), no key stroke may be bound to two actions. A form shows each action by its label
 * ({@link #withActionLabels}), else by its name.
 */
public final class KeyBindingSetting extends SettingDefinition<KeyBindings> {
    private final @NotNull List<@NotNull String> actions;
    private final @NotNull Map<@NotNull String, @NotNull LocalizedText> actionLabels;
    private final boolean sharingStrokes;

    /**
     * Creates a {@link KeyBindingSetting} instance.
     *
     * @param key            the key of the value in the settings value file
     * @param label          the label of the form field
     * @param description    the longer description, or {@code null}
     * @param required       whether a value (or a default) must exist before the mod runs
     * @param defaultValue   the bindings used when none are saved, or {@code null}
     * @param message        the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param actions        the names of the actions that may be bound, in the order a form shows them
     * @param sharingStrokes whether one key stroke may be bound to several actions
     * @throws IllegalArgumentException if there is no action or an action repeats
     */
    public KeyBindingSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                             boolean required, @Nullable KeyBindings defaultValue, @Nullable LocalizedText message,
                             @NotNull List<@NotNull String> actions, boolean sharingStrokes) {
        this(key, label, description, required, defaultValue, message, actions, Map.of(), sharingStrokes);
    }

    /**
     * Creates a {@link KeyBindingSetting} instance.
     *
     * @param key            the key of the value in the settings value file
     * @param label          the label of the form field
     * @param description    the longer description, or {@code null}
     * @param required       whether a value (or a default) must exist before the mod runs
     * @param defaultValue   the bindings used when none are saved, or {@code null}
     * @param message        the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param actions        the names of the actions that may be bound, in the order a form shows them
     * @param actionLabels   the labels of some actions
     * @param sharingStrokes whether one key stroke may be bound to several actions
     * @throws IllegalArgumentException if there is no action, an action repeats or a label belongs to no action
     */
    private KeyBindingSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                              boolean required, @Nullable KeyBindings defaultValue, @Nullable LocalizedText message,
                              @NotNull List<@NotNull String> actions, @NotNull Map<@NotNull String, @NotNull LocalizedText> actionLabels,
                              boolean sharingStrokes) {
        super(SettingKey.of(key, KeyBindings.class), label, description, required, defaultValue, message);

        if (actions.isEmpty() || actions.stream().distinct().count() != actions.size()) {
            throw Exceptions.newIllegalArgumentException("The key binding setting {0} needs distinct actions: {1}", key, actions);
        }

        if (!actions.containsAll(actionLabels.keySet())) {
            throw Exceptions.newIllegalArgumentException("The key binding setting {0} labels names that are no action: {1}", key,
                                                         actionLabels.keySet());
        }

        this.actions        = List.copyOf(actions);
        this.actionLabels   = Map.copyOf(actionLabels);
        this.sharingStrokes = sharingStrokes;
    }

    /**
     * @return the type of the setting
     */
    @Override
    public @NotNull SettingType getType() {
        return SettingType.KEY_BINDINGS;
    }

    /**
     * @return the names of the actions that may be bound, in the order a form shows them
     */
    public @NotNull List<@NotNull String> getActions() {
        return this.actions;
    }

    /**
     * Returns the label a form shows for an action.
     *
     * @param action the action's name
     * @return the action's label, or its name in every language when it has none
     */
    public @NotNull LocalizedText getActionLabel(@NotNull String action) {
        LocalizedText label = this.actionLabels.get(action);

        return label != null ? label : LocalizedText.of(Map.of(LocalizedText.FALLBACK_LANGUAGE, action));
    }

    /**
     * @return {@code true} if one key stroke may be bound to several actions, {@code false} if each key stroke is bound to one action at most
     */
    public boolean isSharingStrokes() {
        return this.sharingStrokes;
    }

    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull KeyBindingSetting withDefaultValue(@Nullable KeyBindings defaultValue) {
        return new KeyBindingSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage(),
                                     this.actions, this.actionLabels, this.sharingStrokes);
    }

    /**
     * Creates the same setting with labels of its actions, which a form shows in place of the names.
     *
     * @param actionLabels the labels of some actions, by name
     * @return the created setting
     * @throws IllegalArgumentException if a label belongs to no action
     */
    public @NotNull KeyBindingSetting withActionLabels(@NotNull Map<@NotNull String, @NotNull LocalizedText> actionLabels) {
        return new KeyBindingSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), this.findDefaultValue(),
                                     this.findMessage(), this.actions, actionLabels, this.sharingStrokes);
    }

    /**
     * Describes what the checks expect: the labels of the actions in a language.
     *
     * @param code     the kind of the problem
     * @param language the display language, such as {@code ko}
     * @return the actions' labels, separated by commas
     */
    @Override
    @NotNull String describeExpectation(@NotNull ProblemCode code, @NotNull String language) {
        List<String> labels = new ArrayList<>();

        for (String action : this.actions) {
            labels.add(this.getActionLabel(action).get(language));
        }

        return String.join(LIST_SEPARATOR, labels);
    }

    /**
     * Converts a parsed JSON value to the Java value of this setting's type. A value of the wrong JSON type is not valid.
     *
     * @param json the parsed JSON value
     * @return the bindings, or {@code null} if the JSON value is not an object of key stroke texts
     */
    @Override
    public @Nullable KeyBindings convert(@NotNull Object json) {
        if (!(json instanceof Map<?, ?> object)) {
            return null;
        }

        Map<String, KeyStroke> bindings = new LinkedHashMap<>();

        for (Map.Entry<?, ?> entry : object.entrySet()) {
            KeyStroke stroke = entry.getValue() instanceof String text ? KeyStroke.parse(text) : null;

            if (!(entry.getKey() instanceof String action) || stroke == null) {
                return null;
            }

            bindings.put(action, stroke);
        }

        return KeyBindings.of(bindings);
    }

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: an object of the bound actions and the text forms of their key strokes
     */
    @Override
    public @NotNull Object toJson(@NotNull KeyBindings value) {
        Map<String, Object> object = new LinkedHashMap<>();

        for (Map.Entry<String, KeyStroke> binding : value.getBindings().entrySet()) {
            object.put(binding.getKey(), binding.getValue().toString());
        }

        return object;
    }

    /**
     * Runs the type's declarative checks on a value.
     *
     * @param value    the value
     * @param problems receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    @Override
    public void check(@NotNull KeyBindings value, @NotNull ValidationResult.Builder problems) {
        Map<KeyStroke, String> boundActions = new HashMap<>();

        for (Map.Entry<String, KeyStroke> binding : value.getBindings().entrySet()) {
            String action = binding.getKey();
            String other = boundActions.putIfAbsent(binding.getValue(), action);

            if (!this.actions.contains(action)) {
                problems.addCheckFailure(ProblemCode.VALUE_OPTION, this.getName(), this.findMessage(),
                                         "{0} is not one of the actions {1}.", action, this.actions);
            }

            if (other != null && !this.sharingStrokes) {
                problems.addCheckFailure(ProblemCode.VALUE_OPTION, this.getName(), this.findMessage(),
                                         "{0} is bound to both {1} and {2}.", binding.getValue(), other, action);
            }
        }
    }
}
