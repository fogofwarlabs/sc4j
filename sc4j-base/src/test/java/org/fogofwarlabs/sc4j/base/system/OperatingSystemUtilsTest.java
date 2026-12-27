package org.fogofwarlabs.sc4j.base.system;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the operating system family of the JVM's operating system names.
 */
final class OperatingSystemUtilsTest {
    @Test
    void is_windows_should_accept_windows_names() {
        Assertions.assertTrue(OperatingSystemUtils.isWindows("Windows 11"));
        Assertions.assertTrue(OperatingSystemUtils.isWindows("windows server 2022"));
        Assertions.assertFalse(OperatingSystemUtils.isWindows("Linux"));
        Assertions.assertFalse(OperatingSystemUtils.isWindows("Mac OS X"));
    }

    @Test
    void is_linux_should_accept_linux_names() {
        Assertions.assertTrue(OperatingSystemUtils.isLinux("Linux"));
        Assertions.assertFalse(OperatingSystemUtils.isLinux("Windows 11"));
        Assertions.assertFalse(OperatingSystemUtils.isLinux("Mac OS X"));
    }

    @Test
    void is_mac_should_accept_macos_names() {
        Assertions.assertTrue(OperatingSystemUtils.isMac("Mac OS X"));
        Assertions.assertTrue(OperatingSystemUtils.isMac("macOS"));
        Assertions.assertFalse(OperatingSystemUtils.isMac("Linux"));
        Assertions.assertFalse(OperatingSystemUtils.isMac("Windows 11"));
    }

    @Test
    void current_system_checks_name_at_most_one_family() {
        int families = (OperatingSystemUtils.isCurrentSystemWindows() ? 1 : 0) + (OperatingSystemUtils.isCurrentSystemLinux() ? 1 : 0) +
                       (OperatingSystemUtils.isCurrentSystemMac() ? 1 : 0);

        Assertions.assertTrue(families <= 1);
    }
}
