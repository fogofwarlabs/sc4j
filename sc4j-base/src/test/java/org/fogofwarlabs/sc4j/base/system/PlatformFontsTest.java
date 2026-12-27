package org.fogofwarlabs.sc4j.base.system;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the font folders of each operating system and the search of font files by candidate names.
 */
final class PlatformFontsTest {
    private static @NotNull Path createFile(@NotNull Path file) throws IOException {
        Files.createDirectories(file.getParent());

        return Files.write(file, new byte[]{1});
    }

    @Test
    void find_font_should_take_the_first_name_any_folder_holds(@TempDir Path root) throws IOException {
        Path arial = createFile(root.resolve("system/arial.ttf"));
        Path malgun = createFile(root.resolve("user/malgun.ttf"));
        PlatformFonts fonts = new PlatformFonts(List.of(root.resolve("system"), root.resolve("user")));

        Assertions.assertEquals(malgun, fonts.findFont(List.of("malgun.ttf", "arial.ttf")));
        Assertions.assertEquals(arial, fonts.findFont(List.of("missing.ttf", "arial.ttf")));
        Assertions.assertNull(fonts.findFont(List.of("missing.ttf")));
        Assertions.assertNull(fonts.findFont(List.of()));
    }

    @Test
    void find_font_should_take_the_first_folder_that_holds_a_name(@TempDir Path root) throws IOException {
        Path system = createFile(root.resolve("system/Font.ttf"));

        createFile(root.resolve("user/Font.ttf"));

        Assertions.assertEquals(system, new PlatformFonts(List.of(root.resolve("system"), root.resolve("user"))).findFont(List.of("Font.ttf")));
    }

    @Test
    void find_font_should_search_subfolders_without_regard_to_case(@TempDir Path root) throws IOException {
        Path shallow = createFile(root.resolve("truetype/NanumGothic.ttf"));

        createFile(root.resolve("truetype/nanum/NanumGothic.ttf"));
        createFile(root.resolve("a/b/NanumGothic.ttf"));

        PlatformFonts fonts = new PlatformFonts(List.of(root));

        Assertions.assertEquals(shallow, fonts.findFont(List.of("nanumgothic.TTF")));
    }

    @Test
    void find_font_should_follow_links_to_files_and_folders(@TempDir Path root) throws IOException {
        Path linkedFile = createFile(root.resolve("windows/malgun.ttf"));
        Path linkedFolder = createFile(root.resolve("shared/nanum/NanumGothic.ttf")).getParent();
        Path fonts = Files.createDirectories(root.resolve("fonts"));

        Files.createDirectories(fonts.resolve("sub"));

        try {
            Files.createSymbolicLink(fonts.resolve("sub/malgun.ttf"), linkedFile);
        } catch (IOException | UnsupportedOperationException exception) {
            Assumptions.abort("The file system cannot create links: " + exception);
        }

        Files.createSymbolicLink(fonts.resolve("nanum"), linkedFolder);
        Files.createSymbolicLink(fonts.resolve("loop"), fonts);

        PlatformFonts platformFonts = new PlatformFonts(List.of(fonts));

        Assertions.assertEquals(fonts.resolve("sub/malgun.ttf"), platformFonts.findFont(List.of("malgun.ttf")));
        Assertions.assertEquals(fonts.resolve("nanum/NanumGothic.ttf"), platformFonts.findFont(List.of("NanumGothic.ttf")));
    }

    @Test
    void find_font_should_find_nothing_in_missing_folders(@TempDir Path root) {
        Assertions.assertNull(new PlatformFonts(List.of(root.resolve("missing"))).findFont(List.of("arial.ttf")));
    }

    @Test
    void of_windows_should_take_the_system_and_user_font_folders() {
        Path systemRoot = Path.of("C:/Windows");
        Path localApplicationData = Path.of("C:/Users/player/AppData/Local");

        Assertions.assertEquals(List.of(systemRoot.resolve("Fonts"), localApplicationData.resolve("Microsoft/Windows/Fonts")),
                                PlatformFonts.ofWindows(systemRoot, localApplicationData).getFolders());
        Assertions.assertEquals(List.of(), PlatformFonts.ofWindows(null, null).getFolders());
    }

    @Test
    void of_linux_should_take_the_machine_folders_before_the_user_folders() {
        Path home = Path.of("/home/player");

        Assertions.assertEquals(List.of(Path.of("/usr/share/fonts"), Path.of("/usr/local/share/fonts"), home.resolve(".fonts"),
                                        home.resolve(".local/share/fonts")),
                                PlatformFonts.ofLinux(home, null).getFolders());
        Assertions.assertEquals(Path.of("/data/fonts"), PlatformFonts.ofLinux(home, Path.of("/data")).getFolders().getLast());
    }

    @Test
    void of_mac_os_should_take_the_machine_folders_before_the_user_folder() {
        Path home = Path.of("/Users/player");

        Assertions.assertEquals(List.of(Path.of("/System/Library/Fonts"), Path.of("/Library/Fonts"), home.resolve("Library/Fonts")),
                                PlatformFonts.ofMacOs(home).getFolders());
    }
}
