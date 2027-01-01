package org.fogofwarlabs.sc4j.base.system;

import org.fogofwarlabs.sc4j.base.io.LinkTestUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the font folders of each operating system and the search and reading of font files by candidate names.
 */
final class PlatformFontsTest {
    private static final @NotNull String WINDOWS_USER_FOLDER = "local/Microsoft/Windows/Fonts";

    /**
     * Creates the font folders of a Windows computer below a test folder: {@code Fonts}, then {@code local/Microsoft/Windows/Fonts}.
     */
    private static @NotNull PlatformFonts createFonts(@NotNull Path root) {
        return PlatformFonts.ofWindows(root, root.resolve("local"));
    }

    /**
     * Writes a file whose contents are its path below the test folder.
     */
    private static void writeFile(@NotNull Path root, @NotNull String path) throws IOException {
        Path file = root.resolve(path);

        Files.createDirectories(file.getParent());
        Files.writeString(file, path);
    }

    private static @Nullable String findText(@NotNull PlatformFonts fonts, @NotNull String @NotNull ... names) throws IOException {
        byte[] contents = fonts.findFont(List.of(names));

        Assertions.assertEquals(contents != null, fonts.hasFont(List.of(names)));

        return contents == null ? null : new String(contents, StandardCharsets.UTF_8);
    }

    @Test
    void find_font_should_read_the_first_name_any_folder_holds(@TempDir @NotNull Path root) throws IOException {
        writeFile(root, "Fonts/arial.ttf");
        writeFile(root, WINDOWS_USER_FOLDER + "/malgun.ttf");

        PlatformFonts fonts = createFonts(root);

        Assertions.assertEquals(WINDOWS_USER_FOLDER + "/malgun.ttf", findText(fonts, "malgun.ttf", "arial.ttf"));
        Assertions.assertEquals("Fonts/arial.ttf", findText(fonts, "missing.ttf", "arial.ttf"));
        Assertions.assertNull(findText(fonts, "missing.ttf"));
        Assertions.assertNull(findText(fonts));
    }

    @Test
    void find_font_should_take_the_first_folder_that_holds_a_name(@TempDir @NotNull Path root) throws IOException {
        writeFile(root, "Fonts/Font.ttf");
        writeFile(root, WINDOWS_USER_FOLDER + "/Font.ttf");

        Assertions.assertEquals("Fonts/Font.ttf", findText(createFonts(root), "Font.ttf"));
    }

    @Test
    void find_font_should_search_subfolders_without_regard_to_case(@TempDir @NotNull Path root) throws IOException {
        writeFile(root, "Fonts/truetype/NanumGothic.ttf");
        writeFile(root, "Fonts/truetype/nanum/NanumGothic.ttf");
        writeFile(root, "Fonts/a/b/NanumGothic.ttf");

        Assertions.assertEquals("Fonts/truetype/NanumGothic.ttf", findText(createFonts(root), "nanumgothic.TTF"));
    }

    @Test
    void find_font_should_follow_links_to_files_and_folders(@TempDir @NotNull Path root) throws IOException {
        writeFile(root, "shared/malgun.ttf");
        writeFile(root, "shared/nanum/NanumGothic.ttf");

        Path folder = Files.createDirectories(root.resolve("Fonts/sub")).getParent();

        LinkTestUtils.createSymbolicLink(folder.resolve("sub/malgun.ttf"), root.resolve("shared/malgun.ttf"));
        LinkTestUtils.createSymbolicLink(folder.resolve("nanum"), root.resolve("shared/nanum"));
        LinkTestUtils.createSymbolicLink(folder.resolve("loop"), folder);

        PlatformFonts fonts = createFonts(root);

        Assertions.assertEquals("shared/malgun.ttf", findText(fonts, "malgun.ttf"));
        Assertions.assertEquals("shared/nanum/NanumGothic.ttf", findText(fonts, "NanumGothic.ttf"));
    }

    @Test
    void find_font_should_find_nothing_outside_the_font_folders(@TempDir @NotNull Path root) throws IOException {
        writeFile(root, "win.ini");
        writeFile(root, "Fonts/sub/font.ttf");

        PlatformFonts fonts = createFonts(root);

        for (String name : new String[]{
                "../win.ini", "..\\win.ini", "sub/../../win.ini", root.resolve("win.ini").toString(), "", ".", "..", "nul", "sub"
        }) {
            Assertions.assertNull(findText(fonts, name), name);
        }
    }

    @Test
    void find_font_should_find_nothing_in_missing_folders(@TempDir @NotNull Path root) throws IOException {
        Assertions.assertNull(findText(createFonts(root.resolve("missing")), "arial.ttf"));
        Assertions.assertNull(findText(PlatformFonts.ofWindows(null, null), "arial.ttf"));
        Assertions.assertNull(findText(PlatformFonts.ofNone(), "arial.ttf"));
    }

    @Test
    void of_linux_should_take_the_folders_of_the_user(@TempDir @NotNull Path home) throws IOException {
        writeFile(home, ".fonts/sc4j-test-a.ttf");
        writeFile(home, ".local/share/fonts/sc4j-test-a.ttf");
        writeFile(home, ".local/share/fonts/sc4j-test-b.ttf");
        writeFile(home, "data/fonts/sc4j-test-b.ttf");

        Assertions.assertEquals(".fonts/sc4j-test-a.ttf", findText(PlatformFonts.ofLinux(home, null), "sc4j-test-a.ttf"));
        Assertions.assertEquals(".local/share/fonts/sc4j-test-b.ttf", findText(PlatformFonts.ofLinux(home, null), "sc4j-test-b.ttf"));
        Assertions.assertEquals("data/fonts/sc4j-test-b.ttf", findText(PlatformFonts.ofLinux(home, home.resolve("data")), "sc4j-test-b.ttf"));
    }

    @Test
    void of_mac_os_should_take_the_folder_of_the_user(@TempDir @NotNull Path home) throws IOException {
        writeFile(home, "Library/Fonts/sc4j-test.ttf");

        Assertions.assertEquals("Library/Fonts/sc4j-test.ttf", findText(PlatformFonts.ofMacOs(home), "sc4j-test.ttf"));
    }
}
