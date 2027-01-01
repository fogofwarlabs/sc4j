package org.fogofwarlabs.sc4j.base.system;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Tells the operating system family of an operating system name as the JVM gives it ({@code os.name}): Windows, Linux or macOS, on any
 * architecture. The checks of the current system read the name each time they are called.
 */
public final class OperatingSystemUtils {
    private static final @NotNull String NAME_PROPERTY = "os.name";

    private static final @NotNull String WINDOWS_NAME_PREFIX = "windows";
    private static final @NotNull String LINUX_NAME_PREFIX = "linux";
    private static final @NotNull String MAC_NAME_PREFIX = "mac";

    /**
     * @return the operating system name of the JVM ({@code os.name}), such as {@code Windows 11}, or an empty text when it has none
     */
    @OpenToMods("Tells only the kind of system.")
    public static @NotNull String getCurrentSystemName() {
        return System.getProperty(NAME_PROPERTY, "");
    }


    /**
     * Tells whether an operating system name is a Windows name.
     *
     * @param operatingSystem the operating system's name, such as {@code Windows 11}
     * @return {@code true} if the name is a Windows name, {@code false} otherwise
     */
    public static boolean isWindows(@NotNull String operatingSystem) {
        return operatingSystem.toLowerCase(Locale.ROOT).startsWith(WINDOWS_NAME_PREFIX);
    }

    /**
     * @return {@code true} if the JVM runs on Windows, {@code false} otherwise
     */
    public static boolean isCurrentSystemWindows() {
        return isWindows(getCurrentSystemName());
    }

    /**
     * Tells whether an operating system name is a Linux name.
     *
     * @param operatingSystem the operating system's name, such as {@code Linux}
     * @return {@code true} if the name is a Linux name, {@code false} otherwise
     */
    public static boolean isLinux(@NotNull String operatingSystem) {
        return operatingSystem.toLowerCase(Locale.ROOT).startsWith(LINUX_NAME_PREFIX);
    }

    /**
     * @return {@code true} if the JVM runs on Linux, {@code false} otherwise
     */
    public static boolean isCurrentSystemLinux() {
        return isLinux(getCurrentSystemName());
    }

    /**
     * Tells whether an operating system name is a macOS name.
     *
     * @param operatingSystem the operating system's name, such as {@code Mac OS X}
     * @return {@code true} if the name is a macOS name, {@code false} otherwise
     */
    public static boolean isMac(@NotNull String operatingSystem) {
        return operatingSystem.toLowerCase(Locale.ROOT).startsWith(MAC_NAME_PREFIX);
    }

    /**
     * @return {@code true} if the JVM runs on macOS, {@code false} otherwise
     */
    public static boolean isCurrentSystemMac() {
        return isMac(getCurrentSystemName());
    }


    private OperatingSystemUtils() {
    }
}
