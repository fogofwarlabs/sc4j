package org.fogofwarlabs.sc4j.launcher.settings;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationDevice;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tests reading and writing the launcher settings file {@code userdata/launcher.json}, with the launcher version the player skipped, the
 * muted chat sound, the translation preset and device, and the high-performance GPU switch.
 */
final class LauncherSettingsFileTest {
    @Test
    void write_and_read_should_keep_every_setting(@TempDir @NotNull Path directory) throws IOException {
        LauncherSettingsFile file = new LauncherSettingsFile(directory.resolve("userdata").resolve("launcher.json"));
        LauncherSettings settings = new LauncherSettings(UiLanguage.KOREAN, "my-mod.jar", new WindowState(-8, 40, 1280, 800, true), "owner/fork",
                                                         "1.2.0", true, "nllb-200-distilled-600m", TranslationDevice.CPU, false);

        file.write(settings);

        LauncherSettings read = file.read();
        WindowState window = read.findWindow();

        Assertions.assertEquals(UiLanguage.KOREAN, read.findLanguage());
        Assertions.assertEquals("my-mod.jar", read.findLastMod());
        Assertions.assertNotNull(window);
        Assertions.assertEquals(-8, window.getX());
        Assertions.assertEquals(40, window.getY());
        Assertions.assertEquals(1280, window.getWidth());
        Assertions.assertEquals(800, window.getHeight());
        Assertions.assertTrue(window.isMaximized());
        Assertions.assertEquals("owner/fork", read.getUpdateRepository());
        Assertions.assertEquals("1.2.0", read.findSkippedVersion());
        Assertions.assertTrue(read.isChatSoundMuted());
        Assertions.assertFalse(read.withChatSoundMuted(false).isChatSoundMuted());
        Assertions.assertFalse(LauncherSettings.DEFAULT.isChatSoundMuted(), "the chat sound is on by default");
        Assertions.assertEquals("nllb-200-distilled-600m", read.findTranslationPreset());
        Assertions.assertNull(read.withTranslationPreset(null).findTranslationPreset());
        Assertions.assertNull(LauncherSettings.DEFAULT.findTranslationPreset(), "the chat is not translated by default");
        Assertions.assertEquals(TranslationDevice.CPU, read.getTranslationDevice());
        Assertions.assertEquals(TranslationDevice.AUTOMATIC, read.withTranslationDevice(TranslationDevice.AUTOMATIC).getTranslationDevice());
        Assertions.assertEquals(TranslationDevice.AUTOMATIC, LauncherSettings.DEFAULT.getTranslationDevice());
        Assertions.assertFalse(read.isHighPerformanceGpu());
        Assertions.assertTrue(read.withHighPerformanceGpu(true).isHighPerformanceGpu());
        Assertions.assertTrue(LauncherSettings.DEFAULT.isHighPerformanceGpu(), "games run on the high-performance GPU by default");
    }

    @Test
    void write_and_read_should_leave_out_the_default_device_and_refuse_an_unknown_one(@TempDir @NotNull Path directory) throws IOException {
        LauncherSettingsFile file = new LauncherSettingsFile(directory.resolve("launcher.json"));

        file.write(LauncherSettings.DEFAULT);

        Assertions.assertEquals("{\"format\": 1}\n", Files.readString(file.getPath(), StandardCharsets.UTF_8));
        Assertions.assertEquals(TranslationDevice.AUTOMATIC, file.read().getTranslationDevice());

        file.write(LauncherSettings.DEFAULT.withTranslationDevice(TranslationDevice.CPU));

        Assertions.assertEquals("{\"format\": 1, \"translationDevice\": \"cpu\"}\n", Files.readString(file.getPath(), StandardCharsets.UTF_8));

        Files.writeString(file.getPath(), "{\"format\": 1, \"translationDevice\": \"gpu\"}");

        Assertions.assertThrows(IOException.class, file::read);
    }

    @Test
    void with_skipped_version_should_skip_that_version_only(@TempDir @NotNull Path directory) throws IOException {
        LauncherSettingsFile file = new LauncherSettingsFile(directory.resolve("launcher.json"));
        LauncherSettings read;

        file.write(LauncherSettings.DEFAULT.withSkippedVersion(requireVersion("v1.2.0")));
        read = file.read();

        Assertions.assertEquals("{\"format\": 1, \"skippedVersion\": \"1.2.0\"}\n", Files.readString(file.getPath(), StandardCharsets.UTF_8));
        Assertions.assertTrue(read.isSkipped(requireVersion("1.2.0")));
        Assertions.assertFalse(read.isSkipped(requireVersion("1.2.1")), "a later release is offered again");
        Assertions.assertFalse(LauncherSettings.DEFAULT.isSkipped(requireVersion("1.2.0")));
        Assertions.assertNull(read.withSkippedVersion(null).findSkippedVersion());
    }

    @Test
    void write_should_leave_out_the_language_that_follows_the_system(@TempDir @NotNull Path directory) throws IOException {
        LauncherSettingsFile file = new LauncherSettingsFile(directory.resolve("launcher.json"));

        file.write(LauncherSettings.DEFAULT.withLastMod("example.jar"));

        Assertions.assertEquals("{\"format\": 1, \"lastMod\": \"example.jar\"}\n", Files.readString(file.getPath(), StandardCharsets.UTF_8));
        Assertions.assertNull(file.read().findLanguage());
        Assertions.assertNull(file.read().findWindow());
        Assertions.assertEquals(LauncherSettings.DEFAULT_UPDATE_REPOSITORY, file.read().getUpdateRepository());
    }

    @Test
    void with_update_repository_should_save_the_default_repository_as_none() {
        LauncherSettings settings = LauncherSettings.DEFAULT.withUpdateRepository("owner/fork");

        Assertions.assertEquals("owner/fork", settings.findSavedUpdateRepository());
        Assertions.assertNull(settings.withUpdateRepository(LauncherSettings.DEFAULT_UPDATE_REPOSITORY).findSavedUpdateRepository());
    }

    @Test
    void read_should_return_the_defaults_without_a_file(@TempDir @NotNull Path directory) throws IOException {
        Assertions.assertSame(LauncherSettings.DEFAULT, new LauncherSettingsFile(directory.resolve("launcher.json")).read());
    }

    @Test
    void read_should_reject_an_invalid_file(@TempDir @NotNull Path directory) throws IOException {
        Path path = directory.resolve("launcher.json");

        Files.writeString(path, "{\"format\": 1, \"language\": \"xx\"}", StandardCharsets.UTF_8);

        Assertions.assertThrows(IOException.class, () -> new LauncherSettingsFile(path).read());

        Files.writeString(path, "{\"format\": 1, \"updateRepository\": \"not a repository\"}", StandardCharsets.UTF_8);

        Assertions.assertThrows(IOException.class, () -> new LauncherSettingsFile(path).read());

        Files.writeString(path, "{\"format\": 1, \"skippedVersion\": \"latest\"}", StandardCharsets.UTF_8);

        Assertions.assertThrows(IOException.class, () -> new LauncherSettingsFile(path).read());
    }

    private static @NotNull SemanticVersion requireVersion(@NotNull String text) {
        SemanticVersion version = SemanticVersion.parseTag(text);

        Assertions.assertNotNull(version);

        return version;
    }
}
