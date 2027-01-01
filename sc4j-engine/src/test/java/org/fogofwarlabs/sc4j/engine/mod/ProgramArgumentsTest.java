package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Tests that a path the user typed as an argument may be used the way the mod asks for it and nothing beside it, that a path of a mod is only a
 * text, and how arguments are read as options.
 */
final class ProgramArgumentsTest {
    private static final @NotNull String PROGRAM = "convert";
    private static final @NotNull String MAP_OPTION = "--map";
    private static final @NotNull String FRAMES_OPTION = "--frames";
    private static final @NotNull String FAST_FLAG = "--fast";
    private static final @NotNull String CONTENTS = "contents";

    @TempDir
    Path directory;

    private @NotNull Path typedFile;
    private @NotNull Path otherFile;

    @BeforeEach
    void writeFiles() throws IOException {
        this.typedFile = Files.writeString(this.directory.resolve("typed.txt"), CONTENTS);
        this.otherFile = Files.writeString(this.directory.resolve("other.txt"), CONTENTS);
    }

    private @NotNull InstallLayout getInstall() {
        return InstallLayout.of(this.directory.resolve("install"));
    }

    private @NotNull ProgramArguments create(boolean typed, @NotNull String @NotNull ... texts) {
        InstallLayout install = this.getInstall();
        PermissionStore store = new PermissionStore(install.getModLayout("tool").getStorageDirectory(), install.createProtectedPlaces(),
                                                    PermissionPrompt.unavailable(), Runnable::run);

        return ProgramArguments.of(List.of(texts), this.directory, store, typed);
    }

    private @NotNull ProgramOptions parse(@NotNull String @NotNull ... texts) throws ModException {
        return this.create(true, texts).parseOptions(PROGRAM, Set.of(MAP_OPTION, FRAMES_OPTION), Set.of(FAST_FLAG));
    }


    @Test
    void get_file_should_allow_to_read_the_typed_file_only() throws IOException {
        ProgramArguments arguments = this.create(true, this.typedFile.toString());
        LocalFile file = arguments.getFile(this.typedFile.toString());

        Assertions.assertEquals(CONTENTS, file.readText());
        Assertions.assertThrows(PermissionDeniedException.class, () -> file.writeText(""));
        Assertions.assertEquals(CONTENTS, Files.readString(this.typedFile));
        Assertions.assertThrows(IllegalArgumentException.class, () -> arguments.getFile(this.otherFile.toString()), "nobody typed the path");
    }

    @Test
    void get_file_should_take_a_path_from_the_working_folder_and_the_value_of_an_argument() throws IOException {
        ProgramArguments arguments = this.create(true, "typed.txt", MAP_OPTION + "=other.txt");

        Assertions.assertEquals(this.typedFile, Path.of(arguments.getFile("typed.txt").getLocation()));
        Assertions.assertEquals(CONTENTS, arguments.getFile("other.txt").readText());
        Assertions.assertThrows(IllegalArgumentException.class, () -> arguments.getFile("txt"));
    }

    @Test
    void get_save_file_should_allow_to_write_the_typed_file() throws IOException {
        Path output = this.directory.resolve("output.txt");

        this.create(true, output.toString()).getSaveFile(output.toString()).writeText(CONTENTS);

        Assertions.assertEquals(CONTENTS, Files.readString(output));
    }

    @Test
    void get_folder_should_allow_to_read_what_is_in_the_folder() throws IOException {
        Path input = Files.createDirectories(this.directory.resolve("input/sub"));
        LocalFolder folder = this.create(true, "input").getFolder("input");

        Files.writeString(input.resolve("map.txt"), CONTENTS);

        Assertions.assertEquals(CONTENTS, folder.getFile("sub/map.txt").readText());
        Assertions.assertThrows(PermissionDeniedException.class, () -> folder.getFile("new.txt").writeText(CONTENTS));
    }

