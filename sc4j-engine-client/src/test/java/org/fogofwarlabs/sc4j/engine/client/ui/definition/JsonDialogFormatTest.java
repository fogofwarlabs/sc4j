package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.TextAlignment;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Checks that the engine's JSON dialog files read into definitions with kinds, ids, names, alignments, typed properties and children, and that
 * invalid files fail.
 */
final class JsonDialogFormatTest {
    private static final @NotNull String LOCATION = "dialogs/menu.json";
    private static final @NotNull String CONTROL_START = "{\"width\": 10, \"height\": 10, \"controls\": [{\"kind\": ";
    private static final @NotNull String CONTROL_BOUNDS = ", \"x\": 0, \"y\": 0, \"width\": 1, \"height\": 1";

    private static @NotNull RawFile toFile(@NotNull String text) {
        return new RawFile(LOCATION, text.getBytes(StandardCharsets.UTF_8));
    }

    private static @NotNull RawFile toControlFile(@NotNull String kind, @NotNull String fields) {
        return toFile(CONTROL_START + "\"" + kind + "\"" + CONTROL_BOUNDS + fields + "}]}");
    }

    private static @NotNull DialogDefinition read(@NotNull RawFile file) throws IOException {
        return new JsonDialogFormat().read(file, "menu", ControlKindRegistry.createStandard());
    }

    @Test
    void read_should_read_controls_with_kinds_names_alignments_properties_and_children() throws IOException {
        DialogDefinition dialog = read(toFile("{\"x\": 4, \"width\": 320, \"height\": 200, \"controls\": [" +
                                              "{\"id\": 1, \"kind\": \"panel\", \"x\": 0, \"y\": 0, \"width\": 320, \"height\": 200," +
                                              " \"children\": [" +
                                              "{\"id\": 2, \"name\": \"start\", \"kind\": \"button\", \"x\": 20, \"y\": 30, \"width\": 280," +
                                              " \"height\": 32," +
                                              " \"text\": \"Start\", \"align\": \"center\", \"properties\": {\"default\": true, \"hotkey\": \"s\"," +
                                              " \"selected\": true}}," +
                                              "{\"kind\": \"text-input\", \"x\": 20, \"y\": 70, \"width\": 280, \"height\": 24," +
                                              " \"properties\": {\"maximumLength\": 12}}]}]}"));
        ControlDefinition start = dialog.findControl("start");
        ControlDefinition input = dialog.getControls().getFirst().getChildren().getLast();

        Assertions.assertEquals("menu", dialog.getName());
        Assertions.assertEquals(4, dialog.getX());
        Assertions.assertEquals(0, dialog.getY());
        Assertions.assertSame(ControlKinds.PANEL, dialog.getControls().getFirst().getKind());
        Assertions.assertNotNull(start);
        Assertions.assertSame(start, dialog.findControl(2));
        Assertions.assertSame(ControlKinds.BUTTON, start.getKind());
        Assertions.assertEquals("Start", start.getText());
        Assertions.assertEquals(TextAlignment.CENTER, start.getTextAlignment());
        Assertions.assertEquals(List.of(ControlProperties.DEFAULT, ControlProperties.HOTKEY, ControlProperties.SELECTED),
                                List.copyOf(start.getProperties()));
        Assertions.assertEquals(Boolean.TRUE, start.find(ControlProperties.DEFAULT));
        Assertions.assertEquals(Key.S, start.find(ControlProperties.HOTKEY));
        Assertions.assertEquals(Widget.NO_ID, input.getId());
        Assertions.assertNull(input.getName());
        Assertions.assertNull(input.getText());
        Assertions.assertEquals(TextAlignment.LEFT, input.getTextAlignment());
        Assertions.assertEquals(12, input.find(ControlProperties.MAXIMUM_LENGTH));
        Assertions.assertFalse(input.get(ControlProperties.CANCEL, false));
    }

    @Test
    void read_should_reject_unknown_kinds_fields_and_properties_invalid_values_and_repeated_ids_and_names() {
        RawFile unknownKind = toControlFile("slider", "");
        RawFile unknownField = toFile("{\"width\": 10, \"height\": 10, \"colour\": \"red\"}");
        RawFile unknownProperty = toControlFile("label", ", \"properties\": {\"colour\": \"red\"}");
        RawFile undeclaredProperty = toControlFile("label", ", \"properties\": {\"maximumLength\": 4}");
        RawFile wrongValue = toControlFile("button", ", \"properties\": {\"default\": \"true\"}");
        RawFile longHotkey = toControlFile("button", ", \"properties\": {\"hotkey\": \"ok\"}");
        RawFile symbolHotkey = toControlFile("button", ", \"properties\": {\"hotkey\": \"?\"}");
        RawFile unknownAlignment = toControlFile("label", ", \"align\": \"justified\"");
        RawFile repeatedId = toFile("{\"width\": 10, \"height\": 10, \"controls\": [" +
                                    "{\"id\": 1, \"kind\": \"label\"" + CONTROL_BOUNDS + "}," +
                                    "{\"id\": 1, \"kind\": \"label\"" + CONTROL_BOUNDS + "}]}");
        RawFile repeatedName = toFile("{\"width\": 10, \"height\": 10, \"controls\": [" +
                                      "{\"name\": \"a\", \"kind\": \"label\"" + CONTROL_BOUNDS + "}," +
                                      "{\"name\": \"a\", \"kind\": \"label\"" + CONTROL_BOUNDS + "}]}");

        for (RawFile file : List.of(unknownKind, unknownField, unknownProperty, undeclaredProperty, wrongValue, longHotkey, symbolHotkey,
                                    unknownAlignment, repeatedId, repeatedName)) {
            Assertions.assertThrows(IOException.class, () -> read(file), file::getText);
        }
    }
}
