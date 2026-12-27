package org.fogofwarlabs.sc4j.install;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the package platform of the JVM's operating system and architecture names.
 */
final class PackagePlatformTest {
    @Test
    void find_should_return_the_package_platform_of_the_jvm_names() {
        Assertions.assertEquals(PackagePlatform.WINDOWS_X64, PackagePlatform.find("Windows 11", "amd64"));
        Assertions.assertEquals(PackagePlatform.LINUX_ARM64, PackagePlatform.find("Linux", "aarch64"));
        Assertions.assertEquals(PackagePlatform.MACOS_X64, PackagePlatform.find("Mac OS X", "x86_64"));
        Assertions.assertNull(PackagePlatform.find("Windows 11", "aarch64"));
        Assertions.assertNull(PackagePlatform.find("FreeBSD", "amd64"));
    }

    @Test
    void find_by_id_should_return_the_platform_of_its_id() {
        for (PackagePlatform platform : PackagePlatform.values()) {
            Assertions.assertSame(platform, PackagePlatform.findById(platform.getId()));
        }

        Assertions.assertNull(PackagePlatform.findById("windows-arm64"));
    }
}
