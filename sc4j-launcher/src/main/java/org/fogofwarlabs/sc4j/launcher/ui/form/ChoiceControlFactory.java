package org.fogofwarlabs.sc4j.launcher.ui.form;

import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.util.StringConverter;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.ui.ControlWidth;
import org.fogofwarlabs.sc4j.launcher.ui.FittedComboBox;
import org.fogofwarlabs.sc4j.manifest.settings.ChoiceSetting;
import org.fogofwarlabs.sc4j.manifest.settings.EnumSetting;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Creates the control of a {@code choice} or {@code enum} setting: a combo box with the setting's options in form order, each shown by its
 * label in the display language ({@link ChoiceSetting#getOptionLabel}, {@link EnumSetting#getOptionLabel}).
 */
public final class ChoiceControlFactory implements FieldControlFactory {
    /**
     * The factory of {@code choice} and {@code enum} settings.
     */
    public static final @NotNull ChoiceControlFactory INSTANCE = new ChoiceControlFactory();


    /**
     * Holds the combo box of one choice field.
     */
    private static final class ChoiceControl implements FieldControl {
        private final @NotNull FormField field;
        private final @NotNull ComboBox<String> comboBox;

        /**
         * Creates a {@link ChoiceControl} instance.
         *
         * @param field    the field
         * @param texts    the launcher texts of the display language
         * @param onChange called after a changed value was passed to the field
         */
        private ChoiceControl(@NotNull FormField field, @NotNull LauncherTexts texts, @NotNull Runnable onChange) {
            Map<String, String> labels = new LinkedHashMap<>();

            this.field    = field;
            this.comboBox = new FittedComboBox<>(ControlWidth.M);

            switch (field.getDefinition()) {
                case ChoiceSetting choice -> {
                    for (String option : choice.getOptions()) {
                        labels.put(option, texts.localize(choice.getOptionLabel(option)));
                    }
                }
                case EnumSetting<?> enumeration -> addOptions(enumeration, texts, labels);
                default -> {
                }
            }

            this.comboBox.getItems().setAll(labels.keySet());

            this.comboBox.setConverter(new StringConverter<>() {
                /**
                 * Converts an option to the text the combo box shows.
                 *
                 * @param option the option, or {@code null} for none
                 * @return the option's label, the option itself without one, or an empty text for none
                 */
                @Override
                public @NotNull String toString(@Nullable String option) {
                    return option == null ? "" : labels.getOrDefault(option, option);
                }

                /**
                 * Converts a shown text back to its option; the combo box is not editable, so it only selects listed options.
                 *
                 * @param text the shown text
                 * @return the option whose label the text is, or the text itself
                 */
                @Override
                public @Nullable String fromString(@Nullable String text) {
                    for (Map.Entry<String, String> label : labels.entrySet()) {
                        if (label.getValue().equals(text)) {
                            return label.getKey();
                        }
                    }

                    return text;
                }
            });
            this.comboBox.setPromptText(texts.get("form.choose.option"));
            this.showValue();
            this.comboBox.valueProperty().addListener((observable, previous, current) -> {
                field.setInput(current);
                onChange.run();
            });
        }

        /**
         * @return the node the form places in the field, below the label
         */
        @Override
        public @NotNull Node getNode() {
            return this.comboBox;
        }

        /**
         * @return the input node that shows the {@code :invalid} state when the value fails validation
         */
        @Override
        public @NotNull Node getInput() {
            return this.comboBox;
        }

        /**
         * @return {@code true} if the control shows the setting's label itself (a check box) instead of the form showing it above the control, {@code false} otherwise
         */
        @Override
        public boolean isLabelled() {
            return false;
        }

        /**
         * Shows the field's current value again, after the form changed it (for example a reset to the defaults).
         */
        @Override
        public void showValue() {
            Object value = this.field.findValue();

            this.comboBox.setValue(value == null ? null : String.valueOf(value));
        }
    }


    /**
     * Puts each option of an enum setting into a label map, keyed by its stored name.
     *
     * @param <E>     the enum type of the setting's options
     * @param setting the enum setting
     * @param texts   the launcher texts of the display language
     * @param labels  the map that receives each option's label in the display language
     */
    private static <E extends Enum<E>> void addOptions(@NotNull EnumSetting<E> setting, @NotNull LauncherTexts texts,
                                                       @NotNull Map<@NotNull String, @NotNull String> labels) {
        for (E option : setting.getOptions()) {
            labels.put(EnumSetting.getOptionName(option), texts.localize(setting.getOptionLabel(option)));
        }
    }


    /**
     * Creates a {@link ChoiceControlFactory} instance.
     */
    private ChoiceControlFactory() {
    }

    /**
     * Creates the control of a field.
     *
     * @param field    the field, whose setting has this factory's type
     * @param texts    the launcher texts of the display language
     * @param onChange called after the control passed a changed value to the field
     * @return the created control, showing the field's current value
     */
    @Override
    public @NotNull FieldControl create(@NotNull FormField field, @NotNull LauncherTexts texts, @NotNull Runnable onChange) {
        return new ChoiceControl(field, texts, onChange);
    }
}
