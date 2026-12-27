package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Tests that the Windows input method names the locales of Windows language IDs where the tests run on Windows.
 */
final class WindowsTextInputMethodTest {
    private static final int KOREAN_LANGUAGE_ID = 0x0412;
    private static final int TRADITIONAL_CHINESE_LANGUAGE_ID = 0x0404;

    @Test
    void find_locale_should_name_windows_language_ids() {
        if (!OperatingSystemUtils.isCurrentSystemWindows()) {
            Assertions.assertNull(WindowsTextInputMethod.findLocale(KOREAN_LANGUAGE_ID));

            return;
        }

        Assertions.assertEquals(Locale.forLanguageTag("ko-KR"), WindowsTextInputMethod.findLocale(KOREAN_LANGUAGE_ID));
        Assertions.assertEquals(Locale.forLanguageTag("zh-TW"), WindowsTextInputMethod.findLocale(TRADITIONAL_CHINESE_LANGUAGE_ID));
    }
}
