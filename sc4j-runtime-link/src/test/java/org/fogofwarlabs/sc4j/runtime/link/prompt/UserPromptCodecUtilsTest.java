package org.fogofwarlabs.sc4j.runtime.link.prompt;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Tests the payloads of the prompt service on the launcher link: questions and answers come back as they were encoded, and a payload of
 * another form is refused.
 */
final class UserPromptCodecUtilsTest {
    private static final @NotNull List<@NotNull Permission> PERMISSIONS = List.of(
            Permission.ofNetwork(), Permission.ofReadFolder(Path.of("지도 (1)").toAbsolutePath().toString())
    );

    @Test
    void read_permissions_should_return_the_encoded_question() throws IOException {
        try (DataInputStream input = UserPromptCodecUtils.openPayload(UserPromptCodecUtils.encodePermissionQuestion(PERMISSIONS))) {
            Assertions.assertEquals(UserPromptCodecUtils.Question.PERMISSIONS,
                                    UserPromptCodecUtils.readEnum(input, UserPromptCodecUtils.Question.class));
            Assertions.assertEquals(PERMISSIONS, UserPromptCodecUtils.readPermissions(input));
            Assertions.assertDoesNotThrow(() -> UserPromptCodecUtils.checkEnd(input));
        }
    }

    @Test
    void read_file_choice_should_return_the_encoded_question() throws IOException {
        String folder = Path.of("saves").toAbsolutePath().toString();
        FileChoice full = new FileChoice.Builder().addExtension("rep").addExtension("json").setStartFolder(folder).setFileName("게임.rep").build();
        FileChoice empty = new FileChoice.Builder().build();

        for (FileChoice choice : List.of(full, empty)) {
            byte[] payload = UserPromptCodecUtils.encodeFileQuestion(FileChoiceKind.SAVE_FILE, choice);

            try (DataInputStream input = UserPromptCodecUtils.openPayload(payload)) {
                Assertions.assertEquals(UserPromptCodecUtils.Question.FILES,
                                        UserPromptCodecUtils.readEnum(input, UserPromptCodecUtils.Question.class));
                Assertions.assertEquals(FileChoiceKind.SAVE_FILE, UserPromptCodecUtils.readEnum(input, FileChoiceKind.class));

                FileChoice read = UserPromptCodecUtils.readFileChoice(input);

                Assertions.assertEquals(choice.getExtensions(), read.getExtensions());
                Assertions.assertEquals(choice.findStartFolder(), read.findStartFolder());
                Assertions.assertEquals(choice.findFileName(), read.findFileName());
                Assertions.assertDoesNotThrow(() -> UserPromptCodecUtils.checkEnd(input));
            }
        }
    }

    @Test
    void decode_should_return_the_encoded_answers() throws IOException {
        Assertions.assertEquals(PERMISSIONS, UserPromptCodecUtils.decodePermissions(UserPromptCodecUtils.encodePermissions(PERMISSIONS)));
        Assertions.assertEquals(List.of(), UserPromptCodecUtils.decodePermissions(UserPromptCodecUtils.encodePermissions(List.of())));
        Assertions.assertTrue(UserPromptCodecUtils.decodeOpened(UserPromptCodecUtils.encodeOpened(true)));
        Assertions.assertFalse(UserPromptCodecUtils.decodeOpened(UserPromptCodecUtils.encodeOpened(false)));
    }

    @Test
    void decode_should_refuse_payloads_of_another_form() {
        byte[] permissions = UserPromptCodecUtils.encodePermissions(PERMISSIONS);

        for (int length = 0; length < permissions.length; length++) {
            byte[] part = Arrays.copyOf(permissions, length);

            Assertions.assertThrows(IOException.class, () -> UserPromptCodecUtils.decodePermissions(part), "cut to " + length + " bytes");
        }

        Assertions.assertThrows(IOException.class,
                                () -> UserPromptCodecUtils.decodePermissions(Arrays.copyOf(permissions, permissions.length + 1)));
        Assertions.assertThrows(IOException.class, () -> UserPromptCodecUtils.decodePermissions(new byte[]{-1, -1, -1, -1}));
        Assertions.assertThrows(IOException.class, () -> UserPromptCodecUtils.decodePermissions(new byte[]{127, -1, -1, -1}));
        Assertions.assertThrows(IOException.class, () -> UserPromptCodecUtils.decodeOpened(new byte[0]));
        Assertions.assertThrows(IOException.class, () -> UserPromptCodecUtils.decodeOpened(new byte[]{1, 1}));
    }
}
