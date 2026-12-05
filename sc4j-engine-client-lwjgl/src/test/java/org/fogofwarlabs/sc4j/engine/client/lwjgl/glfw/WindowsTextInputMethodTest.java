package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Tests that the Windows input method names the locales of Windows language IDs where the tests run on Windows.
 */
final class WindowsTextInputMethodTest {
    private static final int KOREAN_LANGUAGE_ID = 0x0412;
    private static final int TRADITIONAL_CHINESE_LANGUAGE_ID = 0x0404;

    private static final @NotNull String OPERATING_SYSTEM_PROPERTY = "os.name";
    private static final @NotNull String WINDOWS_PREFIX = "windows";

    @Test
    void find_locale_should_name_windows_language_ids() {
        if (!System.getProperty(OPERATING_SYSTEM_PROPERTY, "").toLowerCase(Locale.ROOT).startsWith(WINDOWS_PREFIX)) {
            Assertions.assertNull(WindowsTextInputMethod.findLocale(KOREAN_LANGUAGE_ID));

            return;
        }

        Assertions.assertEquals(Locale.forLanguageTag("ko-KR"), WindowsTextInputMethod.findLocale(KOREAN_LANGUAGE_ID));
        Assertions.assertEquals(Locale.forLanguageTag("zh-TW"), WindowsTextInputMethod.findLocale(TRADITIONAL_CHINESE_LANGUAGE_ID));
    }
}