    @Test
    void get_save_folder_should_allow_to_write_several_files() throws IOException {
        Path output = this.directory.resolve("output");
        LocalFolder folder = this.create(true, output.toString()).getSaveFolder(output.toString());

        folder.getFile("first.txt").writeText(CONTENTS);
        folder.getFile("second.txt").writeText(CONTENTS);

        Assertions.assertEquals(2, folder.getFiles().size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"install", "install/userdata", "."})
    void a_typed_folder_with_files_of_sc4j_should_stay_closed(@NotNull String path) throws IOException {
        Files.createDirectories(this.getInstall().getRoot().resolve("userdata"));

        LocalFolder folder = this.create(true, path).getSaveFolder(path);

        Assertions.assertThrows(PermissionDeniedException.class, () -> folder.getFile("new.txt").writeText(CONTENTS));
        Assertions.assertThrows(PermissionDeniedException.class, folder::getFiles);
    }

    @Test
    void a_path_given_by_a_mod_should_be_only_a_text() {
        ProgramArguments arguments = this.create(false, this.typedFile.toString());

        Assertions.assertThrows(PermissionDeniedException.class, () -> arguments.getFile(this.typedFile.toString()).readText());
        Assertions.assertThrows(PermissionDeniedException.class, () -> arguments.getSaveFile(this.typedFile.toString()).writeText(""));
    }

    @Test
    void parse_options_should_read_values_and_flags_in_any_order() throws IOException, ModException {
        ProgramOptions options = this.parse(FAST_FLAG, MAP_OPTION, "typed.txt", FRAMES_OPTION, "12");

        Assertions.assertTrue(options.has(FAST_FLAG));
        Assertions.assertEquals("typed.txt", options.find(MAP_OPTION));
        Assertions.assertEquals(12, options.readInt(FRAMES_OPTION, 1, 1, 100));

        LocalFile map = options.findFile(MAP_OPTION);

        Assertions.assertNotNull(map);
        Assertions.assertEquals(CONTENTS, map.readText());
    }

    @Test
    void options_that_are_not_given_should_have_no_value() throws ModException {
        ProgramOptions options = this.parse();

        Assertions.assertFalse(options.has(FAST_FLAG));
        Assertions.assertNull(options.find(MAP_OPTION));
        Assertions.assertNull(options.findFile(MAP_OPTION));
        Assertions.assertNull(options.findSaveFile(MAP_OPTION));
        Assertions.assertNull(options.findFolder(MAP_OPTION));
        Assertions.assertNull(options.findSaveFolder(MAP_OPTION));
        Assertions.assertEquals(7L, options.readLong(FRAMES_OPTION, 7L));
    }

    @Test
    void parse_options_should_refuse_unknown_repeated_and_incomplete_options() {
        Assertions.assertThrows(ModException.class, () -> this.parse("--slow"));
        Assertions.assertThrows(ModException.class, () -> this.parse(FAST_FLAG, FAST_FLAG));
        Assertions.assertThrows(ModException.class, () -> this.parse(FRAMES_OPTION, "1", FRAMES_OPTION, "2"));
        Assertions.assertThrows(ModException.class, () -> this.parse(MAP_OPTION));
    }

    @Test
    void read_int_should_refuse_a_text_and_a_number_outside_the_range() throws ModException {
        Assertions.assertThrows(ModException.class, () -> this.parse(FRAMES_OPTION, "many").readInt(FRAMES_OPTION, 1, 1, 100));
        Assertions.assertThrows(ModException.class, () -> this.parse(FRAMES_OPTION, "101").readInt(FRAMES_OPTION, 1, 1, 100));
        Assertions.assertEquals(100, this.parse(FRAMES_OPTION, "100").readInt(FRAMES_OPTION, 1, 1, 100));
    }

    @Test
    void find_file_should_refuse_a_value_that_is_no_path() throws ModException {
        ProgramOptions options = this.parse(MAP_OPTION, "a\0b");

        Assertions.assertThrows(ModException.class, () -> options.findFile(MAP_OPTION));
    }
}
