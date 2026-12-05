package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Holds the engine's control kinds, each creating the engine widget of its name: {@code panel} ({@link Panel}, with its {@code image}),
 * {@code label}, {@code button} ({@code selected}), {@code check-box}, {@code option-button} ({@code group}), {@code list-box}, {@code combo-box},
 * {@code text-input} ({@code maximumLength}) and {@code scroll-bar}. {@link ControlKindRegistry#createStandard} registers them.
 */
public final class ControlKinds {
    /**
     * A plain area that frames or groups other controls, with an optional picture over its bounds.
     */
    public static final @NotNull ControlKind PANEL = new ControlKind("panel", List.of(ControlProperties.IMAGE), ControlKinds::createPanel);
    /**
     * A text that the user cannot edit.
     */
    public static final @NotNull ControlKind LABEL = new ControlKind("label", List.of(), (definition, builder) -> new Label(""));
    /**
     * A push button.
     */
    public static final @NotNull ControlKind BUTTON = new ControlKind("button", List.of(ControlProperties.SELECTED), ControlKinds::createButton);
    /**
     * A box that is checked or not.
     */
    public static final @NotNull ControlKind CHECK_BOX = new ControlKind("check-box", List.of(), (definition, builder) -> new CheckBox("", false));
    /**
     * A button of a group of which one is selected.
     */
    public static final @NotNull ControlKind OPTION_BUTTON = new ControlKind("option-button", List.of(ControlProperties.GROUP),
                                                                             ControlKinds::createOptionButton);
    /**
     * A list of entries to select from, in rows of the builder's row height.
     */
    public static final @NotNull ControlKind LIST_BOX = new ControlKind("list-box", List.of(), (definition, builder) -> new ListBox());
    /**
     * A closed list that opens to select an entry, in rows of the builder's row height.
     */
    public static final @NotNull ControlKind COMBO_BOX = new ControlKind("combo-box", List.of(), (definition, builder) -> new ComboBox());
    /**
     * A text the user edits.
     */
    public static final @NotNull ControlKind TEXT_INPUT = new ControlKind("text-input", List.of(ControlProperties.MAXIMUM_LENGTH),
                                                                          ControlKinds::createTextInput);
    /**
     * A scroll bar or slider.
     */
    public static final @NotNull ControlKind SCROLL_BAR = new ControlKind("scroll-bar", List.of(), (definition, builder) -> new ScrollBar());
    /**
     * Every engine kind, in registration order.
     */
    public static final @NotNull List<@NotNull ControlKind> ENGINE_KINDS = List.of(PANEL, LABEL, BUTTON, CHECK_BOX, OPTION_BUTTON, LIST_BOX,
                                                                                   COMBO_BOX, TEXT_INPUT, SCROLL_BAR);

    private static @NotNull Widget createPanel(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) throws IOException {
        Panel panel = new Panel();
        ResourceKey image = definition.find(ControlProperties.IMAGE);

        if (image != null) {
            panel.setImage(builder.loadImage(image));
        }

        return panel;
    }

    private static @NotNull Widget createButton(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) {
        Button button = new Button("");

        button.setSelected(definition.get(ControlProperties.SELECTED, false));

        return button;
    }

    private static @NotNull Widget createOptionButton(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) {
        CheckBox option = new CheckBox("", true);

        option.setGroup(definition.find(ControlProperties.GROUP));

        return option;
    }

    private static @NotNull Widget createTextInput(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) {
        return new TextInput(definition.get(ControlProperties.MAXIMUM_LENGTH, TextEditModel.UNLIMITED));
    }

    private ControlKinds() {
    }
}
