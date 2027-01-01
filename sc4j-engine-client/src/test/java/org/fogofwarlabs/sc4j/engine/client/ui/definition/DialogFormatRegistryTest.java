package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Checks that {@link DialogFormatRegistry} chooses a format by the longest file name suffix or by name.
 */
final class DialogFormatRegistryTest {
    private static final @NotNull String ENGINE_FILE = "{\"width\": 10, \"height\": 10}";

    /**
     * A custom format that reads every file as one dialog with one label named after the file.
     */
    private static final class LabelFormat implements DialogFormat {
        @Override
        public @NotNull String getName() {
            return "game-ui";
        }

        @Override
        public @NotNull String getFileSuffix() {
            return ".ui.json";
        }

        @Override
        public @NotNull DialogDefinition read(@NotNull RawFile file, @NotNull String name, @NotNull ControlKindRegistry kinds) {
            return new DialogDefinition(name, 0, 0, 1, 1,
                                        List.of(new ControlDefinition.Builder(ControlKinds.LABEL).setName(file.getLocation()).build()));
        }
    }

    private static @NotNull RawFile toFile(@NotNull String location) {
        return new RawFile(location, ENGINE_FILE.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void read_should_choose_the_format_of_the_longest_file_name_suffix() throws IOException {
        DialogFormatRegistry formats = DialogFormatRegistry.createStandard();
        ControlKindRegistry kinds = ControlKindRegistry.createStandard();

        formats.register(new LabelFormat());

        Assertions.assertEquals(1, formats.read(toFile("rez/glue.ui.json"), "glue", kinds).getControls().size());
        Assertions.assertEquals(0, formats.read(toFile("dialogs/menu.json"), "menu", kinds).getControls().size());
        Assertions.assertInstanceOf(LabelFormat.class, formats.find("game-ui"));
        Assertions.assertInstanceOf(JsonDialogFormat.class, formats.find(JsonDialogFormat.NAME));
        Assertions.assertNull(formats.findForFile("dialogs/menu.bin"));
        Assertions.assertThrows(IOException.class, () -> formats.read(toFile("dialogs/menu.bin"), "menu", kinds));
        Assertions.assertThrows(IllegalArgumentException.class, () -> formats.register(new LabelFormat()));
    }
}
