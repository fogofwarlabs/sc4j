package org.fogofwarlabs.sc4j.base.prompt;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.List;

/**
 * Tests what a mod may put into a file window.
 */
final class FileChoiceTest {
    @Test
    void build_should_give_the_defaults_and_the_set_values(@TempDir @NotNull Path folder) {
        FileChoice empty = new FileChoice.Builder().build();
        FileChoice choice = new FileChoice.Builder()
                .addExtension("REP")
                .addExtension("scx")
                .addExtension("rep")
                .setStartFolder(folder.resolve("x/..").toString())
                .setFileName("My replay 1.rep")
                .build();

        Assertions.assertEquals(List.of(), empty.getExtensions());
        Assertions.assertNull(empty.findStartFolder());
        Assertions.assertNull(empty.findFileName());
        Assertions.assertEquals(List.of("rep", "scx"), choice.getExtensions());
        Assertions.assertEquals(folder.toString(), choice.findStartFolder());
        Assertions.assertEquals("My replay 1.rep", choice.findFileName());
    }

    @Test
    void accepts_should_compare_the_end_of_the_name() {
        FileChoice choice = new FileChoice.Builder().addExtension("rep").build();

        Assertions.assertTrue(choice.accepts("a.REP"));
        Assertions.assertFalse(choice.accepts("a.rep.exe"));
        Assertions.assertFalse(choice.accepts("arep"));
        Assertions.assertTrue(new FileChoice.Builder().build().accepts("a"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ".rep", "*", "a b", "a.b", "a;*", "a/b", "\ud55c", "abcdefghijklmnopq"})
    void add_extension_should_refuse_other_texts(@NotNull String extension) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FileChoice.Builder().addExtension(extension));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", " ", ".", "..", "a.", "a ", "a/b", "a\\b", "../a", "C:a", "a:b", "a|b", "a*", "a?", "\"a\"", "<a>", "a\nb", "a\tb", "a\u0000",
            "a\u202egpj.exe", "a\u200bb", "a\u00a0b", "a\u2003b", "a\u2028b", "a\u3164b",
            "a\u115fb", "a\u2800b", "a\u034fb", "a\uffa0b", "a\ue000b", "a\ud800b"
    })
    void set_file_name_should_refuse_paths_and_hidden_characters(@NotNull String name) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FileChoice.Builder().setFileName(name));
    }

    @Test
    void set_file_name_should_limit_the_length() {
        String longest = "a".repeat(FileChoice.MAXIMUM_FILE_NAME_LENGTH);

        Assertions.assertEquals(longest, new FileChoice.Builder().setFileName(longest).build().findFileName());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FileChoice.Builder().setFileName(longest + "a"));
    }

    @ParameterizedTest
    @EnabledOnOs(OS.WINDOWS)
    @ValueSource(strings = {"nul", "CON.txt", "com1.rep"})
    void set_file_name_should_refuse_devices(@NotNull String name) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FileChoice.Builder().setFileName(name));
    }

    @Test
    void set_file_name_should_take_plain_names_of_any_language() {
        for (String name : List.of("\ud55c\uae00 \ub9ac\ud50c\ub808\uc774.rep", "caf\u00e9 (2).rep", ".hidden", "\ud83d\ude00.rep")) {
            Assertions.assertEquals(name, new FileChoice.Builder().setFileName(name).build().findFileName());
        }
    }

    @Test
    void set_start_folder_should_refuse_a_relative_path() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FileChoice.Builder().setStartFolder("maps"));
    }
}
